package salve.data.db;
import android.content.Context;
import androidx.sqlite.SQLiteConnection;
import androidx.sqlite.SQLiteStatement;
import androidx.sqlite.driver.bundled.BundledSQLiteDriver;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class Fts5LegacySchemaRehearsalTest {
 private static String asset(String n)throws Exception{
  try(InputStream in=InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("fts5-rehearsal/"+n)){
   return new String(in.readAllBytes(),StandardCharsets.UTF_8);
  }
 }
 private static void create(SQLiteConnection db,int version)throws Exception{
  if(version<6){
   for(String sql:asset("memory-v4.sql").replaceAll("(?m)^--.*$","").split(";"))
    if(!sql.trim().isEmpty())Fts5SchemaRehearsal.exec(db,sql);
   if(version==5)Fts5SchemaRehearsal.exec(db,"CREATE TABLE memory_sync_state (key TEXT NOT NULL,updatedAt INTEGER NOT NULL,deleted INTEGER NOT NULL,PRIMARY KEY(key))");
  }else{
   for(JsonElement entity:JsonParser.parseString(asset("schema-"+version+".json")).getAsJsonObject().getAsJsonObject("database").getAsJsonArray("entities")){
    String table=entity.getAsJsonObject().get("tableName").getAsString();
    Fts5SchemaRehearsal.exec(db,entity.getAsJsonObject().get("createSql").getAsString().replace("${TABLE_NAME}",table));
    if(entity.getAsJsonObject().has("contentSyncTriggers"))
     for(JsonElement t:entity.getAsJsonObject().getAsJsonArray("contentSyncTriggers"))Fts5SchemaRehearsal.exec(db,t.getAsString());
    if(entity.getAsJsonObject().has("indices"))
     for(JsonElement t:entity.getAsJsonObject().getAsJsonArray("indices"))Fts5SchemaRehearsal.exec(db,t.getAsJsonObject().get("createSql").getAsString().replace("${TABLE_NAME}",table));
   }
  }
  Fts5SchemaRehearsal.exec(db,"INSERT INTO recuerdos VALUES(7,'legacy cafe','neutral',5,'[]','artifact',101)");
  Fts5SchemaRehearsal.exec(db,"INSERT INTO misiones VALUES(8,'retain history')");
  Fts5SchemaRehearsal.exec(db,"INSERT INTO sync_events VALUES(11,'fixture sync',105,2)");
  Fts5SchemaRehearsal.exec(db,"INSERT INTO knowledge_nodes VALUES(12,'library','place','neutral','summary','[]',1,106)");
  if(version>=5)Fts5SchemaRehearsal.exec(db,"INSERT INTO memory_sync_state VALUES('fixture:tombstone',109,1)");
  if(version>=6){
   Fts5SchemaRehearsal.exec(db,"INSERT INTO agent_control VALUES(1,1)");
   Fts5SchemaRehearsal.exec(db,"INSERT INTO agent_research_tasks VALUES('task','question','QUEUED','',NULL,NULL,0,110,110,0,0)");
  }
  Fts5SchemaRehearsal.exec(db,"PRAGMA user_version="+version);
 }
 private static void runLegacy(int version)throws Exception{
  Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();String name="salve-fts5-fixture-"+UUID.randomUUID()+".db";
  try{
   c.getDatabasePath(name).getParentFile().mkdirs();
   try(SQLiteConnection raw=new BundledSQLiteDriver().open(c.getDatabasePath(name).getAbsolutePath())){create(raw,version);}
   MemoriaFts5RehearsalDatabase db=MemoriaFts5RehearsalDatabase.fixture(c,name,-1).build();
   try{
    assertEquals("legacy cafe",db.recuerdoDao().primerRecuerdo().frase);
    assertEquals(7,db.recuerdoDao().buscarIndice("\"legacy\" AND \"cafe\"",false,4).get(0).id);
    assertEquals(2,db.syncEventDao().getPending(1).get(0).tries);
    assertEquals("library",db.knowledgeNodeDao().findById(12).etiqueta);
    if(version>=5)assertTrue(db.memorySyncStateDao().get("fixture:tombstone").deleted);
    if(version>=6){assertEquals(1,db.researchTaskDao().pendingCount());assertEquals(1,db.researchTaskDao().paused());}
   }finally{db.close();}
   try(SQLiteConnection raw=new BundledSQLiteDriver().open(c.getDatabasePath(name).getAbsolutePath())){
    try(SQLiteStatement s=raw.prepare("PRAGMA user_version")){assertTrue(s.step());assertEquals(9,s.getInt(0));}
    try(SQLiteStatement s=raw.prepare("SELECT sql FROM sqlite_master WHERE name='recuerdos_fts'")){assertTrue(s.step());assertTrue(s.getText(0).contains("fts5"));}
    Fts5SchemaRehearsal.exec(raw,"INSERT INTO recuerdos_fts(recuerdos_fts,rank) VALUES('integrity-check',1)");
   }
  }finally{c.deleteDatabase(name);}
 }
 @Test public void v4()throws Exception{runLegacy(4);}
 @Test public void v5()throws Exception{runLegacy(5);}
 @Test public void v6()throws Exception{runLegacy(6);}
 @Test public void v7()throws Exception{runLegacy(7);}
}
