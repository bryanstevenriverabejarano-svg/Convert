package salve.data.sync;

import android.app.Application;
import android.content.Context;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import salve.core.memory.ConversationMemoryGrounding;
import salve.data.db.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=28,application=Application.class)
public class MemoryCloudBackfillTest {
    private Context context;
    private MemoriaDatabase db;
    @Before public void setup() { context=RuntimeEnvironment.getApplication(); context.deleteDatabase("memory-backfill-test"); open(); }
    private void open() { db=MemoriaDatabase.builder(context,"memory-backfill-test").allowMainThreadQueries().build(); }
    @After public void cleanup() { db.close(); context.deleteDatabase("memory-backfill-test"); }
    private void add(String text,long time,String tags) {
        RecuerdoEntity row=new RecuerdoEntity(); row.frase=text; row.timestamp=time; row.etiquetas=tags;
        db.recuerdoDao().insertRecuerdo(row);
    }
    @Test public void pausedMemoriesRemainLocalAfterResumeAndRestart() {
        add("Local",1000,"[]"); add("Otro",2000,"[]");
        assertFalse(MemoryCloudBackfill.enqueueBatch(db,2,()->false));
        assertFalse(MemoryCloudBackfill.enqueueBatch(db,2,()->true));
        assertTrue(db.syncEventDao().getPending(10).isEmpty());
        db.close(); open();
        assertFalse(MemoryCloudBackfill.enqueueBatch(db,2,()->true));
        assertEquals(2,db.recuerdoDao().pageForCloud(0,200).size());
        assertTrue(db.syncEventDao().getPending(10).isEmpty());
    }
    @Test public void onlyCurrentGrantRowsAreEligible() {
        CloudOutboxPolicy.Grant a=CloudOutboxPolicy.issue("api.pcloud.com:1",100);
        CloudOutboxPolicy.Grant b=CloudOutboxPolicy.issue("api.pcloud.com:1",200);
        SyncEventEntity old=new SyncEventEntity(); old.createdAt=500; old.payload="{}";
        long first=db.syncEventDao().insert(old);
        db.memorySyncStateDao().put(MemorySyncStateEntity.of(a.receipt(first),500,false));
        SyncEventEntity terminal=new SyncEventEntity(); terminal.createdAt=300; terminal.payload="{}"; terminal.tries=5;
        long exhausted=db.syncEventDao().insert(terminal);
        db.memorySyncStateDao().put(MemorySyncStateEntity.of(b.receipt(exhausted),300,false));
        SyncEventEntity unbound=new SyncEventEntity(); unbound.createdAt=600; unbound.payload="{}";
        db.syncEventDao().insert(unbound);
        SyncEventEntity current=new SyncEventEntity(); current.createdAt=250; current.payload="{}";
        long eligible=db.syncEventDao().insert(current);
        db.memorySyncStateDao().put(MemorySyncStateEntity.of(b.receipt(eligible),250,false));
        assertEquals(1,db.syncEventDao().getAuthorizedPending(b.prefix(),5,10).size());
        assertEquals(eligible,db.syncEventDao().getAuthorizedPending(b.prefix(),5,10).get(0).id);
        assertEquals(0,db.syncEventDao().markAuthorizedSynced(first,0,b.receipt(first)));
        assertEquals(1,db.syncEventDao().markAuthorizedSynced(eligible,0,b.receipt(eligible)));
        assertEquals(0,db.syncEventDao().authorizedPendingCount(b.prefix(),5));
    }
    @Test public void serializedMemoryCanRestoreToSameSharedEvidenceStoreWithoutDuplicates() {
        add("Conocimos el proyecto Orión",1000,"[\"hecho_usuario\"]");
        String payload=CloudMemoryImporter.serialize(db.recuerdoDao().pageForCloud(0,200).get(0));
        Context app=context;
        MemoriaDatabase recovered=MemoriaDatabase.builder(app,"memory-recovered-test").allowMainThreadQueries().build();
        try {
            recovered.runInTransaction(()->{
                CloudMemoryImporter importer=new CloudMemoryImporter(recovered.recuerdoDao(),recovered.memorySyncStateDao());
                assertTrue(importer.ingest(payload,9999)); assertFalse(importer.ingest(payload,9999));
            });
            assertEquals(1,recovered.recuerdoDao().pageForCloud(0,200).size());
            for(int model=0;model<3;model++) {
                ConversationMemoryGrounding memory=new ConversationMemoryGrounding(recovered.recuerdoDao(),null,null);
                assertTrue(memory.retrieve("¿Recuerdas el proyecto orion?").getContext().contains("Orión"));
                assertTrue(memory.retrieve("tu primer recuerdo conmigo").getDirectAnswer().contains("Orión"));
            }
        } finally { recovered.close(); context.deleteDatabase("memory-recovered-test"); }
    }
}
