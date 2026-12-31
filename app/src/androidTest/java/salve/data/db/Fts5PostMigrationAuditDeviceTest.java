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
  }
 }
 @Test public void newMemoryAfterBackupIsNotMistakenForLoss()throws Exception{
  try(Fixture f=new Fixture()){
   RecuerdoEntity r=new RecuerdoEntity();r.frase="synthetic new memory";r.timestamp=50;r.etiquetas="[]";f.live.recuerdoDao().insertRecuerdo(r);
   var a=f.verify(new AtomicLong(100));assertEquals(30,a.before);assertEquals(31,a.current);assertEquals(30,a.unchanged);assertEquals(0,a.missing);assertEquals(0,a.changed);assertEquals(1,a.added);assertEquals(12,a.unchangedTables);
   assertEquals(31,f.live.recuerdoDao().contarTodos());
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

 @Test public void actualAllThirteenCanonicalTablesAndBackupUnchanged()throws Exception{
  Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
  String name="salve-fts5-fixture-"+UUID.randomUUID()+".db";
  File backup=File.createTempFile("salve-post-audit-all-", ".db", c.getCacheDir());assertTrue(backup.delete());
  try{
   MemoriaFts4RollbackDatabase old=MemoriaFts4RollbackDatabase.builder(c,name).build();
   try{
    androidx.sqlite.db.SupportSQLiteDatabase raw=old.getOpenHelper().getWritableDatabase();
   for(String sql:new String[]{
     "INSERT INTO recuerdos VALUES(7,'library coffee','neutral',5,'[]','artifact',101)",
     "INSERT INTO reflexiones VALUES(8,'note','synthetic',0.2,'curious','local',0.3,'pending',102)",
     "INSERT INTO misiones VALUES(9,'retain history')",
     "INSERT INTO plugins VALUES(10,'fixture','1','/fixture/tool',0.5,103)",
     "INSERT INTO sync_events VALUES(11,'fixture sync',105,2)",
     "INSERT INTO knowledge_nodes VALUES(12,'library','place','neutral','summary','[]',1,106)",
     "INSERT INTO knowledge_nodes VALUES(13,'book','object','neutral','summary','[]',2,107)",
     "INSERT INTO knowledge_relations VALUES(14,12,13,'relates',0.5,'association',108)",
     "INSERT INTO memory_sync_state VALUES('fixture:tombstone',109,1)",
     "INSERT INTO agent_research_tasks VALUES('task','question','QUEUED','',NULL,NULL,0,110,110,0,0)",
     "INSERT INTO agent_control VALUES(1,1)",
     "INSERT INTO agent_runs VALUES('run','DONE','fixture','journal',111,112,0)",
     "INSERT INTO agent_subscriptions VALUES('sub','goal','event','bridge',0,60000,113)",
     "INSERT INTO agent_tool_stats VALUES('tool',5,2,114,115)"
   })raw.execSQL(sql);

    raw.execSQL("VACUUM INTO '"+backup.getPath().replace("'","''")+"'");
   }finally{old.close();}
   byte[] original=java.security.MessageDigest.getInstance("SHA-256").digest(java.nio.file.Files.readAllBytes(backup.toPath()));
   MemoriaDatabase live=MemoriaDatabase.builder(c,name).build();
   try(SQLiteDatabase read=SQLiteDatabase.openDatabase(backup.getPath(),null,SQLiteDatabase.OPEN_READONLY)){
    androidx.sqlite.db.SupportSQLiteDatabase wrapper=RoomSupportSQLite.getSupportWrapper(live);
    for(String table:Fts5PostMigrationAudit.TABLES)try(android.database.Cursor a=read.rawQuery("SELECT COUNT(*) FROM "+table,null)){
       assertTrue(a.moveToFirst());assertTrue(a.getInt(0)>0);
    }
    var a=Fts5PostMigrationAudit.verifyChecked(wrapper,read,()->100,100);
    assertEquals(1,a.before);assertEquals(1,a.current);assertEquals(1,a.unchanged);assertEquals(13,a.unchangedTables);
    // Legitimate change in another canonical table must be visible, not mistaken for loss of recuerdos.
    wrapper.execSQL("DELETE FROM misiones WHERE id=9");
    var b=Fts5PostMigrationAudit.verifyChecked(wrapper,read,()->100,100);
    assertEquals(1,b.unchanged);assertEquals(0,b.missing);assertEquals(0,b.changed);assertEquals(12,b.unchangedTables);
    assertArrayEquals(original,java.security.MessageDigest.getInstance("SHA-256").digest(java.nio.file.Files.readAllBytes(backup.toPath())));
   }finally{live.close();}
  }finally{c.deleteDatabase(name);if(backup.exists())backup.delete();}
 }
}
