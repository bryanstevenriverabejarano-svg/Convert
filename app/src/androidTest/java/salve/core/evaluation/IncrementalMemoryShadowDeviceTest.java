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
    @Test public void retainsOverFiftyThousandAndFindsOldestWithBoundedPages(){
        Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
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
