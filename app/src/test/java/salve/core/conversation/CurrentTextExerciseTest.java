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
