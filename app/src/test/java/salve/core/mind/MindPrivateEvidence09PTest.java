package salve.core.mind;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.Collections;

/** Synthetic local records; no generator, autonomous cycle, or external access. */
public class MindPrivateEvidence09PTest {
    static final class Store implements SelfModelJournal.Store {
        String raw; boolean fail;
        @Override public String read(){return raw;}
        @Override public void write(String json)throws Exception {
            if(fail)throw new java.io.IOException("fixture");
            raw=json;
        }
    }

    @Test public void copiedReportCannotChangeOriginOrCreateRecordAfterClockRollback() {
        Store disk=new Store();long[] now={100};
        SelfActionLog log=new SelfActionLog(disk,()->now[0]);
        assertEquals("acciones:a1",log.record(SelfActionLog.Kind.READ,"ficticio","x",SelfActionLog.Origin.REQUEST));
        log.recent(1).get(0).origin=SelfActionLog.Origin.INDEPENDENT;
        assertEquals(SelfActionLog.Origin.REQUEST,log.recent(1).get(0).origin);
        now[0]=50;
        assertNull(log.record(SelfActionLog.Kind.READ,"otro",""));
        assertTrue(log.recent(-1).isEmpty());
        assertEquals(1,log.total(SelfActionLog.Kind.READ));
    }

    @Test public void duplicateCounterCannotOverwriteExistingAction() {
        Store disk=new Store();
        disk.raw="{\"schema\":1,\"nextId\":1,\"actions\":[{\"id\":\"a1\",\"kind\":\"READ\",\"at\":5}]}";
        String original=disk.raw;
        SelfActionLog log=new SelfActionLog(disk,()->100);
        assertNull(log.record(SelfActionLog.Kind.READ,"x",""));
        assertEquals(original,disk.raw);
        assertEquals(SelfActionLog.Origin.UNKNOWN,log.recent(1).get(0).origin);
    }

    @Test public void failedLessonSaveAndFutureSchemaNeverCreateDurableReceipt() {
        Store disk=new Store();disk.raw="{\"schema\":2,\"lessons\":[]}";
        String original=disk.raw;
        LessonBook book=new LessonBook(disk,()->100);
        assertNull(book.learn("yo","fixture","x","y"));
        assertEquals(original,disk.raw);
        Store failed=new Store();failed.fail=true;
        LessonBook memory=new LessonBook(failed,()->100);
        assertNull(memory.learn("yo","fixture","x","y"));
        assertEquals(0,memory.size());
        assertNull(failed.raw);
    }

    @Test public void quoteAndQuestionDoNotBecomeCorrectionOrReopenOrder() {
        assertFalse(LessonBook.isCorrection("«no te pedí eso»"));
        assertFalse(LessonBook.isCorrection("¿no te pedí eso?"));
        assertTrue(LessonBook.isCorrection("no te pedí eso"));
        assertNull(MindCommand.reopenId("reabre hipótesis b1?"));
        assertNull(MindCommand.parse("exporta tu mente\t"));
        assertEquals("b1",MindCommand.reopenId("reabre hipótesis b1"));
        assertEquals(MindCommand.Action.WHAT_I_DID,MindCommand.parse("¿qué has hecho hoy?"));
    }

    @Test public void sharedWordsAndDuplicateCitationDoNotProveStatement() {
        String claim="La tienda vende flores azules";
        Episode unrelated=new Episode("recuerdos:1","[declaracion_usuario] Flores azules aparecen en un cartel",1);
        assertEquals(BeliefEvidence.Match.UNCERTAIN,BeliefEvidence.classify(claim,unrelated));
        Episode explicit=new Episode("recuerdos:1","[declaracion_usuario] "+claim,1);
        assertEquals(BeliefEvidence.Match.SUPPORT,BeliefEvidence.classify(claim,explicit));
        assertNull(BeliefEvidence.find("recuerdos:1",Arrays.asList(unrelated,explicit)));
    }

    @Test public void coercedSchemaDoesNotOverwriteDiary() {
        Store disk=new Store();disk.raw="{\"schema\":\"1\",\"version\":\"3\"}";
        String original=disk.raw;
        SelfModelJournal journal=new SelfModelJournal(disk,()->100);
        assertNotNull(journal.loadFailure());
        assertNull(journal.snapshotJson());
        assertFalse(journal.apply(new MindPatch("fixture").belief("mundo","Dato ficticio",.4,Collections.singletonList("recuerdos:1"))).saved);
        assertEquals(original,disk.raw);
    }
    @Test public void failedLessonUpdateAndRenderDoNotLeavePhantomCounts() {
        Store disk=new Store();LessonBook book=new LessonBook(disk,()->100);
        LessonBook.Lesson saved=book.learn("yo","dato ficticio","antes","corrección ficticia");
        assertNotNull(saved);String before=disk.raw;
        disk.fail=true;
        assertNull(book.learn("yo","dato ficticio","otro","corrección ficticia"));
        assertEquals(1,saved.times);
        assertEquals("",book.render("dato ficticio",1));
        assertEquals(0,saved.shown);
        assertEquals(before,disk.raw);
        disk.fail=false;assertFalse(book.render("dato ficticio",1).isEmpty());
        disk.fail=true;
        book.observeOutcome(false);
        assertEquals(0,saved.held);
    }

    @Test public void quotedOrDuplicateOriginalCannotReopenRetiredStatement() {
        Store disk=new Store();long[] now={100};
        SelfModelJournal j=new SelfModelJournal(disk,()->now[0]);
        String claim="El taller ficticio abre los sábados";
        j.apply(new MindPatch("fixture").belief("mundo",claim,.4,Collections.singletonList("recuerdos:1")));
        String id=j.beliefs().get(0).id;
        j.apply(new MindPatch("fixture").contradiction(id,Collections.singletonList("recuerdos:2"),"objeción A"));
        j.apply(new MindPatch("fixture").contradiction(id,Collections.singletonList("recuerdos:3"),"objeción B"));
        assertTrue(j.beliefs().isEmpty());now[0]=200;
        Episode quoted=new Episode("recuerdos:4","[declaracion_usuario] «"+claim+"»",200);
        Episode explicit=new Episode("recuerdos:4","[declaracion_usuario] "+claim,200);
        assertTrue(j.reopen(id,Collections.singletonList(quoted)).contains("Falta"));
        assertTrue(j.reopen(id,Arrays.asList(explicit,quoted)).contains("Falta"));
        assertTrue(j.beliefs().isEmpty());
    }

    @Test public void missingTimestampOrInvisibleCitationCannotProduceDigest() {
        Store disk=new Store();SelfModelJournal j=new SelfModelJournal(disk,()->100);
        j.apply(new MindPatch("fixture").belief("mundo","Dato ficticio",.4,Collections.singletonList("recuerdos:1")));
        String snapshot=j.snapshotJson();
        assertThrows(IllegalArgumentException.class,()->SelfModelJournal.citationDigest(snapshot,
                Collections.singletonList(new Episode("recuerdos:1","dato",0))));
        assertThrows(IllegalArgumentException.class,()->SelfModelJournal.citationDigest(snapshot,
                Collections.singletonList(new Episode("recuerdos:1","\u200b",1))));
    }
}
