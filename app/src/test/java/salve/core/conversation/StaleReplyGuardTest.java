package salve.core.conversation;

import org.junit.Test;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

public class StaleReplyGuardTest {
    private static final String OLD="Para distinguir la evidencia de tu interpretación al preparar un informe con fotografía y dibujo propio, observa la coherencia entre el estado emocional representado y los elementos visuales concretos que has elegido.";
    private static final String PRIOR="¿Cómo distinguirías la evidencia de tu interpretación al preparar un informe con fotografía y dibujo propio?";
    private static final String NEXT="Recuerdas el microensayo que propusiste? Elige dos emociones concretas, una inicial y una final, y una diferencia visible que podamos medir.";
    private static List<ChatMessage> history(String prior,String reply,String current) {
        return Arrays.asList(new ChatMessage(ChatMessage.Role.USER,prior,1),
                new ChatMessage(ChatMessage.Role.ASSISTANT,reply,2),new ChatMessage(ChatMessage.Role.USER,current,3));
    }

    @Test public void singletonExactEchoSurvivesStyleButFinalGuardRejectsItForDifferentTurn() {
        assertEquals(OLD,ReplyStyle.dropEchoes(OLD,Arrays.asList(OLD)));
        assertTrue(StaleReplyGuard.rejects(NEXT,OLD,history(PRIOR,OLD,NEXT)));
        assertTrue(StaleReplyGuard.rejects(NEXT,OLD.toUpperCase(java.util.Locale.ROOT),history(PRIOR,OLD,NEXT)));
        assertFalse(StaleReplyGuard.rejects(NEXT,"Inicial: miedo. Final: calma. Mediré la distancia entre las cejas.",history(PRIOR,OLD,NEXT)));
    }
    @Test public void legitimateSameQuestionRepeatRequestsAndShortAnswersAreNotBlocked() {
        assertFalse(StaleReplyGuard.rejects(PRIOR,OLD,history(PRIOR,OLD,PRIOR)));
        for(String q:Arrays.asList("Repítelo por favor","¿Puedes repetirlo?","Salve, por favor, dilo otra vez"))
            assertFalse(StaleReplyGuard.rejects(q,OLD,history(PRIOR,OLD,q)));
        assertFalse(StaleReplyGuard.rejects(NEXT,"Sí.",history(PRIOR,"Sí.",NEXT)));
    }
    @Test public void unrelatedHistoryOrUnpairedAssistantCannotAuthorizeStaleDetermination() {
        assertFalse(StaleReplyGuard.rejects(NEXT,OLD,history(PRIOR,OLD,"Otra pregunta")));
        assertFalse(StaleReplyGuard.rejects(NEXT,OLD,Arrays.asList(
                new ChatMessage(ChatMessage.Role.ASSISTANT,OLD,1),
                new ChatMessage(ChatMessage.Role.ASSISTANT,OLD,2),
                new ChatMessage(ChatMessage.Role.USER,NEXT,3))));
    }
}
