package salve.core.memory;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import salve.data.db.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
@RunWith(AndroidJUnit4.class)
public class Fts5OwnerSearchDeviceTest {
 @Test public void actualRoomTransactionAndNewUpdatedDeletedRecords(){
    android.content.Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
    MemoriaDatabase db=androidx.room.Room.inMemoryDatabaseBuilder(context,MemoriaDatabase.class).build();
    try {
      RecuerdoDao dao=db.recuerdoDao();
      add(dao,1,"biblioteca caf\u00e9",9,"[\"memoria_manual\"]");
      add(dao,2,"biblioteca caf\u00e9",10,"[\"manifiesto\"]");
      add(dao,3,"biblioteca otro",20,null);
      db.runInTransaction(()->{try(Fts5OwnerSearch.Snapshot snap=new Fts5OwnerSearch.Snapshot(dao,()->true)){
        assertEquals(Arrays.asList(2,1),ids(snap.search("\"biblioteca\" AND \"cafe\"",false,8,false)));
        assertEquals(Collections.singletonList(1),ids(snap.search("\"biblioteca\" AND \"cafe\"",true,8,false)));
        assertEquals(Arrays.asList(1,2),ids(snap.search("\"biblioteca\" AND \"cafe\"",false,8,true)));
      }});
      dao.eliminarPorEtiqueta("memoria_manual");add(dao,4,"biblioteca caf\u00e9",30,"[\"memoria_manual\"]");
      db.runInTransaction(()->{try(Fts5OwnerSearch.Snapshot snap=new Fts5OwnerSearch.Snapshot(dao,()->true)){
        assertEquals(Collections.singletonList(4),ids(snap.search("\"biblioteca\" AND \"cafe\"",true,8,false)));
      }});
      AtomicBoolean allowed=new AtomicBoolean(true);
      try(Fts5OwnerSearch.Snapshot snap=new Fts5OwnerSearch.Snapshot(dao,allowed::get)){
       allowed.set(false);try{snap.search("\"cafe\"",false,8,false);fail();}catch(IllegalStateException expected){}
      }
      MemorySearchService.Result declined=Fts5OwnerSearch.route(db,()->false,()->true).search("biblioteca caf\u00e9",MemorySearchQuery.contextual("biblioteca caf\u00e9"),true,4,null,MemorySalience.When.ANY,null,null,0);
      assertTrue(declined.failed);assertTrue(declined.records.isEmpty());
      MemorySearchService.Result fallback=Fts5OwnerSearch.route(db,()->true,()->false).search("biblioteca caf\u00e9",MemorySearchQuery.contextual("biblioteca caf\u00e9"),true,4,null,MemorySalience.When.ANY,null,null,0);
      assertFalse(fallback.failed);
      MemorySearchService.Result live=Fts5OwnerSearch.route(db,()->true,()->true).search("biblioteca caf\u00e9",MemorySearchQuery.contextual("biblioteca caf\u00e9"),true,4,null,MemorySalience.When.ANY,null,null,0);
      assertFalse(live.failed);
      assertTrue(ids(live.records).contains(4));

    }finally{db.close();}
 }
 private static void add(RecuerdoDao dao,int id,String text,long time,String tags){
    RecuerdoEntity e=new RecuerdoEntity();e.id=id;e.frase=text;e.timestamp=time;e.etiquetas=tags;dao.insertRecuerdo(e);
 }
 private static List<Integer> ids(List<RecuerdoEntity> rows){List<Integer> ids=new ArrayList<>();for(RecuerdoEntity e:rows)ids.add(e.id);return ids;}
}
