package salve.core.conversation;
import static org.junit.Assert.*;
import java.util.*;
import org.junit.Test;

public class TurnFocusTest {
    @Test public void checksRequirements() {
        assertTrue(TurnFocus.independent("Tengo dos monedas que suman 80 céntimos. ¿Cuáles son?"));
        assertFalse(TurnFocus.independent("¿Recuerdas cuántas monedas tengo?"));
        assertNotNull(TurnFocus.problem("Dame tres ejemplos", "1. Uno 2. Dos"));
        assertNull(TurnFocus.problem("Dame tres ejemplos", "1. Uno 2. Dos 3. Tres."));
        assertNotNull(TurnFocus.problem("Diseña un experimento", "Mi nombre es Salve."));
        assertNotNull(TurnFocus.problem("Mejora tu funcionamiento", "Para mejorar tu funcionamiento..."));
    }
    @Test public void continuedListOnlyWhenActuallyPending() {
        List<ChatMessage> h = Arrays.asList(new ChatMessage(ChatMessage.Role.ASSISTANT,"1. Un dato. 2....",1),
            new ChatMessage(ChatMessage.Role.USER,"2?",2));
        assertTrue(TurnFocus.guide("2?",h).contains("punto 2"));
        assertFalse(TurnFocus.guide("3?",h).contains("punto 3"));
        assertFalse(TurnFocus.unfinished("El resultado es 42."));
        assertTrue(ResponseLimiter.limit("12345. Otra frase",6).length()<=6);
    }
    @Test public void doesNotFlagNumbersOrReuseAnOldTopic() {
        assertFalse(TurnFocus.unfinished("El resultado es 5."));
        assertFalse(TurnFocus.independent("Tengo las mismas monedas de antes. ¿Cuánto suman?"));
        assertTrue(TurnFocus.guide("Dame tres ejemplos", Collections.emptyList()).contains("3 apartados"));
        assertTrue(TurnFocus.guide("Diseña un experimento", Collections.emptyList()).contains("métrica"));
        assertTrue(TurnFocus.guide("¿Cómo aprenderías sin internet?", Collections.emptyList()).contains("local"));
        assertNotNull(TurnChecks.problem("Utiliza ejemplos de esta conversación", "La memoria es el cimiento.", true));
    }
    @Test public void keepQuestionAndUnfinishedTailWithoutEditingSession() {
        String longAnswer = "1. " + String.join("",Collections.nCopies(250,"texto ")) + "2....";
        List<ChatMessage> history = Arrays.asList(new ChatMessage(ChatMessage.Role.USER,"Dame tres ejemplos",1),
                new ChatMessage(ChatMessage.Role.ASSISTANT,longAnswer,2),
                new ChatMessage(ChatMessage.Role.USER,"2?",3));
        List<ChatMessage> copy = TurnFocus.historyForPrompt("2?",history);
        assertEquals("Dame tres ejemplos",copy.get(0).getContent());
        assertTrue(copy.get(1).getContent().length() < 360);
        assertTrue(copy.get(1).getContent().endsWith("2...."));
        assertEquals(longAnswer,history.get(1).getContent());
        assertTrue(history == TurnFocus.historyForPrompt("3?",history));
    }
}
