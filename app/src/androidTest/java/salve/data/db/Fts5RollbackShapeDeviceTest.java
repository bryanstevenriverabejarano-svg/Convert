package salve.data.db;
import android.content.Context;
import androidx.room.Room;
import androidx.room.support.RoomSupportSQLite;
import androidx.sqlite.SQLiteConnection;
import androidx.sqlite.SQLiteStatement;
import androidx.sqlite.driver.bundled.BundledSQLiteDriver;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.util.UUID;
@RunWith(AndroidJUnit4.class)
public class Fts5RollbackShapeDeviceTest {
 @Test public void actualRollbackBuilderPreservesNewV9WritesAndFormerPlatformCanReopen(){
  Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();String name="salve-fts5-fixture-"+UUID.randomUUID()+".db";
  try{
   MemoriaFts5RehearsalDatabase newDb=MemoriaFts5RehearsalDatabase.fixture(c,name,-1).build();
   try{
    RecuerdoEntity row=new RecuerdoEntity();row.frase="created after v9";row.timestamp=123;row.etiquetas="[]";newDb.recuerdoDao().insertRecuerdo(row);
    assertEquals(1,newDb.recuerdoDao().buscarIndice("\"created\"",false,8).size());
   }finally{newDb.close();}
   MemoriaDatabase rollback=MemoriaDatabase.builder(c,name).build();
   try{assertEquals(1,rollback.recuerdoDao().contarTodos());assertEquals("created after v9",rollback.recuerdoDao().primerRecuerdo().frase);assertEquals(8,RoomSupportSQLite.getSupportWrapper(rollback).getVersion());}
   finally{rollback.close();}
   try(SQLiteConnection raw=new BundledSQLiteDriver().open(c.getDatabasePath(name).getAbsolutePath());SQLiteStatement s=raw.prepare("SELECT sql FROM sqlite_master WHERE name='recuerdos_fts'")){
    assertTrue(s.step());assertTrue(s.getText(0).toLowerCase(java.util.Locale.ROOT).contains("fts4"));
   }
   MemoriaDatabase stock=Room.databaseBuilder(c,MemoriaDatabase.class,name).build();
   try{assertEquals("created after v9",stock.recuerdoDao().primerRecuerdo().frase);assertEquals(1,stock.recuerdoDao().buscarIndice("\"created\"",false,8).size());}
   finally{stock.close();}
  }finally{c.deleteDatabase(name);}
 }
}
