package salve.core.mind;

import org.junit.Test;
import static org.junit.Assert.*;
import static java.util.Arrays.asList;
import static salve.core.mind.SelfActionLog.Origin.*;

public class ExperienceEvidenceTest {
    static final class Store implements SelfModelJournal.Store {
        String value;
        public String read() { return value; }
        public void write(String json) { value = json; }
    }
    final Store disk = new Store();
    long now = 100;
    final SelfModelJournal journal = new SelfModelJournal(disk, () -> now);

    @Test public void preferenceOrPoliteRefusalDoesNotGradeAPreviousReply() {
        for (String phrase : asList("Me gusta la música", "Me encanta cocinar", "¿Está bien?",
                "No, gracias", "No hace falta", "¿Cómo se dice gracias en inglés?", "Me gusta, pero está mal"))
            assertEquals(phrase, SkillLab.Feedback.NONE, SkillLab.feedback(phrase));
        assertEquals(SkillLab.Feedback.PRAISE, SkillLab.feedback("Perfecto, gracias"));
        assertEquals(SkillLab.Feedback.CORRECTION, SkillLab.feedback("No te pedí eso"));
    }

    @Test public void feedbackNeedsDeliveryExplicitEvidenceAndFreshness() {
        LessonBook b = new LessonBook(disk, () -> now);
        LessonBook.Lesson l = b.learn("yo", "música", "", "revisar canción");
        b.render("música", 1);
        b.observeFeedback(SkillLab.Feedback.PRAISE);
        b.render("música", 1);
        b.delivered(true);
        b.observeFeedback(SkillLab.feedback("Ahora dime la hora"));
        b.render("música", 1);
        b.delivered(true);
        now += SkillLab.PENDING_MS + 1;
        b.observeFeedback(SkillLab.Feedback.PRAISE);
        assertEquals(0, l.held);
        assertEquals(0, l.failedAfter);
        b.render("música", 1);
        b.delivered(true);
        b.observeFeedback(SkillLab.Feedback.PRAISE);
        b.observeFeedback(SkillLab.Feedback.CORRECTION);
        assertEquals(1, l.held);
        assertEquals(0, l.failedAfter);
    }

    @Test public void independentChoicesHaveToMatchAndSurviveRestart() {
        Store actions = new Store();
        SelfActionLog log = new SelfActionLog(actions, () -> ++now);
        for (SelfActionLog.Origin o : asList(REQUEST, UNKNOWN, DISCOVERY, ABANDONED, CHOICE, INDEPENDENT))
            log.record(SelfActionLog.Kind.DRAW, "dibujar", "ejemplo", o);
        String statement = "Me gusta dibujar";
        assertFalse(log.supported(statement, asList("acciones:a1","acciones:a2","acciones:a3","acciones:a4","acciones:a5")));
        assertFalse(log.supported(statement, asList("acciones:a5","acciones:a5")));
        assertFalse(log.supported("Me gusta cocinar", asList("acciones:a5","acciones:a6")));
        assertTrue(new SelfActionLog(actions, () -> now).supported(statement, asList("acciones:a5","acciones:a6")));
        String reply = "{\"beliefs\":[{\"statement\":\"Me gusta dibujar\",\"sources\":[\"acciones:a1\",\"acciones:a2\"]}]}";
        new SelfDiscoveryCycle(journal, log, p -> reply, true).run(null, () -> false);
        assertTrue(journal.beliefs().isEmpty());
    }

    @Test public void legacyActionsStayUnattributedAndUnstoredEventsAreNotEvidence() {
        disk.value = "{\"schema\":1,\"actions\":[{\"kind\":\"DRAW\",\"id\":\"a1\",\"at\":5}]}";
        assertEquals(UNKNOWN, new SelfActionLog(disk, () -> now).recent(1).get(0).origin);
        disk.value = "damaged";
        SelfActionLog broken = new SelfActionLog(disk, () -> now);
        assertNull(broken.record(SelfActionLog.Kind.DRAW, "x", "y"));
        assertTrue(broken.episodes(0, 5).isEmpty());
        assertEquals("damaged", disk.value);
    }

    @Test public void sameStatementDifferentPersonAndNoDoubleCountingEitherWay() {
        String text = "Aprendo música";
        journal.apply(new MindPatch("a").belief("salve", text, 0.6, asList("recuerdos:1"))
                .belief("bryan", text, 0.5, asList("recuerdos:2")));
        assertEquals(2, journal.beliefs().size());
        String id = journal.beliefs().get(0).id;
        journal.apply(new MindPatch("b").contradiction(id, asList("recuerdos:1",id), ""));
        assertEquals(0, journal.metrics().contradictionsFound);
        for (int i = 0; i < 4; i++)
            journal.apply(new MindPatch("b").contradiction(id, asList("recuerdos:3"), ""));
        journal.apply(new MindPatch("c").belief("salve", text, .95, asList("recuerdos:3")));
        assertEquals(1, journal.metrics().contradictionsFound);
        assertEquals(.35, journal.beliefs().get(0).confidence, .001);
        assertFalse(journal.forConversation(900, null).contains(text));
        String review = journal.reviewDisputes(asList(new Episode("recuerdos:1", "declaración", 15)));
        assertTrue(review.contains("declaración"));
        assertTrue(review.contains("recuerdos:3] fuente no disponible"));
        assertFalse(disk.value.contains("declaración"));
    }

    @Test public void predictionIsMadeBeforeObservationAndUnknownIsNotRewarded() {
        SkillLab lab = new SkillLab(disk, () -> now);
        SkillLab.Forecast pending = lab.forecast(SkillLab.RECEIPT, "music.play");
        pending.finish(null);
        pending.finish(true);
        assertTrue(lab.history().isEmpty());
        SkillLab.Forecast f = lab.forecast(SkillLab.FINDING, "consulta");
        assertEquals(.5, f.plan.predicted, .001);
        f.finish(false);
        f.finish(true);
        assertEquals(1, lab.history().size());
        assertFalse(lab.history().get(0).ok);
        assertEquals(.5, lab.history().get(0).predicted, .001);
        assertEquals(1.0/3, new SkillLab(disk, () -> now).forecast(SkillLab.FINDING, "consulta").plan.predicted, .001);
        assertEquals(.5, lab.forecast(SkillLab.FINDING, "enlace").plan.predicted, .001);
        assertTrue(lab.forecasts().contains("33%"));
    }

    @Test public void technicalProviderCannotOverwriteIdentity() {
        journal.apply(new MindPatch("a").belief("salve", "Soy Gemma 4", .9, asList("acciones:a1"))
                .narrative("Me llamo Dolphin", "", asList("recuerdos:1")));
        assertTrue(journal.beliefs().isEmpty());
        assertNull(journal.pendingNarrative());
        journal.apply(new MindPatch("a").belief("salve", "Uso Gemma como motor.", .6, asList("acciones:a2")));
        assertEquals(1, journal.beliefs().size());
    }
}
