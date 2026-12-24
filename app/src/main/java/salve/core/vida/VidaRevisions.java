package salve.core.vida;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.*;

/** Revision metadata carries deletion evidence through restart and cloud merge without storing deleted raw text. */
final class VidaRevisions {
    private VidaRevisions(){}
    static final class State{
        static final State EMPTY=new State("",Collections.emptyMap());
        final String epoch;final SortedMap<String,String> versions;
        State(String epoch,Map<String,String> versions){this.epoch=epoch;this.versions=Collections.unmodifiableSortedMap(new TreeMap<>(versions));}
        boolean empty(){return epoch.isEmpty()&&versions.isEmpty();}
    }
    static boolean validStamp(String v,boolean empty){
        if(empty&&v.isEmpty())return true;
        if(!v.matches("[0-9]{19}-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))return false;
        try{return time(v)<Long.MAX_VALUE-1;}catch(NumberFormatException e){return false;}
    }
    private static long time(String v){return v.isEmpty()?0:Long.parseLong(v.substring(0,19));}
    private static String next(State s,Clock c){
        long max=Math.max(time(s.epoch),c.millis());for(String v:s.versions.values())max=Math.max(max,time(v));
        if(max>=Long.MAX_VALUE-1)throw new IllegalArgumentException("Revisión fuera de rango.");
        return String.format(Locale.ROOT,"%019d-%s",max+1,UUID.randomUUID());
    }
    private static String hash(String key){
        try{
            byte[] b=MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder out=new StringBuilder();for(byte v:b)out.append(String.format(Locale.ROOT,"%02x",v&255));return out.toString();
        }catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    private static String key(String line){
        String[] f=VidaLog.fields(line);int[] fields;
        switch(f[0]){
        case "S":fields=new int[]{11};break;
        case "D":case "H":case "G":case "R":case "F":case "J":case "W":case "E":fields=new int[]{1};break;
        case "C":fields=new int[]{1,2,3,4};break;
        case "B":fields=new int[]{1,2,3};break;
        case "P":case "K":fields=new int[]{1,2};break;
        case "O":case "A":fields=new int[]{1,2,3};break;
        default:throw new IllegalArgumentException("Registro desconocido.");
        }
        StringBuilder out=new StringBuilder(f[0]);for(int i:fields)out.append(':').append(f[i].length()).append(':').append(f[i]);return hash(out.toString());
    }
    private static LinkedHashMap<String,String> rows(VidaLog log){
        LinkedHashMap<String,String> out=new LinkedHashMap<>();for(String line:log.dataRows().split("\n"))if(!line.isEmpty())out.put(key(line),line);return out;
    }
    static VidaLog edited(VidaLog before,VidaLog after,Clock clock){
        after=VidaPlanner.syncGymHabit(VidaPlanner.syncSleepHabit(after));
        Map<String,String> old=rows(before),updated=rows(after),versions=new TreeMap<>(before.revisions.versions);
        Set<String> keys=new HashSet<>(old.keySet());keys.addAll(updated.keySet());String stamp=next(before.revisions,clock);
        for(String key:keys)if(!Objects.equals(old.get(key),updated.get(key)))versions.put(key,stamp);
        return after.withRevisions(new State(before.revisions.epoch,versions));
    }
    static VidaLog cleared(VidaLog before,Clock c){return new VidaLog().withRevisions(new State(next(before.revisions,c),Collections.emptyMap()));}
    static VidaLog merge(VidaLog a,VidaLog b){
        int epochs=a.revisions.epoch.compareTo(b.revisions.epoch);
        if(epochs>0)return a;if(epochs<0)return b;
        Map<String,String> ar=rows(a),br=rows(b),result=new LinkedHashMap<>(),versions=new TreeMap<>();
        Set<String> keys=new LinkedHashSet<>(br.keySet());keys.addAll(ar.keySet());keys.addAll(a.revisions.versions.keySet());keys.addAll(b.revisions.versions.keySet());
        for(String k:keys){
            String av=a.revisions.versions.getOrDefault(k,""),bv=b.revisions.versions.getOrDefault(k,"");
            String row;int order=av.compareTo(bv);
            if(order>0)row=ar.get(k);else if(order<0)row=br.get(k);
            else if(!av.isEmpty()&&(!ar.containsKey(k)||!br.containsKey(k)))row=null;
            else row=ar.containsKey(k)?ar.get(k):br.get(k);
            if(row!=null)result.put(k,row);
            String stamp=order>=0?av:bv;if(!stamp.isEmpty())versions.put(k,stamp);
        }
        StringBuilder out=new StringBuilder("vida\t1\n");for(String row:result.values())out.append(row).append('\n');
        return VidaLog.parse(out.toString()).withRevisions(new State(a.revisions.epoch,versions));
    }
}
