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
}
