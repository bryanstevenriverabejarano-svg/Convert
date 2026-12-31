package salve.core.memory;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Isolated, read-only cache experiment. Caller must attest the current revision
 * and use a gate bound to a single authorized session. Not integrated. */
public final class AdaptiveArchiveCacheLab implements AutoCloseable {
    private static final long ENTRY_CHARGE=400, HISTORY_CHARGE=64;
    private static final double LOG2=Math.log(2.0);
    private final long budget;
    private final int historyLimit;
    private final double halfLife,density;
    private final BooleanSupplier session;
    private long tick=0,used=0;
    private boolean closed;
    private final LinkedHashMap<Long,Stats> history=new LinkedHashMap<>(16,.75f,true);
    private final Map<Long,Entry> hot=new HashMap<>();
    private final PriorityQueue<Rank> queue=new PriorityQueue<>();
    @FunctionalInterface public interface Loader { byte[] read(long id,long revision) throws Exception; }
    private static final class Stats {
        long revision,at; double count;
        Stats(long revision,long at){this.revision=revision;this.at=at;}
    }
    private static final class Entry {
        final long id,revision; final byte[] bytes;
        Rank rank;
        Entry(long id,long revision,byte[] bytes){this.id=id;this.revision=revision;this.bytes=bytes;}
    }
    private static final class Rank implements Comparable<Rank> {
        final long id,at; final double priority;
        Rank(long id,long at,double priority){this.id=id;this.at=at;this.priority=priority;}
        public int compareTo(Rank r){
            int c=Double.compare(priority,r.priority);
            if(c==0)c=Long.compare(at,r.at);
            return c==0?Long.compare(id,r.id):c;
        }
    }
    public AdaptiveArchiveCacheLab(long budget,int historyLimit,double halfLife,double density,BooleanSupplier session){
        if(budget<1024 || historyLimit<1 || historyLimit>4096 || HISTORY_CHARGE*historyLimit>=budget ||
            !Double.isFinite(halfLife)||halfLife<1||!Double.isFinite(density)||density<0||density>1||session==null)
            throw new IllegalArgumentException("limits");
        this.budget=budget-HISTORY_CHARGE*historyLimit;this.historyLimit=historyLimit;
        this.halfLife=halfLife;this.density=density;this.session=session;
    }
    private boolean allowed(){
        if(closed)return false;
        try{if(session.getAsBoolean())return true;}catch(RuntimeException invalid){}
        close();return false;
    }
    private void requireSession(){if(!allowed())throw new SecurityException("session ended");}
    private double value(Stats s){return s.count*Math.pow(2.0,-(tick-s.at)/halfLife);}
    private Rank rank(Entry e,Stats s){return new Rank(e.id,tick,Math.log(s.count)/LOG2+tick/halfLife-density*Math.log(Math.max(1,e.bytes.length))/LOG2);}
    private long charge(Entry e){return ENTRY_CHARGE+e.bytes.length;}
    private void evict(long id){Entry e=hot.remove(id);if(e!=null){used-=charge(e);Arrays.fill(e.bytes,(byte)0);}}
    private void tidy(){
        while(!queue.isEmpty()){
            Rank r=queue.peek();Entry e=hot.get(r.id);
            if(e!=null&&e.rank==r)break;
            queue.poll();
        }
        if(queue.size()>3*hot.size()+32){queue.clear();for(Entry e:hot.values())queue.add(e.rank);}
    }
    private void trimHistory(){
        if(history.size()<=historyLimit)return;
        Iterator<Map.Entry<Long,Stats>> it=history.entrySet().iterator();
        while(history.size()>historyLimit&&it.hasNext()){
            long id=it.next().getKey();
            // The metadata is disposable. Dropping the cache copy does not delete the archive.
            evict(id);it.remove();
        }
    }
    /** returns a defensive copy, never an authorization substitute. */
    public synchronized byte[] get(long id,long revision,Loader source) throws Exception{
        if(id<=0||revision<0||source==null)throw new IllegalArgumentException("key");
        requireSession();
        if(tick==Long.MAX_VALUE){close();throw new IllegalStateException("clock");}
        tick++;
        Entry e=hot.get(id);
        if(e!=null&&e.revision!=revision){evict(id);e=null;}
        if(e!=null){
            requireSession();
            Stats s=touch(id,revision);
            e.rank=rank(e,s);queue.add(e.rank);tidy();
            return copyAndCheck(e.bytes);
        }
        // The authoritative loader owns its result; never overwrite it.
        // Missing/failed reads never strengthen this cache's access history.
        byte[] raw=source.read(id,revision);requireSession();
        if(raw==null){tidy();return null;}
        Stats s=touch(id,revision);
        long needed=ENTRY_CHARGE+raw.length;
        if(needed<=budget){
            List<Rank> victims=new ArrayList<>();long released=0;double sum=0;
            while(used+needed-released>budget){
                tidy();Rank r=queue.poll();if(r==null)throw new IllegalStateException("cache inventory");
                Entry victim=hot.get(r.id);Stats v=history.get(r.id);
                if(victim==null||victim.rank!=r||v==null)throw new IllegalStateException("cache metadata");
                victims.add(r);released+=charge(victim);sum+=value(v);
            }
            if(victims.isEmpty()||s.count>sum){
                for(Rank r:victims)evict(r.id);
                Entry entry=new Entry(id,revision,raw.clone());entry.rank=rank(entry,s);
                hot.put(id,entry);queue.add(entry.rank);used+=charge(entry);
            }else queue.addAll(victims);
        }
        tidy();return copyAndCheck(raw);
    }
    private Stats touch(long id,long revision){
        Stats s=history.get(id);
        if(s==null||s.revision!=revision){s=new Stats(revision,tick);history.put(id,s);}
        s.count=value(s)+1;s.at=tick;trimHistory();return s;
    }
    private byte[] copyAndCheck(byte[] source){
        requireSession();byte[] copy=source.clone();
        if(!allowed()){Arrays.fill(copy,(byte)0);throw new SecurityException("session ended");}
        return copy;
    }
    public synchronized long chargedBytes(){return used+HISTORY_CHARGE*historyLimit;}
    public synchronized int hotEntries(){return hot.size();}
    public synchronized int historyEntries(){return history.size();}
    public synchronized int queueEntries(){return queue.size();}
    @Override public synchronized void close(){
        closed=true;for(Entry e:hot.values())Arrays.fill(e.bytes,(byte)0);
        hot.clear();history.clear();queue.clear();used=0;
    }
}
