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
import java.util.UUID;

@RunWith(AndroidJUnit4.class)
public class Fts5WrapperContinuityTest {
 @Test public void actualSupportWrapperCanReadWriteRollbackAndBackup()throws Exception{
  Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
  String name="salve-fts5-fixture-"+UUID.randomUUID()+".db",copy="salve-fts5-fixture-"+UUID.randomUUID()+".db";
  try{
   MemoriaFts5RehearsalDatabase db=MemoriaFts5RehearsalDatabase.fixture(c,name,-1).build();
   try{
    RecuerdoEntity row=new RecuerdoEntity();row.frase="fixture text";row.timestamp=123;row.etiquetas="[]";db.recuerdoDao().insertRecuerdo(row);
    SupportSQLiteDatabase wrapper=RoomSupportSQLite.getSupportWrapper(db);
    assertEquals(9,wrapper.getVersion());
    try(Cursor cursor=wrapper.query("SELECT COUNT(*) FROM recuerdos")){assertTrue(cursor.moveToFirst());assertEquals(1,cursor.getInt(0));}
    wrapper.beginTransaction();
    try{wrapper.execSQL("UPDATE recuerdos SET frase='temporary change'");}
    finally{wrapper.endTransaction();}
    assertEquals("fixture text",db.recuerdoDao().primerRecuerdo().frase);
    db.runInTransaction(()->wrapper.execSQL("UPDATE recuerdos SET frase='durable change'"));
    assertEquals(1,db.recuerdoDao().buscarIndice("\"durable\"",false,8).size());
    assertTrue(db.recuerdoDao().buscarIndice("\"fixture\"",false,8).isEmpty());
    wrapper.execSQL("VACUUM INTO '"+c.getDatabasePath(copy).getAbsolutePath().replace("'","''")+"'");
   }finally{db.close();}
   MemoriaFts5RehearsalDatabase restored=MemoriaFts5RehearsalDatabase.fixture(c,copy,-1).build();
   try{assertEquals("durable change",restored.recuerdoDao().primerRecuerdo().frase);assertEquals(1,restored.recuerdoDao().buscarIndice("\"durable\"",false,8).size());}
   finally{restored.close();}
  }finally{c.deleteDatabase(name);c.deleteDatabase(copy);}
 }
}
