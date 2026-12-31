package salve.core.memory;
import java.io.*;
import java.security.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.zip.*;

/** Isolated exact content-defined archive experiment, one owner scope per instance.
 * No disk, network, sync, memory deletion or production integration.
 * Immutable chunk payloads; episode identity and source revision remain separate. */
public final class ChunkManifestLab implements AutoCloseable {
    static final int MAX_BYTES=2*1024*1024,MIN=256,MAX=4096,MAX_REFS=8192,MAX_EPISODES=256;
    private static final long[] GEAR=new long[256];
    static{Random r=new Random(83715832L);for(int i=0;i<GEAR.length;i++)GEAR[i]=r.nextLong();}
    public static final class Ref {
        private final byte[] hash;public final int length;
        Ref(byte[] hash,int length){if(hash.length!=32||length<1||length>MAX)throw new IllegalArgumentException("ref");this.hash=hash.clone();this.length=length;}
        public byte[] hash(){return hash.clone();}
        String key(){char[] out=new char[64];String hex="0123456789abcdef";for(int i=0;i<32;i++){int b=hash[i]&255;out[2*i]=hex.charAt(b>>>4);out[2*i+1]=hex.charAt(b&15);}return new String(out);}
    }
    public static final class Manifest {
        private final byte[] fullHash;public final int length;private final List<Ref> refs;
        Manifest(byte[] hash,int length,List<Ref> refs){
            if(hash==null||hash.length!=32||length<1||length>MAX_BYTES||refs==null||refs.isEmpty()||refs.size()>MAX_REFS)throw new IllegalArgumentException("manifest");
            long sum=0;for(Ref r:refs){if(r==null)throw new IllegalArgumentException("ref");sum+=r.length;}
            if(sum!=length)throw new IllegalArgumentException("length");
            this.fullHash=hash.clone();this.length=length;this.refs=Collections.unmodifiableList(new ArrayList<>(refs));
        }
        public List<Ref> refs(){return refs;}
        public byte[] hash(){return fullHash.clone();}
    }
    static final class Payload {
        final byte[] compressed;final int length;
        Payload(byte[] compressed,int length){this.compressed=compressed.clone();this.length=length;}
    }
    public static final class Episode {
        public final long id,at,sourceRevision;
        private final Manifest manifest;
        Episode(long id,long at,long rev,Manifest m){this.id=id;this.at=at;sourceRevision=rev;manifest=m;}
        public Manifest manifest(){return manifest;}
    }
    private final BooleanSupplier session;private final long budget;private static final int MAX_TOTAL_REFS=65536;
    private final Map<String,Payload> chunks=new HashMap<>();
    private final Map<Long,Episode> episodes=new LinkedHashMap<>();
    private boolean closed;
    public ChunkManifestLab(BooleanSupplier session){this(session,32L*1024*1024);}
    ChunkManifestLab(BooleanSupplier session,long budget){this.session=Objects.requireNonNull(session);if(budget<1024||budget>32L*1024*1024)throw new IllegalArgumentException("budget");this.budget=budget;}
    private static byte[] hash(byte[] b){try{return MessageDigest.getInstance("SHA-256").digest(b);}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
    static List<byte[]> split(byte[] b){
        if(b==null||b.length<1||b.length>MAX_BYTES)throw new IllegalArgumentException("payload");
        List<byte[]> result=new ArrayList<>();int start=0;long h=0;
        for(int i=0;i<b.length;i++){h=(h<<1)+GEAR[b[i]&255];int n=i+1-start;
            if(n>=MIN&&((h&1023)==0||n>=MAX)){result.add(Arrays.copyOfRange(b,start,i+1));start=i+1;h=0;}
        }
        if(start<b.length)result.add(Arrays.copyOfRange(b,start,b.length));return result;
    }
    private static byte[] compress(byte[] b){
        Deflater d=new Deflater(3);try{d.setInput(b);d.finish();ByteArrayOutputStream o=new ByteArrayOutputStream();byte[] buf=new byte[512];
            while(!d.finished()){int n=d.deflate(buf);if(n==0&&!d.finished())throw new IllegalStateException("deflate");o.write(buf,0,n);}return o.toByteArray();
        }finally{d.end();}
    }
    static byte[] inflate(Payload p,Ref ref)throws IOException{
        if(p==null||p.length!=ref.length||p.compressed.length>MAX+128)throw new IOException("missing or malformed chunk");
        Inflater i=new Inflater();try{
            i.setInput(p.compressed);byte[] raw=new byte[ref.length];int at=0;
            while(!i.finished()&&at<raw.length){int n=i.inflate(raw,at,raw.length-at);if(n==0)break;at+=n;}
            // A separately verified stream must produce exact bytes and consume all input.
            if(at!=raw.length||!i.finished()||i.getRemaining()!=0||!MessageDigest.isEqual(hash(raw),ref.hash))throw new IOException("chunk integrity");
            return raw;
        }catch(DataFormatException bad){throw new IOException("chunk format",bad);}finally{i.end();}
    }
    private boolean active(){if(closed)return false;try{if(session.getAsBoolean())return true;}catch(RuntimeException invalid){}close();return false;}
    private void require(){if(!active())throw new SecurityException("session ended");}
    /** New immutable episode; the source revision is not replaced or merged. */
    public synchronized Episode add(long id,long at,long revision,byte[] source)throws IOException{
        require();if(id<=0||at<0||revision<0||episodes.containsKey(id)||episodes.size()>=MAX_EPISODES)throw new IllegalArgumentException("episode");
        if(source==null||source.length<1||source.length>MAX_BYTES)throw new IllegalArgumentException("payload");
        byte[] raw=source.clone();Map<String,Payload> staged=new HashMap<>();List<Ref> refs=new ArrayList<>();
        for(byte[] b:split(raw)){
            Ref ref=new Ref(hash(b),b.length);String key=ref.key();Payload existing=chunks.get(key);
            if(existing==null)existing=staged.get(key);
            if(existing!=null){if(!Arrays.equals(inflate(existing,ref),b))throw new IOException("collision");}
            else staged.put(key,new Payload(compress(b),b.length));
            refs.add(ref);
        }
        long charged=compressedBytes();for(Payload p:staged.values())charged+=p.compressed.length;int totalRefs=refs.size();for(Episode e:episodes.values())totalRefs+=e.manifest.refs.size();
        if(charged>budget||totalRefs>MAX_TOTAL_REFS)throw new IllegalStateException("archive budget");
        Manifest manifest=new Manifest(hash(raw),raw.length,refs);
        // Verify end-to-end before publishing even the in-memory manifest.
        byte[] reconstructed=materialize(manifest,k->{Payload p=staged.get(k);return p==null?chunks.get(k):p;});
        if(!Arrays.equals(raw,reconstructed))throw new IOException("roundtrip");
        require();Episode e=new Episode(id,at,revision,manifest);chunks.putAll(staged);episodes.put(id,e);return e;
    }
    @FunctionalInterface interface Resolver { Payload get(String digest); }
    static byte[] materialize(Manifest m,Resolver resolver)throws IOException{
        if(m==null||resolver==null)throw new IOException("manifest");
        ByteArrayOutputStream o=new ByteArrayOutputStream(m.length);
        for(Ref ref:m.refs) {byte[] part=inflate(resolver.get(ref.key()),ref);o.write(part,0,part.length);}
        byte[] result=o.toByteArray();if(result.length!=m.length||!MessageDigest.isEqual(hash(result),m.fullHash))throw new IOException("manifest integrity");return result;
    }
    public synchronized byte[] read(long id)throws IOException{
        require();Episode e=episodes.get(id);if(e==null)return null;byte[] result=materialize(e.manifest,chunks::get);require();return result;
    }
    /** Explicit fixture removal only; independent other episode refs retain shared chunks. */
    public synchronized boolean removeFixtureEpisode(long id,long expectedRevision,boolean explicit){
        require();Episode e=episodes.get(id);if(!explicit||e==null||e.sourceRevision!=expectedRevision)return false;
        Set<String> live=new HashSet<>();for(Episode other:episodes.values())if(other.id!=id)for(Ref ref:other.manifest.refs)live.add(ref.key());
        require();episodes.remove(id);Iterator<Map.Entry<String,Payload>> it=chunks.entrySet().iterator();
        while(it.hasNext()){Map.Entry<String,Payload> entry=it.next();if(!live.contains(entry.getKey())){Arrays.fill(entry.getValue().compressed,(byte)0);it.remove();}}
        return true;
    }
    public synchronized int episodeCount(){return episodes.size();}
    public synchronized int chunkCount(){return chunks.size();}
    public synchronized long compressedBytes(){long n=0;for(Payload p:chunks.values())n+=p.compressed.length;return n;}
    @Override public synchronized void close(){closed=true;for(Payload p:chunks.values())Arrays.fill(p.compressed,(byte)0);chunks.clear();episodes.clear();}
}
