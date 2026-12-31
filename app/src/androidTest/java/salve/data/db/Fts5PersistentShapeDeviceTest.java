package salve.data.db;
import android.content.Context;
import androidx.sqlite.SQLiteConnection;
import androidx.sqlite.SQLiteStatement;
import androidx.sqlite.driver.bundled.BundledSQLiteDriver;
import androidx.room.support.RoomSupportSQLite;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.util.UUID;
@RunWith(AndroidJUnit4.class)
public class Fts5PersistentShapeDeviceTest {
 private static String fixture(){return "salve-fts5-fixture-"+UUID.randomUUID()+".db";}
 @Test public void actualDatabaseBuilderMigratesV8AndPersistsExactlyOneIndex(){
  Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();String name=fixture();
  try{
   MemoriaFts4RollbackDatabase old=MemoriaFts4RollbackDatabase.builder(c,name).build();
   try{RecuerdoEntity r=new RecuerdoEntity();r.frase="synthetic prior cafe";r.timestamp=50;r.etiquetas="[]";old.recuerdoDao().insertRecuerdo(r);}finally{old.close();}
   MemoriaDatabase db=MemoriaDatabase.builder(c,name).build();
   try{
    assertEquals(1,db.recuerdoDao().buscarIndice("\"prior\" AND \"cafe\"",false,8).size());
    assertEquals(9,RoomSupportSQLite.getSupportWrapper(db).getVersion());
    RecuerdoEntity r=new RecuerdoEntity();r.frase="new data";r.timestamp=60;r.etiquetas="[]";db.recuerdoDao().insertRecuerdo(r);
    assertEquals(2,db.recuerdoDao().contarTodos());
   }finally{db.close();}
   try(SQLiteConnection raw=new BundledSQLiteDriver().open(c.getDatabasePath(name).getAbsolutePath())){Fts5SchemaGuard.verify(raw);Fts5SchemaRehearsal.exec(raw,"INSERT INTO recuerdos_fts(recuerdos_fts,rank) VALUES('integrity-check',1)");}
   MemoriaDatabase reopened=MemoriaDatabase.builder(c,name).build();try{assertEquals(2,reopened.recuerdoDao().contarTodos());}finally{reopened.close();}
  }finally{c.deleteDatabase(name);}
 }
 @Test public void productionBuilderRejectsMissingSynchronizationTriggerWithoutErasingMemory(){
  Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();String name=fixture();
  try{
   MemoriaDatabase db=MemoriaDatabase.builder(c,name).build();
   try{RecuerdoEntity r=new RecuerdoEntity();r.frase="synthetic original";r.timestamp=50;db.recuerdoDao().insertRecuerdo(r);}finally{db.close();}
   try(SQLiteConnection raw=new BundledSQLiteDriver().open(c.getDatabasePath(name).getAbsolutePath())){Fts5SchemaRehearsal.exec(raw,"DROP TRIGGER salve_fts5_update");}
   MemoriaDatabase rejected=MemoriaDatabase.builder(c,name).build();
   try{assertThrows(RuntimeException.class,()->rejected.recuerdoDao().contarTodos());}finally{rejected.close();}
   try(SQLiteConnection raw=new BundledSQLiteDriver().open(c.getDatabasePath(name).getAbsolutePath());SQLiteStatement s=raw.prepare("SELECT frase FROM recuerdos")){assertTrue(s.step());assertEquals("synthetic original",s.getText(0));}
  }finally{c.deleteDatabase(name);}
 }
}
