package salve.core.memory;
import android.content.Context;
import android.os.Debug;
import androidx.sqlite.SQLiteConnection;
import androidx.sqlite.SQLiteStatement;
import androidx.sqlite.driver.bundled.BundledSQLiteDriver;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.*;
import java.io.*;

@RunWith(AndroidJUnit4.class)
public class AdaptiveArchiveCacheAndroidTest {
    static final int N=512,STEPS=2400,BUDGET=1024*1024;
    static final int[] SIZES={1024,2048,4096,8192,16384,32768,65536};
    static byte[] compress(byte[] v)throws IOException{
        ByteArrayOutputStream o=new ByteArrayOutputStream();Deflater def=new Deflater(3);
        try(DeflaterOutputStream d=new DeflaterOutputStream(o,def)){d.write(v);}finally{def.end();}
        return o.toByteArray();
    }
    static byte[] decompress(byte[] b)throws IOException{
        try(InflaterInputStream i=new InflaterInputStream(new ByteArrayInputStream(b))){return i.readAllBytes();}
    }
    static void sql(SQLiteConnection c,String q){try(SQLiteStatement s=c.prepare(q)){s.step();}}
    static final class Loader implements AdaptiveArchiveCacheLab.Loader,AutoCloseable {
        final SQLiteStatement stmt;int reads;long bytes;
        Loader(SQLiteConnection db){stmt=db.prepare("SELECT payload FROM archive WHERE id=?");}
        public byte[] read(long id,long rev)throws Exception{
            stmt.bindLong(1,id);if(!stmt.step())throw new AssertionError("missing");
            byte[] p=stmt.getBlob(0);stmt.reset();reads++;bytes+=p.length;return decompress(p);
        }
        public void close(){stmt.close();}
    }
    static final class Lru {
        final LinkedHashMap<Long,byte[]> cache=new LinkedHashMap<>(16,.75f,true);long used;
        byte[] get(long id,Loader source)throws Exception{
            byte[] v=cache.get(id);if(v!=null)return v.clone();
            v=source.read(id,1);long weight=v.length+150;
            if(weight<=BUDGET){
                while(used+weight>BUDGET){Iterator<Map.Entry<Long,byte[]>> it=cache.entrySet().iterator();byte[] old=it.next().getValue();used-=old.length+150;Arrays.fill(old,(byte)0);it.remove();}
                cache.put(id,v.clone());used+=weight;
            }return v.clone();
        }
    }
    static int[] trace(int mode,Random r){
        int[] a=new int[STEPS];
        for(int t=0;t<a.length;t++){
            double u=r.nextDouble();int x;
            if(u<.12)x=r.nextInt(20);
            else if(mode==4)x=r.nextInt(N);
            else if(mode==3&&(t/200)%2==1)x=400+t%112;
            else if(u<.76){int phase=mode==0?0:mode==1?Math.min(5,t/400):(t/300)%3;x=20+phase*60+r.nextInt(60);}
            else x=r.nextInt(N);a[t]=x+1;
        }return a;
    }
    static void measure(SQLiteConnection c,byte[][] payload,int[] trace,String name,int mode,boolean warm)throws Exception{
        long before=Debug.getPss();
        try(Loader loader=new Loader(c);AdaptiveArchiveCacheLab adaptive=new AdaptiveArchiveCacheLab(BUDGET,N,100,.5,()->true)){
            Lru lru=new Lru();long total=0;long[] times=new long[trace.length];int n=0;
            for(int id:trace){
                long start=System.nanoTime();byte[] got=name.equals("lru")?lru.get(id,loader):adaptive.get(id,1,loader);
                times[n]=System.nanoTime()-start;total+=times[n++];
                assertArrayEquals(payload[id-1],got);assertTrue(adaptive.chargedBytes()<=BUDGET&&lru.used<=BUDGET);
            }
            Arrays.sort(times);
            if(!warm)android.util.Log.i("SalveAdaptiveArchiveBench",String.format(Locale.ROOT,"mode=%d policy=%s exact=%d hit=%d readbytes=%d ms=%.3f p95us=%.3f logicalCharge=%d pssBeforeKB=%d pssAfterKB=%d",mode,name,n,n-loader.reads,loader.bytes,total/1e6,times[(int)Math.ceil(n*.95)-1]/1000.0,name.equals("lru")?lru.used:adaptive.chargedBytes(),before,Debug.getPss()));
        }
    }
    @Test public void actualAndroidBundledSqliteCompressedArchivePolicies()throws Exception{
        Context ctx=InstrumentationRegistry.getInstrumentation().getTargetContext();
        for(int m=0;m<5;m++){
            Random r=new Random(759178L+m*293);byte[][] payload=new byte[N][];
            File db=File.createTempFile("salve-cache-synthetic-", ".sqlite",ctx.getCacheDir());
            try(SQLiteConnection c=new BundledSQLiteDriver().open(db.getPath())){
                sql(c,"CREATE TABLE archive(id INTEGER PRIMARY KEY,payload BLOB NOT NULL)");sql(c,"BEGIN");
                try(SQLiteStatement s=c.prepare("INSERT INTO archive VALUES(?,?)")){
                    for(int i=0;i<N;i++){byte[] v=new byte[SIZES[r.nextInt(SIZES.length)]];
                        if(i%2==0)r.nextBytes(v);else{byte[] b=new byte[128];r.nextBytes(b);for(int k=0;k<v.length;k++)v[k]=b[k%128];}
                        payload[i]=v;s.bindLong(1,i+1);s.bindBlob(2,compress(v));s.step();s.reset();
                    }
                }sql(c,"COMMIT");int[] t=trace(m,r);
                measure(c,payload,Arrays.copyOf(t,400),"lru",m,true);measure(c,payload,Arrays.copyOf(t,400),"balanced",m,true);
                for(String policy:new String[]{"lru","balanced","balanced","lru"})measure(c,payload,t,policy,m,false);
                try(SQLiteStatement s=c.prepare("SELECT COUNT(*) FROM archive")){assertTrue(s.step());assertEquals(N,s.getLong(0));}
            }finally{assertTrue(db.delete()||!db.exists());}
        }
    }
    @Test public void actualSqliteSourceNeverChangesOnCacheRevoke()throws Exception{
        Context ctx=InstrumentationRegistry.getInstrumentation().getTargetContext();File db=File.createTempFile("salve-cache-revoke-", ".sqlite",ctx.getCacheDir());
        byte[] expected={4,8,2,7};AtomicBoolean gate=new AtomicBoolean(true);
        try(SQLiteConnection c=new BundledSQLiteDriver().open(db.getPath())){
            sql(c,"CREATE TABLE archive(id INTEGER PRIMARY KEY,payload BLOB NOT NULL)");
            try(SQLiteStatement s=c.prepare("INSERT INTO archive VALUES(1,?)")){s.bindBlob(1,compress(expected));s.step();}
            try(Loader loader=new Loader(c);AdaptiveArchiveCacheLab cache=new AdaptiveArchiveCacheLab(8192,16,30,.5,gate::get)){
                assertArrayEquals(expected,cache.get(1,1,loader));assertArrayEquals(expected,cache.get(1,1,loader));assertEquals(1,loader.reads);
                gate.set(false);try{cache.get(1,1,loader);fail("revoked");}catch(SecurityException good){}
                assertEquals(0,cache.hotEntries());assertEquals(1,loader.reads);
                assertArrayEquals(expected,loader.read(1,1));
            }
        }finally{assertTrue(db.delete()||!db.exists());}
    }
}
