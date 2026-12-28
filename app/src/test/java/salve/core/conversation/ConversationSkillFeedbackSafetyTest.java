package salve.core.conversation;

import java.util.ArrayList;
import org.junit.Test;
import static org.junit.Assert.*;
import static salve.core.identity.SessionIdentity.MemoryAuthor.VERIFIED_OWNER;
import salve.core.mind.SkillLab;
import salve.core.mind.SelfModelJournal;
import salve.core.identity.SessionIdentity;

/** Being quiet, closing the chat or changing topics is not human validation. */
public class ConversationSkillFeedbackSafetyTest {
    private static final class Memory implements SelfModelJournal.Store {
        String value;
        @Override public String read() { return value; }
        @Override public void write(String s) { value = s; }
    }

    @Test public void presumedCreatorIsNotVerifiedAndDoesNotProduceOwnerCredit() {
        long[] now = {1_000_000L};
        SessionIdentity identity = new SessionIdentity();
        assertTrue("This was enough for the old creatorSide gate", identity.isCreatorSide());
        long dispatch = identity.memoryVerificationStamp(now[0]);
        assertEquals(0L, dispatch);
        SkillLab lab = new SkillLab(new Memory(), () -> now[0]);
        ConversationSkillCoordinator c = new ConversationSkillCoordinator(() -> lab, ignored -> {});
        c.awaitDrawing(lab.plan(SkillLab.DIBUJAR, "synthetic"), null, "");
        assertEquals(SkillLab.Feedback.NONE, c.beginTurn("Me gusta el dibujo",
                identity.memoryAuthor(dispatch, false, now[0])));
        assertTrue(lab.history().isEmpty());
    }

    @Test public void onlySameVerifiedDispatchCanCreditTheAuthenticatedSession() {
        long[] now = {1_000_000L};
        SessionIdentity identity = new SessionIdentity();
        long earlierDispatch = identity.memoryVerificationStamp(now[0]);
        identity.onBiometricSuccess(now[0]);
        SkillLab lab = new SkillLab(new Memory(), () -> now[0]);
        ConversationSkillCoordinator c = new ConversationSkillCoordinator(() -> lab, ignored -> {});
        c.awaitDrawing(lab.plan(SkillLab.DIBUJAR, "synthetic"), null, "");
        assertEquals(SkillLab.Feedback.NONE, c.beginTurn("Me gusta el dibujo",
                identity.memoryAuthor(earlierDispatch, false, now[0])));
        assertTrue(lab.history().isEmpty());
        long dispatch = identity.memoryVerificationStamp(now[0]);
        assertTrue(dispatch > 0);
        c.awaitDrawing(lab.plan(SkillLab.DIBUJAR, "synthetic"), null, "");
        assertEquals(SkillLab.Feedback.PRAISE, c.beginTurn("Me gusta el dibujo",
                identity.memoryAuthor(dispatch, false, now[0])));
        assertEquals(1, lab.history().size());
        assertEquals(SkillLab.VERIFIED_OWNER_SESSION, lab.history().get(0).verifier);
    }

    @Test public void guestFictionAndExpiredProofCannotOverrideObjectiveReceipts() {
        long[] now = {1_000_000L};
        SessionIdentity identity = new SessionIdentity();
        identity.onBiometricSuccess(now[0]);
        long dispatch = identity.memoryVerificationStamp(now[0]);
        SkillLab lab = new SkillLab(new Memory(), () -> now[0]);
        ConversationSkillCoordinator c = new ConversationSkillCoordinator(() -> lab, ignored -> {});
        c.awaitDrawing(lab.plan(SkillLab.DIBUJAR, "synthetic"), false, "vision fail");
        assertEquals(SkillLab.Feedback.NONE, c.beginTurn("Me gusta el dibujo",
                identity.memoryAuthor(dispatch, true, now[0])));
        identity.onNotCreator();
        c.awaitDrawing(lab.plan(SkillLab.DIBUJAR, "synthetic"), true, "vision success");
        assertEquals(SkillLab.Feedback.NONE, c.beginTurn("El dibujo no se parece",
                identity.memoryAuthor(dispatch, false, now[0])));
        identity.onBiometricSuccess(now[0]);
        long newDispatch = identity.memoryVerificationStamp(now[0]);
        now[0] += SessionIdentity.VERIFICATION_TTL;
        c.awaitDrawing(lab.plan(SkillLab.DIBUJAR, "synthetic"), false, "vision fail after expiry");
        assertEquals(SkillLab.Feedback.NONE, c.beginTurn("Me gusta el dibujo",
                identity.memoryAuthor(newDispatch, false, now[0])));
        assertEquals(3, lab.history().size());
        assertFalse(lab.history().get(0).ok);
        assertTrue(lab.history().get(1).ok);
        assertFalse(lab.history().get(2).ok);
        for (SkillLab.Outcome outcome : lab.history()) assertEquals("vision", outcome.verifier);
    }

    @Test public void actualTurnConfirmsOnlyTheScopedFeedback() {
        long[] now = {1_000_000L};
        SkillLab lab = new SkillLab(new Memory(), () -> now[0]);
        ConversationSkillCoordinator c = new ConversationSkillCoordinator(() -> lab, ignored -> {});
        DialogueFocus.State focus = new DialogueFocus.State();
        DialogueFocus.observeUser(focus, "Dibuja un molino y explica su funcionamiento", now[0]);
        DialogueFocus.Reading reading = DialogueFocus.read(focus, "sí", "¿Continúo?", now[0]);
        c.responseStrategy(reading);
        c.responseFinished(true, "molino");
        c.awaitDrawing(lab.plan(SkillLab.DIBUJAR, "molino"), null, "");
        assertEquals(SkillLab.Feedback.NONE, c.beginTurn("Genial", VERIFIED_OWNER));
        assertTrue(lab.history().isEmpty());

        c.responseStrategy(reading);
        c.responseFinished(true, "molino");
        c.awaitDrawing(lab.plan(SkillLab.DIBUJAR, "molino"), null, "");
        assertEquals(SkillLab.Feedback.PRAISE, c.beginTurn("Me gusta el dibujo", VERIFIED_OWNER));
        assertEquals(1, lab.history().size());
        assertEquals(SkillLab.DIBUJAR, lab.history().get(0).skill);
    }
    @Test public void silenceAndNextTopicNeverBecomeVerifiedSuccess() {
        long[] now = {1_000_000L};
        SkillLab lab = new SkillLab(new Memory(), () -> now[0]);
        ConversationSkillCoordinator c = new ConversationSkillCoordinator(() -> lab,
                ignored -> { });
        DialogueFocus.State focus = new DialogueFocus.State();
        DialogueFocus.observeUser(focus, "Enséñame inglés", now[0]);
        DialogueFocus.Reading reading = DialogueFocus.read(focus, "sí", "¿Gramática o vocabulario?", now[0]);
        c.responseStrategy(reading);
        c.responseFinished(true, "inglés");
        now[0] += 1000;
        c.beginTurn("Ahora quiero hablar de otra cosa", VERIFIED_OWNER);
        assertTrue("No afirmes éxito porque no hubo corrección", lab.history().isEmpty());
        c.responseStrategy(reading);
        c.responseFinished(true, "inglés");
        now[0] += 1000;
        c.beginTurn("No, te pedí gramática", VERIFIED_OWNER);
        assertEquals(1, lab.history().size());
        assertFalse(lab.history().get(0).ok);
        assertEquals(SkillLab.VERIFIED_OWNER_SESSION, lab.history().get(0).verifier);
    }
    @Test public void explicitPraiseCanCreditAndMissingGenerationCannot() {
        long[] now = {1_000_000L};
        SkillLab lab = new SkillLab(new Memory(), () -> now[0]);
        ConversationSkillCoordinator c = new ConversationSkillCoordinator(() -> lab, ignored -> {});
        DialogueFocus.State focus = new DialogueFocus.State();
        DialogueFocus.observeUser(focus, "Enséñame inglés", now[0]);
        DialogueFocus.Reading reading = DialogueFocus.read(focus, "sí", "¿Gramática o vocabulario?", now[0]);
        c.responseStrategy(reading);
        c.responseFinished(false, "inglés");
        c.beginTurn("Excelente, me sirvió", VERIFIED_OWNER);
        assertEquals(0, lab.history().size());
        c.responseStrategy(reading);
        c.responseFinished(true, "inglés");
        c.beginTurn("Me sirvió, muy bien", VERIFIED_OWNER);
        assertEquals(1, lab.history().size());
        assertTrue(lab.history().get(0).ok);
        assertEquals(SkillLab.VERIFIED_OWNER_SESSION, lab.history().get(0).verifier);
    }
}
