package salve.core.evaluation;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import static org.junit.Assert.*;

/** 60,001 fabricated vectors, no live database, text, embeddings or model. */
@RunWith(AndroidJUnit4.class)
public class IncrementalMemoryShadowDeviceTest {
    private static float[] vector(long id){
        Random r=new Random(id*173L+13);float[] v=new float[384];
        for(int i=0;i<v.length;i++)v[i]=r.nextFloat()*2f-1f;return v;
    }
    private static void verifyTiesAndTombstones(Context c){
        File dir=c.getCacheDir();assertTrue(dir.isDirectory()||dir.mkdirs());
        File f=new File(dir,"shadow-parity-"+java.util.UUID.randomUUID()+".db");
        try{
            float[] q={1,0,0};int[] order={19,2,14,4,12,6,18,8,16,10,20,1};
            salve.core.memory.MemoryVectorStore old=new salve.core.memory.MemoryVectorStore();
            try(IncrementalMemoryShadow m=new IncrementalMemoryShadow(f,"synthetic-ties",3)){
                for(int id:order)m.observe(java.util.Collections.singletonList(new IncrementalMemoryShadow.Source(id,1,String.format(java.util.Locale.ROOT,"%064x",(long)id))));
                List<IncrementalMemoryShadow.Token> pending=m.pending(256);
                for(int j=0;j<order.length;j++){
                    final int id=order[j];float[] v={1,.0001f*(j+1),0};
                    IncrementalMemoryShadow.Token t=pending.stream().filter(x->x.source.id==id).findFirst().get();
                    assertEquals(1,m.commit(java.util.Collections.singletonList(new IncrementalMemoryShadow.Encoded(t,v))));old.put(id,v);
                }
                assertTrue(m.delete(19,2));old.remove(19);
                assertEquals(0,m.observe(java.util.Collections.singletonList(new IncrementalMemoryShadow.Source(19,1,String.format(java.util.Locale.ROOT,"%064x",19L)))));
                assertEquals(1,m.observe(java.util.Collections.singletonList(new IncrementalMemoryShadow.Source(19,3,String.format(java.util.Locale.ROOT,"%064x",1903L)))));
                assertFalse(m.delete(19,2));assertEquals(1,m.commit(java.util.Collections.singletonList(new IncrementalMemoryShadow.Encoded(m.pending(1).get(0),q))));old.put(19,q);
            }
            try(IncrementalMemoryShadow reopened=new IncrementalMemoryShadow(f,"synthetic-ties",3)){
                List<salve.core.memory.MemoryVectorStore.Hit> expect=old.candidates(q,8);
                IncrementalMemoryShadow.Result r=reopened.nearest(q,8,()->false);assertEquals(IncrementalMemoryShadow.Status.COMPLETE,r.status);
                for(int j=0;j<8;j++)assertEquals(expect.get(j).id,r.hits.get(j).id);
                assertFalse(reopened.delete(19,2));assertEquals(0,reopened.observe(java.util.Collections.singletonList(new IncrementalMemoryShadow.Source(19,1,String.format(java.util.Locale.ROOT,"%064x",19L)))));
            }
            android.util.Log.i("SalveShadowLab","near-duplicate stable top8/order and persistent deletion receipts PASS");
        }finally{SQLiteDatabase.deleteDatabase(f);}
    }
    private static void encodePending(IncrementalMemoryShadow m){
        List<IncrementalMemoryShadow.Encoded> out=new ArrayList<>();for(IncrementalMemoryShadow.Token t:m.pending(256))out.add(new IncrementalMemoryShadow.Encoded(t,vector(t.source.id,384)));if(!out.isEmpty())assertEquals(out.size(),m.commit(out));
    }
    private static void verifyAtomicSourceBridge(Context c){
        File dir=c.getCacheDir();assertTrue(dir.isDirectory()||dir.mkdirs());String suffix=java.util.UUID.randomUUID().toString();
        File sourceFile=new File(dir,"shadow-source-"+suffix+".db"),mirrorFile=new File(dir,"shadow-mirror-"+suffix+".db");
        try(SyntheticSourceFeed source=new SyntheticSourceFeed(sourceFile)){
            for(int id=1;id<=9;id++)source.insert(id,"synthetic source "+id,id);
            String epoch=source.install();assertEquals(9,source.watermark().sequence);assertEquals(epoch,source.install());
            SyntheticSourceFeed.Page initial=source.readPage(0);
            try(IncrementalMemoryShadow m=new IncrementalMemoryShadow(mirrorFile,"synthetic-source-bridge",384)){
                assertTrue(m.bindSourceEpoch(epoch));final int[] calls={0};
                // Cancellation after a nested mutation rolls back BOTH vector metadata and checkpoint.
                assertFalse(m.applySourceBatch(initial,()->++calls[0]>=4));assertEquals(0,m.count());assertEquals(0,m.sourceCheckpoint().sequence);
                assertTrue(m.applySourceBatch(initial,()->false));assertEquals(9,m.count());assertEquals(9,m.sourceCheckpoint().sequence);assertFalse(m.readyForSource(source,true));encodePending(m);assertTrue(m.readyForSource(source,true));
                ShadowSourceProtocol.Watermark captured=m.sourceCheckpoint();assertTrue(m.exactCandidateStillCurrent(3,source,captured,true));
                source.edit(3,"edited synthetic source");source.delete(4);source.insert(4,"new synthetic source reused ID",4);
                assertFalse(m.readyForSource(source,true));assertFalse(m.exactCandidateStillCurrent(3,source,captured,true));
                SyntheticSourceFeed.Page updates=source.readPage(9);assertTrue(m.applySourceBatch(updates,()->false));assertEquals(12,m.sourceCheckpoint().sequence);assertFalse(m.applySourceBatch(initial,()->false));
                encodePending(m);assertEquals(9,m.count());assertTrue(m.readyForSource(source,true));assertTrue(m.exactCandidateStillCurrent(4,source,m.sourceCheckpoint(),true));
                source.delete(3);assertTrue(m.applySourceBatch(source.readPage(12),()->false));assertEquals(8,m.count());assertTrue(m.readyForSource(source,true));assertNull(source.current(3).fingerprint);
            }
            // Durable checkpoint and tombstone persist across reopening; stale source batch cannot revive ID 3.
            try(IncrementalMemoryShadow m=new IncrementalMemoryShadow(mirrorFile,"synthetic-source-bridge",384)){
                assertTrue(m.bindSourceEpoch(epoch));assertEquals(13,m.sourceCheckpoint().sequence);assertEquals(8,m.count());assertTrue(m.readyForSource(source,true));
                assertFalse(m.applySourceBatch(initial,()->false));assertFalse(m.exactCandidateStillCurrent(3,source,m.sourceCheckpoint(),true));
                source.restoring(false);assertFalse(m.readyForSource(source,true));assertNull(source.readPage(13));source.restoring(true);assertTrue(m.readyForSource(source,true));assertFalse(m.readyForSource(source,false));assertFalse(m.bindSourceEpoch("other-epoch"));
            }
            android.util.Log.i("SalveShadowLab","synthetic source bridge checkpoint rollback, resume and revalidation PASS");
        }finally{SQLiteDatabase.deleteDatabase(sourceFile);SQLiteDatabase.deleteDatabase(mirrorFile);}
    }
    @Test public void retainsOverFiftyThousandAndFindsOldestWithBoundedPages(){
        Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
        verifyTiesAndTombstones(c);
        verifyAtomicSourceBridge(c);
        File dir=c.getCacheDir();assertTrue(dir.isDirectory() || dir.mkdirs());
        File f=new File(dir,"shadow-capacity-"+java.util.UUID.randomUUID()+".db");
        long start=android.os.SystemClock.elapsedRealtime();
        try(IncrementalMemoryShadow index=new IncrementalMemoryShadow(f,"synthetic-384",384)){
            for(int first=1;first<=60001;first+=256){
                List<IncrementalMemoryShadow.Source> sources=new ArrayList<>();
                for(int id=first;id<=Math.min(60001,first+255);id++)
                    sources.add(new IncrementalMemoryShadow.Source(id,1,String.format(java.util.Locale.ROOT,"%064x",(long)id)));
                assertEquals(sources.size(),index.observe(sources));
                List<IncrementalMemoryShadow.Encoded> batch=new ArrayList<>();
                for(IncrementalMemoryShadow.Token t:index.pending(256))batch.add(new IncrementalMemoryShadow.Encoded(t,vector(t.source.id)));
                assertEquals(sources.size(),index.commit(batch));
            }
            assertEquals(60001,index.count());assertEquals(0,index.pendingCount());assertTrue(index.pending(256).isEmpty());
            for(int id:new int[]{1,200,10000,50000,50001,60001}){
                long begin=android.os.SystemClock.elapsedRealtime();
                IncrementalMemoryShadow.Result r=index.nearest(vector(id),8,()->false);
                assertEquals(IncrementalMemoryShadow.Status.COMPLETE,r.status);
                assertEquals(id,r.hits.get(0).id);assertEquals(60001,r.examined);assertTrue(r.maxPage<=128);
                android.util.Log.i("SalveShadowLab","synthetic query id="+id+" ms="+(android.os.SystemClock.elapsedRealtime()-begin)+" examined="+r.examined);
            }
            android.util.Log.i("SalveShadowLab","synthetic rows="+index.count()+" ms="+(android.os.SystemClock.elapsedRealtime()-start)+" db_bytes="+f.length());
        } finally {SQLiteDatabase.deleteDatabase(f);}
    }
}
