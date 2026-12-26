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
    @Test public void selfContainedFictionUsesCurrentFactsNotOldReply() {
        String previous="Luna es un personaje ficticio mientras tú, Salve, eres la entidad que responde.";
        List<ChatMessage> h=Arrays.asList(new ChatMessage(ChatMessage.Role.USER,"Imagina una historia de Luna",1),
                new ChatMessage(ChatMessage.Role.ASSISTANT,previous,2));
        String next="En un cuento ficticio un personaje vive en Ciudad Marfil. Ese dato pertenece solo al cuento y no a la persona real que te habla. Como distinguimos estos dos datos?";
        assertTrue(TurnFocus.freshScenario(next));
        assertTrue(TurnFocus.independent(next));
        assertTrue(TurnFocus.historyForPrompt(next,h).isEmpty());
        assertEquals(previous,h.get(1).getContent());
        assertTrue(TurnFocus.guide(next,h).contains("Caso nuevo"));
        assertTrue(TurnFocus.guide(next,h).contains("primera persona"));
        assertNotNull(TurnFocus.problem(next,"Luna es ficticia mientras tú, Salve, eres la entidad que responde."));
        assertNull(TurnFocus.problem(next,"Ciudad Marfil pertenece al cuento. Yo soy quien responde; el interlocutor es quien me escribe."));
        assertFalse(TurnFocus.freshScenario("En un cuento ficticio como el anterior, ¿cómo continúa la historia?"));
        assertSame(h,TurnFocus.historyForPrompt("¿Recuerdas el personaje de antes?",h));
        assertFalse(TurnFocus.freshScenario("En una historia ficticia vive Ada. Continúa la historia."));
        assertTrue(TurnFocus.freshScenario("En un ejemplo hipotético una ciudad cambia de nombre, ¿cómo distinguimos dato real y suposición?"));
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
