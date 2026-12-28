package salve.core.conversation;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static org.junit.Assert.*;

public class StaleReplyGuardTest {
    private static final String OLD_QUESTION = "Si hace una semana pensabas que una puerta era azul y hoy ves que es verde, como conservarias las dos observaciones sin confundirlas? Una frase.";
    private static final String OLD_ANSWER = "La clave es distinguir entre la *expectativa* y la *realidad*. Recordar es la expectativa pasada, la etiqueta mental que tenías sobre la puerta como azul. Comprobar es la acción de validar el presente, que es verde. Así, conservas ambas observaciones: la memoria del azul y la verificación del verde.";
    private static final String NEW_QUESTION = "Y cuando recuerdas una conversacion pero no su fecha exacta, como podrias contarme lo que recuerdas sin inventarte detalles? Una frase.";

    private static List<ChatMessage> exchange(String oldQuestion, String oldAnswer, String current) {
        return Arrays.asList(new ChatMessage(ChatMessage.Role.USER, oldQuestion, 1),
                new ChatMessage(ChatMessage.Role.ASSISTANT, oldAnswer, 2),
                new ChatMessage(ChatMessage.Role.USER, current, 3));
    }

    @Test public void actualWholeReplyEscapesExistingDropEchoesButFinalGuardIdentifiesOldTopic() {
        List<String> recent = Collections.singletonList(OLD_ANSWER);
        assertTrue(ReplyStyle.repeats(OLD_ANSWER, recent));
        assertEquals(OLD_ANSWER, ReplyStyle.dropEchoes(OLD_ANSWER, recent));
        assertFalse(TurnThought.filterWouldMutilate(OLD_ANSWER, ReplyStyle.dropEchoes(OLD_ANSWER, recent)));
        assertTrue(StaleReplyGuard.exactUnrelatedEcho(NEW_QUESTION, OLD_ANSWER,
                exchange(OLD_QUESTION, OLD_ANSWER, NEW_QUESTION)));
    }

    @Test public void clarificationConfirmationAndSameTopicKeepUsefulRepeatedAnswers() {
        for (String request : new String[]{OLD_QUESTION,
                "¿Y cómo conservarías esas observaciones?",
                "¿Qué diferencia hay entre expectativa y verificación?",
                "¿Puedes repetirlo otra vez?",
                "¿Lo confirmas?",
                "¿Qué quisiste decir con eso?"}) {
            assertFalse(request, StaleReplyGuard.exactUnrelatedEcho(request, OLD_ANSWER,
                    exchange(OLD_QUESTION, OLD_ANSWER, request)));
        }
        assertFalse(StaleReplyGuard.exactUnrelatedEcho(NEW_QUESTION,
                "Podría contar el contenido que recuerdo y aclarar que la fecha es incierta.",
                exchange(OLD_QUESTION, OLD_ANSWER, NEW_QUESTION)));
    }

    @Test public void unrelatedButGenericRepeatedPrincipleAndShortFactsAreNotSuppressed() {
        String shortAnswer = "No lo sé.";
        assertFalse(StaleReplyGuard.exactUnrelatedEcho(NEW_QUESTION, shortAnswer,
                exchange(OLD_QUESTION, shortAnswer, NEW_QUESTION)));
        String generic = "Conviene distinguir lo observado y lo supuesto. Se puede considerar una alternativa sin tratarla como hecho demostrado.";
        assertFalse(StaleReplyGuard.exactUnrelatedEcho(NEW_QUESTION, generic,
                exchange(OLD_QUESTION, generic, NEW_QUESTION)));
        String open = "Hablemos un rato de cualquier cosa";
        assertFalse(StaleReplyGuard.exactUnrelatedEcho(open, OLD_ANSWER, exchange(OLD_QUESTION, OLD_ANSWER, open)));
    }

    @Test public void onlyImmediatelyPrecedingCompletePairAndExactReplyQualify() {
        assertFalse(StaleReplyGuard.exactUnrelatedEcho(NEW_QUESTION, OLD_ANSWER,
                exchange(OLD_QUESTION, OLD_ANSWER, "Un mensaje diferente.")));
        assertFalse(StaleReplyGuard.exactUnrelatedEcho(NEW_QUESTION, OLD_ANSWER, Collections.emptyList()));
        assertFalse(StaleReplyGuard.exactUnrelatedEcho(NEW_QUESTION,
                OLD_ANSWER + " Sobre la fecha: no debo inventar una.", exchange(OLD_QUESTION, OLD_ANSWER, NEW_QUESTION)));
        List<ChatMessage> intervening = Arrays.asList(new ChatMessage(ChatMessage.Role.USER, OLD_QUESTION, 1),
                new ChatMessage(ChatMessage.Role.ASSISTANT, OLD_ANSWER, 2),
                new ChatMessage(ChatMessage.Role.USER, "¿Qué opinas?", 3),
                new ChatMessage(ChatMessage.Role.ASSISTANT, "Interesante.", 4),
                new ChatMessage(ChatMessage.Role.USER, NEW_QUESTION, 5));
        assertFalse(StaleReplyGuard.exactUnrelatedEcho(NEW_QUESTION, OLD_ANSWER, intervening));
    }

    @Test public void unseenExplicitTopicChangeWithOldAnchorsIsAlsoDetected() {
        String first = "¿Cómo compruebas si la bicicleta tiene el neumático pinchado?";
        String answer = "Reviso el neumático de la bicicleta para buscar daños. También observo si pierde presión después de inflarlo.";
        String next = "¿Qué pasos seguirías para preparar una ensalada de frutas?";
        assertTrue(StaleReplyGuard.exactUnrelatedEcho(next, answer, exchange(first, answer, next)));
        String related = "¿Y cómo comprobarías la presión del neumático?";
        assertFalse(StaleReplyGuard.exactUnrelatedEcho(related, answer, exchange(first, answer, related)));
    }
}
