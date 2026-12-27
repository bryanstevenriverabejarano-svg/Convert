package salve.core.conversation;

import org.junit.Test;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

public class CurrentTextExerciseTest {
    private static final String REQUEST = "Ejercicio ficticio de comprension lectora: Vera guarda una llave amarilla en una caja roja. De que color es la caja? Responde en una frase.";
    private static final String INTRO = "Mi nombre es Salve. Como puedes ver, mi memoria es un campo fascinante donde guardo y conecto todo lo que experimento.";
    private static List<ChatMessage> prior() {
        return Arrays.asList(new ChatMessage(ChatMessage.Role.USER, "¿Quién eres?", 1),
                new ChatMessage(ChatMessage.Role.ASSISTANT, INTRO, 2));
    }

    private static final String NEW_REQUEST = "Ejercicio de comprension: Marina deja un cuaderno verde en una estanteria blanca y una taza azul en una mesa negra. De que color es la estanteria? Responde en una frase.";

    @Test public void comprehensionDoesNotRequireTheWordLectoraOrFiction() {
        for (String request : new String[]{NEW_REQUEST,
                "Ejercicio de lectura: La naranja está sobre el plato. ¿Dónde está la naranja?",
                "Ejercicio de comprensión de texto: El autobús llega a las ocho. ¿A qué hora llega?"}) {
            assertTrue(TurnFocus.currentTextExercise(request));
            assertTrue(TurnFocus.independent(request));
            assertTrue(TurnFocus.historyForPrompt(request, prior()).isEmpty());
        }
        assertFalse(TurnFocus.currentTextExercise("Ejercicio de comprensión: ¿Cuál fue el texto anterior?"));
        assertFalse(TurnFocus.currentTextExercise("Ejercicio de comprensión: Marina tiene una taza. ¿Qué dije en el ejercicio anterior?"));
    }

    @Test public void literalUnrelatedEchoRequestsOneFocusedReviewWithoutAssumingTruth() {
        List<String> previous = Arrays.asList("La caja es roja.", INTRO);
        assertEquals(TurnFocus.TEXT_EXERCISE_ECHO_REVIEW,
                TurnFocus.textExerciseProblem(NEW_REQUEST, "La caja es roja.", previous));
        assertNull(TurnFocus.textExerciseProblem(NEW_REQUEST, "La estantería es blanca.", previous));
        assertNull(TurnFocus.textExerciseProblem(NEW_REQUEST, "La caja es roja.",
                java.util.Collections.singletonList("Una respuesta distinta.")));
        assertNull(TurnFocus.textExerciseProblem(REQUEST, "La caja es roja.", previous)); // same data may yield the same answer
        assertNull(TurnFocus.textExerciseProblem(NEW_REQUEST, "Roja.",
                java.util.Collections.singletonList("Roja."))); // not enough evidence to classify a one-word answer as echo
        assertNull(TurnFocus.textExerciseProblem(NEW_REQUEST,
                "Soy Salve. La estantería es blanca; me gusta ese contraste.", previous));
        assertNull(TurnFocus.textExerciseProblem("¿Qué te parece la idea que te propuse?", "La caja es roja.", previous));
        assertNull(TurnFocus.textExerciseProblem("En el ejercicio anterior, ¿de qué color es la caja?", "La caja es roja.", previous));
        assertEquals(TurnFocus.TEXT_EXERCISE_REVIEW, TurnFocus.textExerciseProblem(NEW_REQUEST, INTRO, previous));
    }

    @Test public void actualReadingQuestionIsIndependentFictionWithoutLosingLiteralTask() {
        assertTrue(TurnFocus.currentTextExercise(REQUEST));
        assertTrue(TurnFocus.independent(REQUEST));
        assertTrue(TurnFocus.freshScenario(REQUEST));
        assertTrue(TurnFocus.historyForPrompt(REQUEST, prior()).isEmpty());
        String guide = TurnFocus.guide(REQUEST, prior());
        assertTrue(guide.contains("pregunta de USER_INPUT"));
        assertFalse(guide.contains("roja"));
        assertFalse(guide.contains("Vera"));
    }

    @Test public void completeSelfIntroductionIsRejectedButNotSemanticAnswerPrewritten() {
        assertTrue(TurnFocus.offTaskSelfIntroduction(REQUEST, INTRO));
        assertTrue(TurnChecks.problem(REQUEST, INTRO, true).contains("autopresentación"));
        assertFalse(TurnFocus.offTaskSelfIntroduction(REQUEST, "La caja es roja."));
        assertFalse(TurnFocus.offTaskSelfIntroduction(REQUEST, "Mi nombre es Salve. La caja es roja."));
        assertFalse(TurnFocus.offTaskSelfIntroduction(REQUEST, "Roja. Soy Salve."));
        assertFalse(TurnFocus.offTaskSelfIntroduction("Cuéntame algo sobre ti, Salve", INTRO));
        // This is a focus check only: a wrong literal answer still needs an independent evaluator.
        assertFalse(TurnFocus.offTaskSelfIntroduction(REQUEST, "La caja es amarilla."));
    }

    @Test public void differentPassagesAndRealTextQuestionsDoNotBecomeIdentityOrFiction() {
        String hypothetical = "Ejercicio hipotético de comprensión lectora: El río cruza dos valles. ¿Cuántos valles cruza?";
        String real = "Lee este texto: El informe indica que la oficina abre a las nueve. ¿A qué hora abre la oficina?";
        assertTrue(TurnFocus.currentTextExercise(hypothetical));
        assertTrue(TurnFocus.freshScenario(hypothetical));
        assertTrue(TurnFocus.currentTextExercise(real));
        assertTrue(TurnFocus.independent(real));
        assertFalse(TurnFocus.freshScenario(real));
        assertTrue(TurnFocus.offTaskSelfIntroduction(real, "Soy Salve."));
        assertFalse(TurnFocus.offTaskSelfIntroduction(real,
                "La oficina abre a las nueve. Si vas en festivo, convendría confirmar el horario."));
        assertFalse(TurnFocus.offTaskSelfIntroduction(real,
                "Soy Salve. Abre a las nueve. También puedo ayudarte a organizar la visita."));
        assertTrue(TurnFocus.guide(real, prior()).contains("observación pertinente"));
    }

    @Test public void followupKeepsActualHistoryAndNormalIdentityQuestionRemainsAllowed() {
        List<ChatMessage> history = prior();
        String follow = "En el ejercicio anterior, que objeto guardo Vera? Responde brevemente.";
        assertFalse(TurnFocus.currentTextExercise(follow));
        assertFalse(TurnFocus.independent(follow));
        assertSame(history, TurnFocus.historyForPrompt(follow, history));
        assertFalse(TurnFocus.offTaskSelfIntroduction("¿Quién eres?", INTRO));
        assertFalse(TurnFocus.currentTextExercise("Lee este texto: Hay una caja. ¿Quién eres?"));
        assertFalse(TurnFocus.currentTextExercise("Ejercicio ficticio de comprensión lectora: ¿De qué color es?"));
    }

    @Test public void quotedIdentityInTheActualPassageNotMisclassifiedAsGreeting() {
        String q = "Lee este texto: El personaje dice mi nombre es Salve. ¿Qué frase dice?";
        assertTrue(TurnFocus.currentTextExercise(q));
        assertFalse(TurnFocus.offTaskSelfIntroduction(q, "Mi nombre es Salve."));
    }
}
