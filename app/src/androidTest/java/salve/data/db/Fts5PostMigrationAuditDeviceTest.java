package salve.data.db;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import androidx.room.support.RoomSupportSQLite;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.io.File;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
@RunWith(AndroidJUnit4.class)
public class Fts5PostMigrationAuditDeviceTest {
 static final class Fixture implements AutoCloseable{
  final Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
  final String name="salve-fts5-fixture-"+UUID.randomUUID()+".db";
  final File backup;
  final MemoriaDatabase live;
  Fixture()throws Exception{
   backup=File.createTempFile("salve-post-migration-test-",".db",c.getCacheDir());assertTrue(backup.delete());
   MemoriaFts4RollbackDatabase old=MemoriaFts4RollbackDatabase.builder(c,name).build();
   try{
    for(int i=0;i<30;i++){RecuerdoEntity r=new RecuerdoEntity();r.frase="synthetic prior item "+i;r.timestamp=i+1;r.etiquetas="[]";old.recuerdoDao().insertRecuerdo(r);}
    old.getOpenHelper().getWritableDatabase().execSQL("VACUUM INTO '"+backup.getPath().replace("'","''")+"'");
   }finally{old.close();}
   live=MemoriaDatabase.builder(c,name).build();assertEquals(30,live.recuerdoDao().contarTodos());
  }
  Fts5PostMigrationAudit.Result verify(AtomicLong owner)throws Exception{
   try(SQLiteDatabase read=SQLiteDatabase.openDatabase(backup.getPath(),null,SQLiteDatabase.OPEN_READONLY)){
    return Fts5PostMigrationAudit.verifyChecked(RoomSupportSQLite.getSupportWrapper(live),read,owner::get,100);
   }
  }
  public void close(){live.close();c.deleteDatabase(name);if(backup.exists())backup.delete();}
 }
 @Test public void actualMigratedAllTablesExact()throws Exception{
  try(Fixture f=new Fixture()){
   var a=f.verify(new AtomicLong(100));assertEquals(30,a.before);assertEquals(30,a.current);assertEquals(30,a.unchanged);assertEquals(0,a.missing);assertEquals(0,a.changed);assertEquals(0,a.added);assertEquals(13,a.unchangedTables);
   assertEquals(30,f.live.recuerdoDao().contarTodos());
   assertEquals(13,a.tables.size());assertEquals("Ninguna",a.changedTableSummary());
   assertTrue(a.tables.stream().allMatch(t->t.unchanged));
  }
 }
 @Test public void newMemoryAfterBackupIsNotMistakenForLoss()throws Exception{
  try(Fixture f=new Fixture()){
   RecuerdoEntity r=new RecuerdoEntity();r.frase="synthetic new memory";r.timestamp=50;r.etiquetas="[]";f.live.recuerdoDao().insertRecuerdo(r);
   var a=f.verify(new AtomicLong(100));assertEquals(30,a.before);assertEquals(31,a.current);assertEquals(30,a.unchanged);assertEquals(0,a.missing);assertEquals(0,a.changed);assertEquals(1,a.added);assertEquals(12,a.unchangedTables);
   assertEquals(31,f.live.recuerdoDao().contarTodos());
   assertEquals("recuerdos: 30 → 31",a.changedTableSummary());
   assertEquals(30,a.tables.get(0).beforeRows);assertEquals(31,a.tables.get(0).currentRows);
   assertFalse(a.tables.get(0).unchanged);
  }
 }
 @Test public void tableDeltaNamesAndCountsOnlyWithoutLeakingContents()throws Exception{
  try(Fixture f=new Fixture()){
   var w=RoomSupportSQLite.getSupportWrapper(f.live);
   w.execSQL("INSERT INTO misiones VALUES (88,'synthetic mission confidential marker')");
   var a=f.verify(new AtomicLong(100));assertEquals(12,a.unchangedTables);assertEquals(13,a.totalTables);
   assertEquals("misiones: 0 → 1",a.changedTableSummary());
   assertFalse(a.changedTableSummary().contains("confidential marker"));
   assertEquals(30,a.unchanged);assertEquals(0,a.missing);
   assertThrows(UnsupportedOperationException.class,()->a.tables.clear());
  }
 }
 @Test public void changedAndMissingAreDetectedWithoutRestore()throws Exception{
  try(Fixture f=new Fixture()){
   var w=RoomSupportSQLite.getSupportWrapper(f.live);
   w.execSQL("UPDATE recuerdos SET frase='synthetic correction' WHERE id=1");w.execSQL("DELETE FROM recuerdos WHERE id=2");
   var a=f.verify(new AtomicLong(100));assertEquals(30,a.before);assertEquals(29,a.current);assertEquals(28,a.unchanged);assertEquals(1,a.changed);assertEquals(1,a.missing);assertEquals(0,a.added);
   assertEquals(29,f.live.recuerdoDao().contarTodos());
  }
 }
 @Test public void revokedAndCorruptIndexNeverClaimVerified()throws Exception{
  try(Fixture f=new Fixture()){
   assertThrows(IllegalStateException.class,()->f.verify(new AtomicLong(0)));
   var w=RoomSupportSQLite.getSupportWrapper(f.live);
   w.execSQL("DROP TRIGGER salve_fts5_update");
   assertThrows(RuntimeException.class,()->f.verify(new AtomicLong(100)));
   assertEquals(30,f.live.recuerdoDao().contarTodos());
  }
 }
}
