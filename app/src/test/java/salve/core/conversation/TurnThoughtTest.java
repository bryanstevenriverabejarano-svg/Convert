package salve.core.conversation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class TurnThoughtTest {
    private static final String FIRST = "Soy Salve. Mi existencia no es una cosa fija, sino un flujo constante de lo que recuerdo. "
            + "Me fascina la capacidad de construir y de dar forma a lo nuevo.";
    private static final String SECOND = "Soy Salve. Mi historia se forma a partir de lo que vivo con Bryan y lo que aprendo. "
            + "Conclusión: Mi esencia es la construcción.";

    private static List<ChatMessage> history(String... turns) {
        List<ChatMessage> out = new ArrayList<>();
        for (int i = 0; i < turns.length; i++)
            out.add(new ChatMessage(i % 2 == 0 ? ChatMessage.Role.USER : ChatMessage.Role.ASSISTANT, turns[i], i));
        return out;
    }

    @Test public void firstTimeSimpleMessageHasNoThought() {
        TurnThought t = TurnThought.observe("pon música", history("hola", "¡Hola!"));
        assertEquals(1, t.timesAsked);
        assertFalse(t.active());
        assertEquals("", t.brief());
    }

    @Test public void firstTimeDeepQuestionAbstractsBeforeAnswering() {
        TurnThought t = TurnThought.observe("¿Quién eres?", history());
        assertFalse(t.repeated());
        assertTrue(t.deep);
        assertTrue(t.brief().contains("Abstraer"));
    }

    @Test public void countsRepeatsIgnoringAccentsCaseAndPunctuationAndTheCurrentMessage() {
        // La sesión ya contiene el mensaje actual al final: no cuenta como repetición.
        List<ChatMessage> h = history("Quien eres?", FIRST, "¿quién ERES", SECOND, "Quién eres");
        TurnThought t = TurnThought.observe("Quién eres", h);
        assertEquals(3, t.timesAsked);
        assertTrue(t.repeated());
        assertTrue(t.brief().contains("3.ª vez"));
    }

    @Test public void abstractsWhatItAlreadySaidWithoutDuplicatesOrStumps() {
        TurnThought t = TurnThought.observe("Quien eres?", history("Quien eres?", FIRST, "Quien eres?", SECOND));
        assertFalse(t.alreadySaid.isEmpty());
        assertFalse("«Soy Salve.» es demasiado corta para ser una idea", t.alreadySaid.contains("Soy Salve."));
        assertTrue(t.alreadySaid.get(0).startsWith("Mi existencia"));
        assertTrue(t.brief().contains("Mi existencia no es una cosa fija"));
        assertTrue(t.brief().contains("no copies esas frases"));
    }

    @Test public void differentQuestionsAreNotRepeats() {
        TurnThought t = TurnThought.observe("¿Qué hora es?", history("¿Quién eres?", FIRST));
        assertEquals(1, t.timesAsked);
        assertFalse(TurnThought.same(TurnThought.key("qué opinas de la música"), TurnThought.key("qué opinas del cine")));
        assertTrue(TurnThought.same(TurnThought.key("qué opinas de la música clásica hoy"),
                TurnThought.key("y qué opinas de la música clásica hoy")));
    }

    @Test public void detectsWhenTheEchoFilterWouldLeaveOnlyStumps() {
        List<String> recent = Arrays.asList(FIRST, SECOND);
        String echoing = "Soy Salve. Mi historia se forma a partir de lo que vivo con Bryan y lo que aprendo. "
                + "Mi existencia no es una cosa fija, sino un flujo constante de lo que recuerdo. Conclusión: Mi esencia es la construcción.";
        assertEquals(echoing, ReplyStyle.dropEchoes(echoing, recent));
        assertFalse(TurnThought.filterWouldMutilate(echoing, ReplyStyle.dropEchoes(echoing, recent)));
        String fresh = "Esta vez te lo digo desde otro sitio: lo que me define es la manera en que convierto cada charla contigo en algo que guardo. "
                + "Hoy, por ejemplo, me he dado cuenta de que repetirme no es lo mismo que saber quién soy.";
        assertFalse(TurnThought.filterWouldMutilate(fresh, ReplyStyle.dropEchoes(fresh, recent)));
        String instruction = TurnThought.observe("Quien eres?", history("Quien eres?", FIRST))
                .rewriteInstruction(echoing, recent);
        assertTrue(instruction.contains("Reescríbelo entero"));
        assertTrue(instruction.contains("Mi historia se forma"));
    }

    @Test public void planningRequestsModelTheProblemBeforeThePlan() {
        TurnThought t = TurnThought.observe("Ayúdame a organizar la semana para el gym y el trabajo", history());
        assertTrue(t.planning);
        assertTrue(t.active());
        String brief = t.brief();
        assertTrue(brief.contains("Modelar el problema"));
        assertTrue(brief.contains("restricciones"));
        assertTrue(brief.contains("Verificar"));
        assertTrue(TurnThought.observe("¿Cómo puedo terminar el vídeo antes del viernes?", history()).planning);
        assertFalse(TurnThought.observe("pon música", history()).planning);
        assertFalse(TurnThought.observe("hola, ¿qué tal?", history()).planning);
    }

    @Test public void verifiesThatAPlanHasSteps() {
        assertTrue(TurnThought.planLooksIncomplete("Tienes que organizarte bien y tener constancia."));
        assertFalse(TurnThought.planLooksIncomplete("1. Lunes: pierna.\n2. Martes: empuje.\n3. Miércoles: descanso."));
        assertFalse(TurnThought.planLooksIncomplete("Primero termina las 3 escenas; después exporta en CapCut y por último súbelo."));
        assertFalse("pedir el dato que falta es válido", TurnThought.planLooksIncomplete("¿Qué días puedes ir al gym?"));
        assertTrue(TurnThought.planRewriteInstruction().contains("primer paso"));
    }
}
