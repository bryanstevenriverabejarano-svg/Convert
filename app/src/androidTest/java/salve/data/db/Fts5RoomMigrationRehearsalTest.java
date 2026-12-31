package salve.data.db;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.util.*;
import android.content.Context;
import androidx.sqlite.SQLiteConnection;
import androidx.sqlite.SQLiteStatement;
import androidx.sqlite.driver.bundled.BundledSQLiteDriver;

@RunWith(AndroidJUnit4.class)
public class Fts5RoomMigrationRehearsalTest {
 private static String fixture(){return "salve-fts5-fixture-"+UUID.randomUUID()+".db";}
 private static void populate(Context context,String name){
   MemoriaFts4RollbackDatabase old=MemoriaFts4RollbackDatabase.builder(context,name).build();
   try{old.runInTransaction(()->{
       for(int i=1;i<=120;i++){RecuerdoEntity row=new RecuerdoEntity();row.id=i;row.frase=i%2==0?"biblioteca caf\u00e9":"bosque verde";row.etiquetas=i%3==0?"[\"manifiesto\"]":"[\"memoria_manual\"]";row.timestamp=i%11==0?0:1000+i;row.binario=i%5==0?null:"0101-"+i;row.emocion=i%7==0?null:"calma";row.intensidad=i%10;old.recuerdoDao().insertRecuerdo(row);}
   });}finally{old.close();}
 }
 private static List<Integer> ids(List<RecuerdoEntity> rows){List<Integer> ids=new ArrayList<>();for(RecuerdoEntity e:rows)ids.add(e.id);return ids;}
 @Test public void actualRoom8To9MigrationPreservesAllRowsAndQueries(){
   Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();String name=fixture();populate(c,name);
   try{
    MemoriaFts4RollbackDatabase before=MemoriaFts4RollbackDatabase.builder(c,name).build();
    List<RecuerdoEntity> originals;List<Integer> expected;int count;
    try{originals=before.recuerdoDao().pageForCloud(0,200);expected=ids(before.recuerdoDao().buscarIndice("\"biblioteca\" \"cafe\"",true,8));count=before.recuerdoDao().explorerCount(200,false,0,0,true,"\"cafe\"");}
    finally{before.close();}
    MemoriaFts5RehearsalDatabase after=MemoriaFts5RehearsalDatabase.fixture(c,name,-1).build();
    try{
       RecuerdoDao dao=after.recuerdoDao();List<RecuerdoEntity> restored=dao.pageForCloud(0,200);
       assertEquals(120,restored.size());
       for(int i=0;i<originals.size();i++){RecuerdoEntity x=originals.get(i),y=restored.get(i);assertEquals(x.id,y.id);assertEquals(x.timestamp,y.timestamp);assertEquals(x.frase,y.frase);assertEquals(x.binario,y.binario);assertEquals(x.etiquetas,y.etiquetas);assertEquals(x.emocion,y.emocion);assertEquals(x.intensidad,y.intensidad);}
       assertEquals(expected,ids(dao.buscarIndice("\"biblioteca\" AND \"cafe\"",true,8)));
       assertEquals(count,dao.explorerCount(200,false,0,0,true,"\"cafe\""));
       RecuerdoEntity first=dao.explorerFirst(200,false,0,0,true,"\"cafe\"");assertNotNull(first);
       RecuerdoEntity next=dao.explorerNext(200,false,0,0,true,"\"cafe\"",first.timestamp,first.id);assertNotNull(next);
       assertEquals(first.id,dao.explorerPrevious(200,false,0,0,true,"\"cafe\"",next.timestamp,next.id).id);
       assertEquals(first.id,dao.explorerCurrent(200,false,0,0,true,"\"cafe\"",first.id).id);
       assertNotNull(dao.explorerLast(200,false,0,0,true,"\"cafe\""));
       assertEquals(0,dao.explorerCountNewer(200,false,0,0,true,"\"cafe\"",first.timestamp,first.id));
       RecuerdoEntity n=new RecuerdoEntity();n.frase="nuevoprueba";n.timestamp=99999;n.etiquetas="[\"marker\"]";dao.insertRecuerdo(n);
       assertEquals(1,dao.buscarIndice("\"nuevoprueba\"",false,8).size());
       dao.eliminarPorEtiqueta("marker");assertTrue(dao.buscarIndice("\"nuevoprueba\"",false,8).isEmpty());
       assertEquals(120,dao.contarTodos());
    }finally{after.close();}
    try(SQLiteConnection raw=new BundledSQLiteDriver().open(c.getDatabasePath(name).getAbsolutePath())){
       try(SQLiteStatement s=raw.prepare("SELECT sql FROM sqlite_master WHERE name='recuerdos_fts'")){assertTrue(s.step());assertTrue(s.getText(0).toLowerCase(Locale.ROOT).contains("using fts5"));}
       try(SQLiteStatement s=raw.prepare("SELECT count(*) FROM sqlite_master WHERE name IN ('recuerdos_fts_segments','recuerdos_fts_segdir')")){assertTrue(s.step());assertEquals(0,s.getInt(0));}
       Fts5SchemaRehearsal.exec(raw,"INSERT INTO recuerdos_fts(recuerdos_fts,rank) VALUES('integrity-check',1)");
    }
   }finally{c.deleteDatabase(name);}
 }
 @Test public void migrationFailureRollsBackActualRoomFixture(){
   Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();String name=fixture();populate(c,name);
   try{
    MemoriaFts5RehearsalDatabase rejected=MemoriaFts5RehearsalDatabase.fixture(c,name,7).build();
    try{rejected.recuerdoDao().contarTodos();fail("Expected synthetic migration failure");}catch(RuntimeException expected){}finally{rejected.close();}
    MemoriaFts4RollbackDatabase old=MemoriaFts4RollbackDatabase.builder(c,name).build();
    try{assertEquals(120,old.recuerdoDao().contarTodos());assertFalse(old.recuerdoDao().buscarIndice("\"cafe\"",false,8).isEmpty());}finally{old.close();}
   }finally{c.deleteDatabase(name);}
 }
}
