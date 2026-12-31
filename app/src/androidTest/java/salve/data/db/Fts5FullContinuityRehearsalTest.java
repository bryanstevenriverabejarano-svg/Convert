package salve.data.db;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import android.content.Context;
import androidx.sqlite.SQLiteConnection;
import androidx.sqlite.SQLiteStatement;
import androidx.sqlite.driver.bundled.BundledSQLiteDriver;
import java.io.File;
import java.util.*;

@RunWith(AndroidJUnit4.class)
public class Fts5FullContinuityRehearsalTest {
 private static String fixture(){return "salve-fts5-fixture-"+UUID.randomUUID()+".db";}
 private static final String[] TABLES={"recuerdos","reflexiones","misiones","plugins","sync_events","knowledge_nodes","knowledge_relations","memory_sync_state","agent_research_tasks","agent_control","agent_runs","agent_subscriptions","agent_tool_stats"};
 private static void seed(SQLiteConnection db){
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
   "INSERT INTO agent_subscriptions VALUES('sub','goal','event','bridge',1,60000,113)",
   "INSERT INTO agent_subscriptions VALUES('inactive','goal','event','bridge',0,60000,114)",
   "INSERT INTO agent_tool_stats VALUES('tool',5,2,114,115)"
  })Fts5SchemaRehearsal.exec(db,sql);
 }
 private static Map<String,List<String>> snapshot(SQLiteConnection db){
  Map<String,List<String>> all=new LinkedHashMap<>();
  for(String t:TABLES){
   List<String> rows=new ArrayList<>();
   try(SQLiteStatement s=db.prepare("SELECT * FROM "+t+" ORDER BY 1")){
    while(s.step()){
     StringBuilder row=new StringBuilder();for(int i=0;i<s.getColumnCount();i++){
      int type=s.getColumnType(i);row.append(type).append(':');
      if(!s.isNull(i)){String v=type==1?Long.toString(s.getLong(i)):type==2?Double.toString(s.getDouble(i)):type==4?Arrays.toString(s.getBlob(i)):s.getText(i);
       row.append(v.length()).append(':').append(v);}
      row.append(';');
     } rows.add(row.toString());
    }
   }all.put(t,rows);
  }return all;
 }
 private static SQLiteConnection open(Context c,String name){return new BundledSQLiteDriver().open(c.getDatabasePath(name).getAbsolutePath());}
 @Test public void allCanonicalTablesAndBackupSurviveBothDirections(){
  Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();String name=fixture(),backup=fixture();
  try{
   MemoriaFts4RollbackDatabase before=MemoriaFts4RollbackDatabase.builder(c,name).build();
   try{assertEquals(0,before.recuerdoDao().contarTodos());}finally{before.close();}
   Map<String,List<String>> expected;
   try(SQLiteConnection raw=open(c,name)){seed(raw);expected=snapshot(raw);}
   MemoriaFts5RehearsalDatabase after=MemoriaFts5RehearsalDatabase.fixture(c,name,-1).build();
   Map<String,List<String>> updated;
   try{
    assertEquals(1,after.recuerdoDao().buscarIndice("\"library\" AND \"coffee\"",false,8).size());
    assertTrue(after.memorySyncStateDao().get("fixture:tombstone").deleted);
    assertEquals(1,after.researchTaskDao().pendingCount());
    assertEquals(1,after.agentDao().subscriptions().size());
    try(SQLiteConnection raw=open(c,name)){assertEquals(expected,snapshot(raw));}
    RecuerdoEntity newRow=new RecuerdoEntity(); newRow.frase="newmemory alpha"; newRow.timestamp=222;newRow.etiquetas="[]";after.recuerdoDao().insertRecuerdo(newRow);
    try(SQLiteConnection raw=open(c,name)){
     Fts5SchemaRehearsal.exec(raw,"UPDATE recuerdos SET frase='newmemory beta' WHERE frase='newmemory alpha'");
     Fts5SchemaRehearsal.exec(raw,"INSERT INTO recuerdos_fts(recuerdos_fts,rank) VALUES('integrity-check',1)");
     updated=snapshot(raw);File dst=c.getDatabasePath(backup);
     Fts5SchemaRehearsal.exec(raw,"VACUUM INTO '"+dst.getAbsolutePath().replace("'","''")+"'");
    }
    assertTrue(after.recuerdoDao().buscarIndice("\"alpha\"",false,8).isEmpty());
    assertEquals(1,after.recuerdoDao().buscarIndice("\"beta\"",false,8).size());
   }finally{after.close();}
   MemoriaFts5RehearsalDatabase restored=MemoriaFts5RehearsalDatabase.fixture(c,backup,-1).build();
   try{assertEquals(2,restored.recuerdoDao().contarTodos());assertEquals(1,restored.recuerdoDao().buscarIndice("\"beta\"",false,8).size());}
   finally{restored.close();}
   try(SQLiteConnection raw=open(c,backup)){assertEquals(updated,snapshot(raw));}
   MemoriaFts4RollbackDatabase rollback=MemoriaFts4RollbackDatabase.builder(c,name).setDriver(new BundledSQLiteDriver()).addMigrations(Fts5SchemaRehearsal.reverse()).build();
   try{assertEquals(2,rollback.recuerdoDao().contarTodos());assertEquals(1,rollback.recuerdoDao().buscarIndice("\"beta\"",false,8).size());}
   finally{rollback.close();}
   try(SQLiteConnection raw=open(c,name)){assertEquals(updated,snapshot(raw));}
   MemoriaFts4RollbackDatabase stock=MemoriaFts4RollbackDatabase.builder(c,name).build();
   try{assertEquals(2,stock.recuerdoDao().contarTodos());assertEquals(1,stock.recuerdoDao().buscarIndice("\"beta\"",false,8).size());}
   finally{stock.close();}
  }finally{c.deleteDatabase(name);c.deleteDatabase(backup);}
 }
 @Test public void freshV9AndRollbackOnEveryDdlStage(){
  Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();String fresh=fixture();
  try{
   MemoriaFts5RehearsalDatabase db=MemoriaFts5RehearsalDatabase.fixture(c,fresh,-1).build();
   try{RecuerdoEntity r=new RecuerdoEntity();r.frase="fresh index";r.timestamp=42;db.recuerdoDao().insertRecuerdo(r);
    assertEquals(1,db.recuerdoDao().buscarIndice("\"fresh\"",false,8).size());}
   finally{db.close();}
  }finally{c.deleteDatabase(fresh);}
  for(int fault=0;fault<13;fault++){
   String name=fixture();
   try{
    MemoriaFts4RollbackDatabase old=MemoriaFts4RollbackDatabase.builder(c,name).build();
    try{assertEquals(0,old.recuerdoDao().contarTodos());}finally{old.close();}
    Map<String,List<String>> expected;
    try(SQLiteConnection raw=open(c,name)){seed(raw);expected=snapshot(raw);}
    MemoriaFts5RehearsalDatabase rejected=MemoriaFts5RehearsalDatabase.fixture(c,name,fault).build();
    try{rejected.recuerdoDao().contarTodos();fail("Expected rollback at "+fault);}
    catch(RuntimeException expectedFailure){}finally{rejected.close();}
    MemoriaFts4RollbackDatabase original=MemoriaFts4RollbackDatabase.builder(c,name).build();
    try{assertEquals(1,original.recuerdoDao().buscarIndice("\"library\"",false,8).size());}
    finally{original.close();}
    try(SQLiteConnection raw=open(c,name)){assertEquals(expected,snapshot(raw));}
   }finally{c.deleteDatabase(name);}
  }
 }
}
