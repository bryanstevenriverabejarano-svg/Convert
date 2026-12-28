package salve.core.mind;

import static org.junit.Assert.*;
import static salve.core.identity.SessionIdentity.MemoryAuthor.VERIFIED_OWNER;
import java.util.List;
import org.junit.Test;

/** Synthetic traces only: evaluate credit assignment, not model intelligence. */
public class SkillLabFeedbackAttributionTest {
    private static final class Store implements SelfModelJournal.Store {
        String value;
        public String read() { return value; }
        public void write(String json) { value = json; }
    }

    private static final class Fixture {
        final Store store = new Store();
        final long[] now = {100_000L};
        final SkillLab lab = new SkillLab(store, () -> now[0]);
        void pending(String skill, Boolean evidence, String verifier) {
            lab.await(lab.plan(skill, "synthetic"), evidence, verifier, "independent receipt");
        }
        void both() {
            pending(SkillLab.DIBUJAR, null, "vision");
            pending(SkillLab.RESPONDER, null, "response");
        }
    }

    private static void oneHumanReceipt(Fixture f, String text, String skill, boolean ok) {
        assertTrue(f.lab.hasPendingFeedback(text, VERIFIED_OWNER));
        f.lab.observe(text, VERIFIED_OWNER);
        List<SkillLab.Outcome> h = f.lab.history();
        assertEquals(1, h.size());
        assertEquals(skill, h.get(0).skill);
        assertEquals(ok, h.get(0).ok);
        assertEquals(SkillLab.VERIFIED_OWNER_SESSION, h.get(0).verifier);
        assertFalse("a reaction cannot be replayed", f.lab.hasPendingFeedback(text, VERIFIED_OWNER));
        f.lab.observe(text, VERIFIED_OWNER);
        assertEquals(1, f.lab.history().size());
    }

    @Test public void drawingPraiseDoesNotValidateAnUnverifiedAnswer() {
        Fixture f = new Fixture(); f.both();
        oneHumanReceipt(f, "Me gusta el dibujo", SkillLab.DIBUJAR, true);
    }

    @Test public void responsePraiseDoesNotValidateAnUnverifiedDrawing() {
        Fixture f = new Fixture(); f.both();
        oneHumanReceipt(f, "Me encanta tu respuesta", SkillLab.RESPONDER, true);
    }

    @Test public void explicitDrawingCorrectionDoesNotPunishTheAnswer() {
        Fixture f = new Fixture(); f.both();
        oneHumanReceipt(f, "El dibujo no se parece", SkillLab.DIBUJAR, false);
    }

    @Test public void genericFeedbackCannotCreditTwoUnverifiedResults() {
        for (String phrase : new String[]{"Genial", "No, eso no", "Muy bien, gracias"}) {
            Fixture f = new Fixture(); f.both();
            assertFalse(phrase, f.lab.hasPendingFeedback(phrase, VERIFIED_OWNER));
            f.lab.observe(phrase, VERIFIED_OWNER);
            assertTrue(phrase, f.lab.history().isEmpty());
        }
    }

    @Test public void missingNamedRecipientNeverFallsThroughToAnUnrelatedSingleResult() {
        Fixture f = new Fixture();
        f.pending(SkillLab.RESPONDER, null, "response");
        assertFalse(f.lab.hasPendingFeedback("Me gusta el dibujo", VERIFIED_OWNER));
        f.lab.observe("Me gusta el dibujo", VERIFIED_OWNER);
        assertTrue(f.lab.history().isEmpty());
    }

    @Test public void independentEvidenceKeepsItsOwnVerdictAndProvenance() {
        Fixture f = new Fixture();
        f.pending(SkillLab.DIBUJAR, false, "vision");
        f.pending(SkillLab.RESPONDER, null, "response");
        f.lab.observe("Me encanta tu respuesta", VERIFIED_OWNER);
        assertEquals(2, f.lab.history().size());
        SkillLab.Outcome drawing = f.lab.history().get(0);
        assertEquals(SkillLab.DIBUJAR, drawing.skill);
        assertFalse(drawing.ok);
        assertEquals("vision", drawing.verifier);
        assertEquals("independent receipt", drawing.evidence);
        assertTrue(f.lab.history().get(1).ok);
        // Retention: reload only the synthetic store, never actual device memory.
        SkillLab reloaded = new SkillLab(f.store, () -> f.now[0]);
        assertEquals(2, reloaded.history().size());
        assertEquals("vision", reloaded.history().get(0).verifier);
        assertFalse(reloaded.history().get(0).ok);
    }

    @Test public void scopeTransfersToOtherLabelsAndRegistrationOrder() {
        // The global classifier is also used by LessonBook; its old
        // interpretation of these phrases must not be changed here.
        assertEquals(SkillLab.Feedback.NONE, SkillLab.feedback("Me encanta la referencia"));
        Fixture f = new Fixture();
        f.pending(SkillLab.REFERENCIAS, null, "search");
        f.pending(SkillLab.RESPONDER, null, "response");
        f.pending(SkillLab.DIBUJAR, null, "vision");
        oneHumanReceipt(f, "Me encanta la referencia", SkillLab.REFERENCIAS, true);
        Fixture reversed = new Fixture();
        reversed.pending(SkillLab.RESPONDER, null, "response");
        reversed.pending(SkillLab.DIBUJAR, null, "vision");
        oneHumanReceipt(reversed, "Me gusta esa ilustración", SkillLab.DIBUJAR, true);
        Fixture other = new Fixture(); other.both();
        oneHumanReceipt(other, "Me encanta la explicación", SkillLab.RESPONDER, true);
    }

    @Test public void mixedTargetsAreUnknownNotTwoFailures() {
        Fixture f = new Fixture(); f.both();
        String mixed = "No, te pedí una ilustración, no una respuesta";
        assertFalse(f.lab.hasPendingFeedback(mixed, VERIFIED_OWNER));
        f.lab.observe(mixed, VERIFIED_OWNER);
        assertTrue(f.lab.history().isEmpty());
    }

    @Test public void quotedFictionAndHypothesesAreNotHumanEvaluation() {
        for (String phrase : new String[]{"«Me gusta el dibujo»",
                "En el cuento el dibujo no se parece", "Supongamos que el dibujo no se parece"}) {
            Fixture f = new Fixture();
            f.pending(SkillLab.DIBUJAR, null, "vision");
            assertFalse(phrase, f.lab.hasPendingFeedback(phrase, VERIFIED_OWNER));
            f.lab.observe(phrase, VERIFIED_OWNER);
            assertTrue(phrase, f.lab.history().isEmpty());
        }
    }

    @Test public void singleRecentTargetAndExpiryStillWork() {
        Fixture f = new Fixture();
        f.pending(SkillLab.RESPONDER, null, "response");
        oneHumanReceipt(f, "Genial", SkillLab.RESPONDER, true);
        Fixture expired = new Fixture(); expired.both();
        expired.now[0] += SkillLab.PENDING_MS + 1;
        assertFalse(expired.lab.hasPendingFeedback("Me gusta el dibujo", VERIFIED_OWNER));
        expired.lab.observe("Me gusta el dibujo", VERIFIED_OWNER);
        assertTrue(expired.lab.history().isEmpty());
    }

    @Test public void praiseForDrawingsCannotPromoteAResponseChallenger() {
        Fixture f = new Fixture();
        for (int i = 0; i < 4; i++) {
            f.lab.record(f.lab.plan(SkillLab.RESPONDER, "synthetic"), false,
                    "enfoque", "independent", "incorrect");
        }
        assertEquals(1, f.lab.trials().size());
        for (int i = 0; i < 3; i++) {
            f.both();
            f.lab.observe("Me gusta el dibujo", VERIFIED_OWNER);
        }
        assertEquals(1, f.lab.trials().size());
        assertEquals(0, f.lab.trials().get(0).n);
        assertEquals(0, f.lab.trials().get(0).ok);
    }
}
