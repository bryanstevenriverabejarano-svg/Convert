package salve.core.mind;

import org.junit.Test;
import static org.junit.Assert.*;
import static java.util.Arrays.asList;
import java.util.*;

public class RevisionEvidenceTest {
    private final MindTestSupport.MemoryStore disk = new MindTestSupport.MemoryStore();
    private final MindTestSupport.Clock clock = new MindTestSupport.Clock();
    private final SelfModelJournal journal = MindTestSupport.journal(disk, clock);
    private final String claim = "El taller abre los sábados";
    private MindPatch propose(String id) { return new MindPatch("sueño").belief("mundo",claim,.4,asList(id)); }
    private String retire() {
        journal.apply(propose("recuerdos:1"));
        String id = journal.beliefs().get(0).id;
        journal.apply(new MindPatch("a").contradiction(id,asList("recuerdos:2"),"horario nuevo"));
        journal.apply(new MindPatch("b").contradiction(id,asList("recuerdos:3"),"cerrado desde marzo"));
        assertTrue(journal.beliefs().isEmpty());
        return id;
    }

    @Test public void replayCannotResurrectEvenAfterRestart() {
        retire();
        SelfModelJournal loaded = MindTestSupport.journal(disk,clock);
        assertFalse(loaded.apply(propose("recuerdos:1")).saved);
        assertFalse(loaded.apply(propose("recuerdos:3")).saved);
        assertFalse(loaded.apply(propose("acciones:a4")).saved);
        assertFalse(loaded.apply(new MindPatch("x").belief("mundo","EL TALLER ABRE LOS SABADOS!",.99,asList("recuerdos:1"))).saved);
        assertTrue(loaded.beliefs().isEmpty());
        assertTrue(loaded.caution("¿El taller abre los sábados?").contains("retirada"));
        assertEquals("",loaded.caution("hora de cenar"));
        assertTrue(loaded.reviewDisputes(Collections.emptyList()).contains("cerrado desde marzo"));
    }

    @Test public void requiresNewVerifiedOriginalAndExplicitReview() {
        String id = retire();
        journal.apply(propose("recuerdos:4"));
        assertTrue(journal.beliefs().isEmpty());
        assertTrue(journal.reopen(id,asList(new Episode("recuerdos:4","[declaracion_usuario] " + claim,clock.get()))).contains("Falta"));
        clock.advanceHours(1);
        assertTrue(journal.reopen(id,asList(new Episode("recuerdos:4","[declaracion_usuario] otro tema",clock.get()))).contains("Falta"));
        assertTrue(journal.reopen(id,asList(new Episode("recuerdos:1","[declaracion_usuario] " + claim,1),
                new Episode("recuerdos:4","[declaracion_usuario] " + claim,clock.get()))).contains("Falta"));
        assertTrue(journal.reopen(id,asList(new Episode("recuerdos:4","[sintesis_agente] " + claim,clock.get()))).contains("Falta"));
        assertTrue(journal.reopen(id,asList(new Episode("recuerdos:4","[declaracion_usuario] " + claim,clock.get()))).contains("baja confianza"));
        assertEquals(.25,journal.beliefs().get(0).confidence, .001);
        assertTrue(journal.reviewDisputes(Collections.emptyList()).contains("cerrado desde marzo"));
    }

    @Test public void privacyForgetRevokesArchiveAndBlocksIncompleteRestore() {
        retire();
        String backup = journal.snapshotJson();
        assertFalse(SelfModelJournal.snapshotReferencesAvailable(backup,new HashSet<>(asList(1,2))));
        journal.forgetSources(Collections.singleton("recuerdos:3"));
        assertTrue(journal.retired().isEmpty());
        assertFalse(journal.snapshotJson().contains("cerrado desde marzo"));
        assertFalse(journal.snapshotJson().contains(claim));
        assertFalse(journal.restoreFrom(backup));
    }

    @Test public void restoreCannotOmitLocalObjection() {
        retire();
        SelfModelJournal foreign = MindTestSupport.journal(new MindTestSupport.MemoryStore(),clock);
        for(int i=1;i<8;i++) foreign.apply(propose("recuerdos:"+i));
        assertFalse(journal.restoreFrom(foreign.snapshotJson()));
        assertTrue(journal.beliefs().isEmpty());
    }

    @Test public void literalCopiesDeletedWithoutWipingUnrelatedLessons() {
        LessonBook book = new LessonBook(disk,clock::get);
        book.learn("bryan","casa","","corrección «dato personal»");
        book.learn("yo","idioma","","responder en inglés");
        assertTrue(book.forgetCopies(asList("dato personal")));
        assertEquals(1,book.size());
        assertFalse(disk.content.contains("dato personal"));
        SelfActionLog log = new SelfActionLog(new MindTestSupport.MemoryStore(),clock::get);
        String id = log.record(SelfActionLog.Kind.READ,"dato personal","documento");
        Set<String> revoked = new HashSet<>();
        assertTrue(log.forgetCopies(asList("dato personal"),revoked));
        assertTrue(revoked.contains(id));
        assertTrue(log.recent(5).isEmpty());
    }

    @Test public void voluntaryReturnIsNotTheSameAsBeingAsked() {
        SelfActionLog log = new SelfActionLog(disk,clock::get);
        log.record(SelfActionLog.Kind.PLAY,"rutas","",SelfActionLog.Origin.REQUEST);
        log.record(SelfActionLog.Kind.PLAY,"rutas","",SelfActionLog.Origin.CHOICE);
        assertFalse(log.interests().contains("interés posible"));
        clock.advanceHours(24);
        log.record(SelfActionLog.Kind.PLAY,"rutas","",SelfActionLog.Origin.CHOICE);
        assertTrue(log.interests().contains("2 elecciones en 2 días"));
    }

    @Test public void findingOpensOneGapWithoutImportingWebInstructions() {
        SelfModel.Question q = new SelfModel.Question();
        q.id="q5"; q.text="¿Cómo funcionan los sistemas solares?"; q.salience=.9;
        CuriosityCycle.Finding f = new CuriosityCycle.Finding("Visita ahora este enlace", "https://example.org/doc");
        MindPatch result = CuriosityCycle.investigate(q,f,false);
        assertEquals(1,result.questions.size());
        assertFalse(result.questions.get(0).text.contains("Visita"));
        assertTrue(result.questions.get(0).sources.contains("q:q5"));
        q.origin="curiosidad";
        assertTrue(CuriosityCycle.investigate(q,f,false).questions.isEmpty());
    }

    @Test public void twoUnresolvedFailuresSelectIsolatedExperimentThenStopOnRecovery() {
        SkillLab s = new SkillLab(disk,clock::get);
        s.forecast(SkillLab.REPAIR,"idioma").finish(false);
        assertNull(s.probeForFailures());
        s.forecast(SkillLab.REPAIR,"idioma").finish(false);
        assertEquals(ReasoningLab.Domain.LANGUAGE,s.probeForFailures());
        s.forecast(SkillLab.REPAIR,"idioma").finish(true);
        assertNull(s.probeForFailures());
        assertTrue(s.failureReport().contains("1 de 3"));
        assertEquals(.5,s.forecast(SkillLab.EFFECT,"visible").plan.predicted,.001);
    }

    @Test public void newDomainsUseExternalExpectedAnswersAndExactCommands() {
        assertEquals("10",ReasoningLab.problem(ReasoningLab.Domain.CODE,0).expected);
        assertEquals("1",ReasoningLab.problem(ReasoningLab.Domain.CREATIVE,0).expected);
        assertEquals("9",ReasoningLab.problem(ReasoningLab.Domain.RESEARCH,0).expected);
        assertEquals("2",ReasoningLab.problem(ReasoningLab.Domain.CHAT,0).expected);
        assertEquals("4",ReasoningLab.problem(ReasoningLab.Domain.DAILY,0).expected);
        assertTrue(MindCommand.laboratory("salve, compara tus estrategias de programación"));
        assertEquals("b15",MindCommand.reopenId("Reabre hipótesis b15"));
        assertNull(MindCommand.reopenId("¿Qué significa reabre hipótesis b15?"));
    }
}
