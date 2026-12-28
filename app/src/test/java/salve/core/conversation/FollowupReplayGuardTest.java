package salve.core.conversation;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static org.junit.Assert.*;

public class FollowupReplayGuardTest {
    private static final String PREVIOUS = "Las dos cajas tienen el mismo peso. No podemos saber qué contienen solamente con ese dato.";
    private static final String OLD = "Tenemos dos cajas cerradas que pesan lo mismo. ¿Contienen necesariamente lo mismo?";
    private static final String NEW = "Gracias, Salve. Siguiendo con esas cajas ficticias, propongamos un experimento no destructivo sin abrirlas. ¿Qué medirías, qué resultado obtendrías y qué no podrías concluir?";

    private List<ChatMessage> history(String previous, String current) {
        return Arrays.asList(new ChatMessage(ChatMessage.Role.USER, previous, 1),
                new ChatMessage(ChatMessage.Role.ASSISTANT, PREVIOUS, 2),
                new ChatMessage(ChatMessage.Role.USER, current, 3));
    }

    @Test public void actualFilterCanReturnTheOldAnswerAfterAnUnsuccessfulReview() {
        // The cleaner deliberately preserves a complete replay rather than
        // producing an empty answer. Reproduces old finalization behavior.
        List<String> recent = Collections.singletonList(PREVIOUS);
        assertTrue(ReplyStyle.repeats(PREVIOUS, recent));
        assertEquals(PREVIOUS, ReplyStyle.dropEchoes(ReplyStyle.clean(PREVIOUS, recent), recent));
        ReplyReviewer.Review old = ReplyReviewer.review(PREVIOUS, NEW, recent, null, false);
        assertTrue(old.needsRewrite());
        assertFalse(ReplyReviewer.better(ReplyReviewer.review(PREVIOUS, NEW, recent, null, false), old));
        assertTrue(FollowupReplayGuard.replayed(NEW, PREVIOUS, history(OLD, NEW)));
        assertNotEquals(PREVIOUS, FollowupReplayGuard.failureMessage());
        assertTrue(FollowupReplayGuard.failureMessage().contains("no he logrado"));
        // Successful backend and TTS do not prove the user got what they asked.
        assertTrue(salve.core.evaluation.ConversationQualityEvaluator.evaluate(
                PREVIOUS, false, false, false, false, 13200).passed());
        assertFalse(salve.core.evaluation.ConversationQualityEvaluator.evaluate(
                FollowupReplayGuard.failureMessage(), true, false, false, true, 13200).passed());
        ConversationOutcomeAudit audit = ConversationOutcomeAudit.evaluate(
                NEW, FollowupReplayGuard.failureMessage(), new com.google.gson.JsonArray(), false, "cognitive");
        assertEquals(ConversationOutcomeAudit.Status.FAILED, audit.status);
        assertFalse(audit.receipt().get("answer_factually_verified").getAsBoolean());
    }

    @Test public void distinguishesNewResultFromPriorAnswer() {
        String draft = "Las dos cajas tienen el mismo peso. Mediría el tiempo de respuesta a una vibración leve, sin abrirlas. Eso no identifica el material.";
        assertFalse(FollowupReplayGuard.replayed(NEW,
                ReplyStyle.dropEchoes(ReplyStyle.clean(draft, Collections.singletonList(PREVIOUS)),
                        Collections.singletonList(PREVIOUS)), history(OLD, NEW)));
    }

    @Test public void transfersToOtherForwardStepsWithoutSameQuestionOrExplicitReplay() {
        String next = "Siguiendo con el jardín, evalúa qué medición podríamos hacer ahora con el sensor.";
        assertTrue(FollowupReplayGuard.replayed(next, PREVIOUS, history("¿Qué observaste?", next)));
        for (String request : new String[]{
                "Ahora repite exactamente lo mismo para comprobar la transcripción.",
                "Ahora vuelve a decir el plan tal cual.",
                "¿Las cajas tienen el mismo peso?", "Gracias.",
                NEW
        }) assertFalse(request, FollowupReplayGuard.replayed(request, PREVIOUS,
                history(request.equals(NEW) ? NEW : OLD, request)));
        assertFalse(FollowupReplayGuard.replayed(NEW, "Sí.", history(OLD, NEW)));
    }

    @Test public void doesNotInferReplayWhenHistoryIsMissingOrOutOfOrder() {
        assertFalse(FollowupReplayGuard.replayed(NEW, PREVIOUS, Collections.emptyList()));
        assertFalse(FollowupReplayGuard.replayed(NEW, PREVIOUS, history(OLD, "Otra pregunta")));
        assertFalse(FollowupReplayGuard.replayed(NEW, PREVIOUS, Arrays.asList(
                new ChatMessage(ChatMessage.Role.USER, OLD, 1),
                new ChatMessage(ChatMessage.Role.USER, "Algo intermedio", 2),
                new ChatMessage(ChatMessage.Role.USER, NEW, 3))));
    }
}
