package salve.core.evaluation;

import android.app.Application;
import android.database.sqlite.SQLiteDatabase;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=28,application=Application.class)
public class IncrementalMemoryShadowTest {
    private File f; private IncrementalMemoryShadow index;
    private static String fp(long id,long rev){return String.format(java.util.Locale.ROOT,"%064x",id*1000+rev);}
    static IncrementalMemoryShadow.Source source(long id,long rev){return new IncrementalMemoryShadow.Source(id,rev,fp(id,rev));}
    static float[] vector(long id,int d){Random r=new Random(id*173L+13);float[] v=new float[d];for(int i=0;i<d;i++)v[i]=r.nextFloat()*2f-1f;return v;}
    private void open(){index=new IncrementalMemoryShadow(f,"synthetic-e5",384);}
    @Before public void init() {
        f=new File(RuntimeEnvironment.getApplication().getCacheDir(),"shadow-lab.db");
        SQLiteDatabase.deleteDatabase(f);open();
    }
    @After public void cleanup(){if(index!=null)index.close();SQLiteDatabase.deleteDatabase(f);}
    private void observe(long id,long rev){index.observe(Collections.singletonList(source(id,rev)));}
    private void fill(int count){
        for(int start=1;start<=count;start+=256){
            List<IncrementalMemoryShadow.Source> s=new ArrayList<>();
            for(int id=start;id<=Math.min(count,start+255);id++)s.add(source(id,1));
            assertEquals(s.size(),index.observe(s));
            List<IncrementalMemoryShadow.Encoded> out=new ArrayList<>();
            for(IncrementalMemoryShadow.Token t:index.pending(256))out.add(new IncrementalMemoryShadow.Encoded(t,vector(t.source.id,384)));
            assertEquals(s.size(),index.commit(out));
        }
    }
    private IncrementalMemoryShadow.Encoded encode(IncrementalMemoryShadow.Token t){return new IncrementalMemoryShadow.Encoded(t,vector(t.source.id+t.source.revision-1,384));}
    @Test public void actualSQLitePagesMatchLegacyRankingAndReopen(){
        fill(1025);
        assertEquals(1025,index.count());assertEquals(0,index.pendingCount());
        salve.core.memory.MemoryVectorStore old=new salve.core.memory.MemoryVectorStore();
        for(int i=1;i<=1025;i++)old.put(i,vector(i,384));
        for(long id:new long[]{1,128,513,1025}){
            float[] q=vector(id,384);
            IncrementalMemoryShadow.Result r=index.nearest(q,8,()->false);
            assertEquals(IncrementalMemoryShadow.Status.COMPLETE,r.status);assertEquals(1025,r.examined);assertTrue(r.maxPage<=128);
            List<salve.core.memory.MemoryVectorStore.Hit> expected=old.candidates(q,8);
            for(int j=0;j<8;j++)assertEquals(expected.get(j).id,r.hits.get(j).id);
        }
        index.close();open();assertEquals(1025,index.count());assertEquals(1,index.nearest(vector(1,384),1,()->false).hits.get(0).id);
    }
    @Test public void dirtyQueueDoesNotReencodeUnchangedAndRejectsLateOrDuplicateCommit(){
        fill(20);for(int i=0;i<100;i++)assertTrue(index.pending(256).isEmpty());
        long oldGeneration=index.nearest(vector(1,384),1,()->false).generation;
        observe(1,2);assertFalse(index.isCurrent(oldGeneration));assertEquals(1,index.pendingCount());
        IncrementalMemoryShadow.Token stuck=index.pending(1).get(0);
        observe(1,3);
        assertEquals(0,index.commit(Collections.singletonList(encode(stuck))));
        assertEquals(1,index.pendingCount());assertEquals(IncrementalMemoryShadow.Status.INCOMPLETE,index.nearest(vector(1,384),1,()->false).status);
        IncrementalMemoryShadow.Encoded fresh=encode(index.pending(1).get(0));
        assertEquals(1,index.commit(Collections.singletonList(fresh)));
        assertEquals(0,index.commit(Collections.singletonList(fresh)));
        assertEquals(0,index.observe(Collections.singletonList(source(1,2))));
        assertEquals(20,index.count());assertEquals(0,index.pendingCount());
    }
    @Test public void deletionRecreationAndRestartInvalidateOldReceipts(){
        observe(7,1);IncrementalMemoryShadow.Encoded old=encode(index.pending(1).get(0));
        assertTrue(index.delete(7));assertEquals(0,index.observe(Collections.singletonList(source(7,1))));
        assertEquals(0,index.count());assertEquals(0,index.commit(Collections.singletonList(old)));
        index.close();open();assertEquals(0,index.observe(Collections.singletonList(source(7,1))));
        observe(7,2);assertFalse(index.delete(7,1));assertEquals(1,index.count());
        IncrementalMemoryShadow.Encoded beforeRestart=encode(index.pending(1).get(0));
        index.close();open();assertEquals(0,index.commit(Collections.singletonList(beforeRestart)));
        assertEquals(1,index.commit(Collections.singletonList(encode(index.pending(1).get(0)))));
    }
    @Test public void nearDuplicateTiesRetainActualCommitOrderAcrossRestartAndReembed(){
        salve.core.memory.MemoryVectorStore old=new salve.core.memory.MemoryVectorStore();
        float[] q=new float[384];q[0]=1;
        int[] order={19,2,14,4,12,6,18,8,16,10,20,1};
        // Observe in deliberately different order from commits; persistent rank order is embedding completion order.
        for(int id:order)observe(id,1);
        List<IncrementalMemoryShadow.Token> pending=index.pending(256);
        for(int j=0;j<order.length;j++){
            final int id=order[j];float[] v=q.clone();v[1]=.0001f*(j+1);
            IncrementalMemoryShadow.Token token=pending.stream().filter(t->t.source.id==id).findFirst().get();
            assertEquals(1,index.commit(Collections.singletonList(new IncrementalMemoryShadow.Encoded(token,v))));old.put(id,v);
        }
        // Re-embedding a row moves it to the end of stable's insertion order.
        observe(19,2);assertEquals(1,index.commit(Collections.singletonList(new IncrementalMemoryShadow.Encoded(index.pending(1).get(0),q))));old.put(19,q);
        List<salve.core.memory.MemoryVectorStore.Hit> expected=old.candidates(q,8);
        for(int pass=0;pass<2;pass++){
            IncrementalMemoryShadow.Result r=index.nearest(q,8,()->false);assertEquals(IncrementalMemoryShadow.Status.COMPLETE,r.status);
            for(int j=0;j<8;j++)assertEquals(expected.get(j).id,r.hits.get(j).id);
            if(pass==0){index.close();open();}
        }
    }
    @Test public void unindexedDeletedSourceCannotBeResurrectedByLateObservation(){
        assertTrue(index.delete(777,50));assertEquals(0,index.observe(Collections.singletonList(source(777,49))));
        assertFalse(index.delete(777,50));assertEquals(0,index.count());
        assertEquals(1,index.observe(Collections.singletonList(source(777,51))));
        assertFalse(index.delete(777,50));assertEquals(1,index.count());
    }
    @Test public void interruptedSearchAndCorruptRowNeverPublishRanking(){
        fill(300);final int[] calls={0};
        IncrementalMemoryShadow.Result cancelled=index.nearest(vector(10,384),4,()->++calls[0]>=140);
        assertEquals(IncrementalMemoryShadow.Status.CANCELLED,cancelled.status);assertTrue(cancelled.hits.isEmpty());
        index.close();index=null;
        SQLiteDatabase raw=SQLiteDatabase.openDatabase(f.getPath(),null,SQLiteDatabase.OPEN_READWRITE);
        try{raw.execSQL("UPDATE shadow_vector SET checksum='damaged' WHERE id=270");}finally{raw.close();}
        open();IncrementalMemoryShadow.Result bad=index.nearest(vector(10,384),4,()->false);
        assertEquals(IncrementalMemoryShadow.Status.CORRUPT,bad.status);assertTrue(bad.hits.isEmpty());
    }
    @Test public void refusesDifferentEmbeddingSpaceAndRollbackOnConflictingRevision(){
        fill(3);try{new IncrementalMemoryShadow(f,"other-model",384);fail();}catch(IllegalStateException expected){}
        try{index.observe(Arrays.asList(source(4,1),new IncrementalMemoryShadow.Source(1,1,fp(999,1))));fail();}
        catch(IllegalStateException expected){}
        assertEquals(3,index.count());assertEquals(0,index.pendingCount());
    }
}
