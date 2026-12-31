package salve.data.db;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.io.File;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
@RunWith(AndroidJUnit4.class)
public class LocalFts5SafetyCopyTest {
 @Test public void actualV8SnapshotAndRevokedSessionPreserveOriginalAndPriorCopy()throws Exception{
  Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();String id=UUID.randomUUID().toString();String name="salve-fts5-fixture-"+id+".db";
  File dir=new File(c.getNoBackupFilesDir(),"fts5-backup-fixture-"+id);
  MemoriaDatabase db=MemoriaDatabase.builder(c,name).build();
  try{
   for(int i=0;i<120;i++){RecuerdoEntity r=new RecuerdoEntity();r.frase="synthetic memory "+i;r.timestamp=i+1;r.etiquetas="[]";db.recuerdoDao().insertRecuerdo(r);}
   AtomicLong owner=new AtomicLong(100);
   LocalFts5SafetyCopy.Result result=LocalFts5SafetyCopy.createChecked(db.getOpenHelper().getWritableDatabase(),dir,owner::get,100);
   assertEquals(120,result.memories);assertEquals(13,result.tables);assertTrue(result.bytes>0);
   File copy=new File(dir,"memory-v8.db");
   try(SQLiteDatabase read=SQLiteDatabase.openDatabase(copy.getPath(),null,SQLiteDatabase.OPEN_READONLY);Cursor r=read.rawQuery("SELECT frase FROM recuerdos ORDER BY id",null)){
    int i=0;while(r.moveToNext())assertEquals("synthetic memory "+i++,r.getString(0));assertEquals(120,i);
   }
   long oldSize=copy.length();owner.set(0);
   assertThrows(IllegalStateException.class,()->LocalFts5SafetyCopy.createChecked(db.getOpenHelper().getWritableDatabase(),dir,owner::get,100));
   assertEquals(oldSize,copy.length());assertEquals(120,db.recuerdoDao().contarTodos());
  }finally{db.close();c.deleteDatabase(name);File[] files=dir.listFiles();if(files!=null)for(File f:files)f.delete();dir.delete();}
 }

 @Test public void snapshotAllCanonicalTablesAndAtomicReplacement()throws Exception{
  Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();String id=UUID.randomUUID().toString();String name="salve-fts5-fixture-"+id+".db";
  File dir=new File(c.getNoBackupFilesDir(),"fts5-backup-fixture-"+id);
  MemoriaDatabase db=MemoriaDatabase.builder(c,name).build();
  try{
   androidx.sqlite.db.SupportSQLiteDatabase raw=db.getOpenHelper().getWritableDatabase();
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
   AtomicLong owner=new AtomicLong(100);
   assertEquals(1,LocalFts5SafetyCopy.createChecked(raw,dir,owner::get,100).memories);
   RecuerdoEntity row=new RecuerdoEntity();row.frase="after first copy";row.timestamp=222;db.recuerdoDao().insertRecuerdo(row);
   assertEquals(2,LocalFts5SafetyCopy.createChecked(raw,dir,owner::get,100).memories);
   File copy=new File(dir,"memory-v8.db");
   try(SQLiteDatabase read=SQLiteDatabase.openDatabase(copy.getPath(),null,SQLiteDatabase.OPEN_READONLY)){
    for(String table:new String[]{"recuerdos","reflexiones","misiones","plugins","sync_events","knowledge_nodes","knowledge_relations","memory_sync_state","agent_research_tasks","agent_control","agent_runs","agent_subscriptions","agent_tool_stats"}){
     try(Cursor cursor=read.rawQuery("SELECT COUNT(*) FROM "+table,null)){assertTrue(cursor.moveToFirst());assertEquals(table.equals("recuerdos")||table.equals("knowledge_nodes")?2:1,cursor.getInt(0));}
    }
   }
   java.util.concurrent.atomic.AtomicInteger checks=new java.util.concurrent.atomic.AtomicInteger();
   assertThrows(IllegalStateException.class,()->LocalFts5SafetyCopy.createChecked(raw,dir,()->checks.incrementAndGet()<10?100:0,100));
   try(SQLiteDatabase read=SQLiteDatabase.openDatabase(copy.getPath(),null,SQLiteDatabase.OPEN_READONLY);Cursor r=read.rawQuery("SELECT COUNT(*) FROM recuerdos",null)){assertTrue(r.moveToFirst());assertEquals(2,r.getInt(0));}
  }finally{db.close();c.deleteDatabase(name);File[] files=dir.listFiles();if(files!=null)for(File f:files)f.delete();dir.delete();}
 }
}
