package salve.data.db;
import android.content.Context;
import android.database.Cursor;
import androidx.room.support.RoomSupportSQLite;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
@RunWith(AndroidJUnit4.class)
public class Fts5IndexMaintenanceDeviceTest {
 static final class Fixture implements AutoCloseable{
  final Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
  final String name="salve-fts5-maintenance-test-"+UUID.randomUUID()+".db";
  final MemoriaDatabase live=MemoriaDatabase.builder(c,name).build();
  final SupportSQLiteDatabase db=RoomSupportSQLite.getSupportWrapper(live);
  Fixture()throws Exception{
   db.execSQL("INSERT INTO recuerdos_fts(recuerdos_fts,rank) VALUES('automerge',0)");
   db.execSQL("INSERT INTO recuerdos_fts(recuerdos_fts,rank) VALUES('crisismerge',100)");
   for(int batch=0;batch<12;batch++){
    db.beginTransaction();try{
     for(int i=0;i<32;i++){
      db.execSQL("INSERT INTO recuerdos VALUES(?,?,?,?,?,?,?)",new Object[]{1+i+32*batch,"library memory synthetic alpha beta "+(i%8)+" batch "+batch,"neutral",5,"[]","fixture",1+i+32*batch});
     }
     db.setTransactionSuccessful();
    }finally{db.endTransaction();}
   }
   db.execSQL("INSERT INTO misiones VALUES(1,'synthetic task')");
   assertTrue(Fts5IndexMaintenanceLab.segments(db)>=2);
  }
  List<String> queries(){List<String> r=new ArrayList<>();for(String q:new String[]{"library", "alpha AND beta", "\"memory synthetic\"", "batch", "NOTHING", "NEAR(beta batch)"}){
    try(Cursor x=db.query("SELECT rowid, bm25(recuerdos_fts) FROM recuerdos_fts WHERE recuerdos_fts MATCH ? ORDER BY 2,1",new Object[]{q})){
     while(x.moveToNext())r.add(x.getLong(0)+":"+Double.doubleToLongBits(x.getDouble(1)));r.add("end:"+q);
    }
   }return r;}
  public void close(){live.close();c.deleteDatabase(name);}
 }
 @Test public void actualOptimizationPreservesCanonicalAndRankedResults()throws Exception{
  try(Fixture f=new Fixture()){
   byte[] digest=Fts5IndexMaintenanceLab.digest(f.db,()->100,100);List<String> results=f.queries();
   var r=Fts5IndexMaintenanceLab.optimize(f.db,()->100,100,true,2,null);
   assertTrue(r.optimized);assertTrue(r.before>r.after);assertEquals(1,r.after);
   assertArrayEquals(digest,Fts5IndexMaintenanceLab.digest(f.db,()->100,100));assertEquals(results,f.queries());
   assertEquals(384,f.live.recuerdoDao().contarTodos());
  }
 }
 @Test public void insufficientSegmentsAndBusySkip()throws Exception{
  try(Fixture f=new Fixture()){
   int segments=Fts5IndexMaintenanceLab.segments(f.db);
   assertFalse(Fts5IndexMaintenanceLab.optimize(f.db,()->100,100,true,segments+1,null).optimized);
   assertFalse(Fts5IndexMaintenanceLab.optimize(f.db,()->100,100,false,2,null).optimized);
   assertEquals(segments,Fts5IndexMaintenanceLab.segments(f.db));
  }
 }
 @Test public void revokedSessionRollsBackOptimization()throws Exception{
  try(Fixture f=new Fixture()){
   AtomicLong owner=new AtomicLong(100);int segments=Fts5IndexMaintenanceLab.segments(f.db);byte[] digest=Fts5IndexMaintenanceLab.digest(f.db,owner::get,100);List<String> query=f.queries();
   assertThrows(IllegalStateException.class,()->Fts5IndexMaintenanceLab.optimize(f.db,owner::get,100,true,2,()->owner.set(0)));
   owner.set(100);assertEquals(segments,Fts5IndexMaintenanceLab.segments(f.db));assertEquals(query,f.queries());assertArrayEquals(digest,Fts5IndexMaintenanceLab.digest(f.db,owner::get,100));
  }
 }
 @Test public void corruptIndexAndInvalidSessionReject()throws Exception{
  try(Fixture f=new Fixture()){
   assertThrows(IllegalStateException.class,()->Fts5IndexMaintenanceLab.optimize(f.db,()->0,100,true,2,null));
   f.db.execSQL("DROP TRIGGER salve_fts5_update");
   assertThrows(RuntimeException.class,()->Fts5IndexMaintenanceLab.optimize(f.db,()->100,100,true,2,null));assertEquals(384,f.live.recuerdoDao().contarTodos());
  }
 }
}
