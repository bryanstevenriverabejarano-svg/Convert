package salve.core.cognition;

import org.junit.Test;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import salve.core.conversation.ChatMessage;
import salve.core.conversation.TurnFocus;
import static org.junit.Assert.*;

public class CurrentTextExercisePromptTest {
    private static final String INPUT = "Ejercicio ficticio de comprension lectora: Vera guarda una llave amarilla en una caja roja. De que color es la caja? Responde en una frase.";
    private static final String SELF = "Mi nombre es Salve. Mi memoria guarda experiencias.";
    private static final List<ChatMessage> HISTORY = Arrays.asList(
            new ChatMessage(ChatMessage.Role.USER, "¿Quién eres?", 1),
            new ChatMessage(ChatMessage.Role.ASSISTANT, SELF, 2));
    private static JsonObject data(String prompt) {
        return salve.core.autonomy.AutonomousToolCommand.parseObject(prompt.substring(prompt.lastIndexOf('\n') + 1));
    }
    private static String prompt(String request, String context, int budget) {
        return CognitivePrompt.build("", request, new JsonObject(), SELF,
                "recuerdo anterior ".repeat(100), context, HISTORY, Collections.emptyMap(),
                new JsonArray(), false, 2, budget);
    }

    @Test public void tightlyBudgetedPromptKeepsWholePassageAndQuestionWithNoIdentityOrOldHistory() {
        for (int budget : new int[]{3000,3500,6000}) {
            String built = prompt(INPUT, "Identidad antigua ".repeat(500), budget);
            assertTrue(built.length() <= budget);
            JsonObject data = data(built);
            assertEquals(INPUT, data.get("USER_INPUT").getAsString());
            assertFalse(data.has("SELF_MODEL"));
            assertEquals("", data.get("MEMORY_CONTEXT").getAsString());
            assertTrue(data.getAsJsonArray("HISTORY").isEmpty());
            assertTrue(data.getAsJsonObject("TASK_STATE").get("focus").getAsString().contains("pregunta de USER_INPUT"));
            assertFalse(built.contains(SELF));
        }
    }

    @Test public void focalReviewRetainsLiteralInputAndCorrectionWithoutBakingAnswer() {
        JsonObject data = data(prompt(INPUT, TurnFocus.TEXT_EXERCISE_REVIEW + " contexto anterior", 3500));
        assertEquals(INPUT, data.get("USER_INPUT").getAsString());
        String focus = data.getAsJsonObject("TASK_STATE").get("focus_revision").getAsString();
        assertTrue(focus.contains("autopresentación ajena"));
        assertFalse(focus.contains("roja"));
        assertFalse(focus.contains("Vera"));
    }

    @Test public void genericComprehensionAndEchoRepairKeepNewLiteralPassageInsteadOfOldReply() {
        String q = "Ejercicio de comprension: Marina deja un cuaderno verde en una estanteria blanca y una taza azul en una mesa negra. De que color es la estanteria? Responde en una frase.";
        List<ChatMessage> earlier = Arrays.asList(new ChatMessage(ChatMessage.Role.USER, INPUT, 1),
                new ChatMessage(ChatMessage.Role.ASSISTANT, "La caja es roja.", 2));
        for (String correction : new String[]{"", TurnFocus.TEXT_EXERCISE_ECHO_REVIEW}) {
            String built = CognitivePrompt.build("", q, new JsonObject(), SELF, "memoria anterior",
                    correction, earlier, Collections.emptyMap(), new JsonArray(), false, 2, 3000);
            JsonObject data = data(built);
            assertEquals(q, data.get("USER_INPUT").getAsString());
            assertFalse(data.has("SELF_MODEL"));
            assertTrue(data.getAsJsonArray("HISTORY").isEmpty());
            assertFalse(built.contains("La caja es roja."));
            assertFalse(built.contains("Vera"));
            if (!correction.isEmpty())
                assertEquals(correction, data.getAsJsonObject("TASK_STATE").get("focus_revision").getAsString());
        }
    }

    @Test public void priorExerciseFollowupAndNormalIdentityKeepExistingContextPath() {
        for (String request : new String[]{"En el ejercicio anterior, que objeto guardo Vera?", "¿Quién eres?"}) {
            JsonObject data = data(prompt(request, "", 6000));
            assertEquals(request, data.get("USER_INPUT").getAsString());
            assertTrue(data.has("SELF_MODEL"));
            assertFalse(data.getAsJsonArray("HISTORY").isEmpty());
            assertFalse(data.getAsJsonObject("TASK_STATE").has("focus_revision"));
        }
    }
}
