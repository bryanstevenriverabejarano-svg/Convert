package salve.core.cognition;

import org.junit.Test;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import salve.core.conversation.ChatMessage;
import static org.junit.Assert.*;

public class EpistemicPromptFocusTest {
    private static final String ACTUAL = "Salve, me gustaria volver a nuestro tema de la ciencia. Imagina que dos investigadores llegan a conclusiones opuestas con los mismos datos, sin pruebas adicionales. Que conclusion considerarias verdadera y por que? Solo conversemos.";

    @Test public void actualAndUnseenQuestionsRecognizeEvidenceTensionWithoutChoosingTruth() {
        for (String request : new String[]{ACTUAL,
                "Dos hipótesis incompatibles tienen mediciones insuficientes. ¿Cuál sería más fiable?",
                "Dos análisis arrojan resultados diferentes con las mismas observaciones. ¿Cómo evaluarías cuál es correcta?",
                "Una explicación encaja con los datos pero no tenemos pruebas adicionales. ¿Se puede afirmar que es verdadera?",
                "Dos interpretaciones explican los mismos datos. ¿Cómo decidir cuál es válida?",
                "Dos sensores marcan 17 y 23 sin calibración. ¿Qué lectura sería exacta?",
                "Dos balanzas dan valores diferentes sin referencia. ¿Cuál es la medida real?"}) {
            assertTrue(request, EpistemicPromptFocus.relevant(request));
        }
        String instruction = EpistemicPromptFocus.instruction();
        assertTrue(instruction.contains("una explicación posible"));
        assertTrue(instruction.contains("criterio provisional"));
        assertFalse(instruction.contains("investigadores"));
        assertFalse(instruction.contains("variable"));
        assertTrue(instruction.contains("datos concretos del caso"));
        assertTrue(instruction.contains("comprobación distinguiría opciones"));
        assertFalse(instruction.contains("termómetro"));
        assertFalse(instruction.contains("17"));
        assertFalse(instruction.contains("23"));
    }

    @Test public void ordinaryConversationIdentityAndCreativeRequestsDoNotGetEpistemicHint() {
        for (String request : new String[]{"¿Qué opinas de la ciencia?", "¿Qué datos registra mi reloj?",
                "Inventa un cuento sobre dos teorías y pruebas contradictorias.",
                "¿Cómo se llama la autora del informe?","¿Quién eres?",
                "Cuéntame una historia de dos investigadores con ideas opuestas.",
                "¿Qué es una hipótesis científica?", "¿Qué temperatura indica el termómetro?"}) {
            assertFalse(request, EpistemicPromptFocus.relevant(request));
        }
    }

    private static JsonObject data(String prompt) {
        return salve.core.autonomy.AutonomousToolCommand.parseObject(prompt.substring(prompt.lastIndexOf('\n') + 1));
    }

    @Test public void compactPromptPreservesQuestionAndFollowupContextWithNoNewRequiredAction() {
        List<ChatMessage> history = Arrays.asList(
                new ChatMessage(ChatMessage.Role.USER, "Hablemos de falsabilidad", 1),
                new ChatMessage(ChatMessage.Role.ASSISTANT, "Una hipótesis puede ponerse a prueba.", 2));
        for (int cap : new int[]{3000,3500,6000}) {
            String built = CognitivePrompt.build("", ACTUAL,new JsonObject(), "Yo soy Salve.",
                    "Contexto anterior", "Diálogo abierto", history, Collections.emptyMap(),
                    new JsonArray(),false,2,cap);
            assertTrue(built.length() <= cap);
            JsonObject data = data(built);
            JsonObject task = data.getAsJsonObject("TASK_STATE");
            assertEquals(ACTUAL,data.get("USER_INPUT").getAsString());
            assertEquals(EpistemicPromptFocus.instruction(), task.get("epistemic_focus").getAsString());
            assertFalse(task.has("required_action"));
            assertEquals(0,data.getAsJsonObject("TOOL_CATALOG").size());
            assertTrue(data.has("SELF_MODEL"));
            if (cap >= 6000) assertFalse(data.getAsJsonArray("HISTORY").isEmpty());
        }
    }

    @Test public void measurementCaseGetsContextualGroundingRatherThanAUniversalSlogan() {
        String q = "Dos termómetros indican 18 y 24 sin calibración. ¿Cuál es la temperatura real?";
        List<ChatMessage> history = Arrays.asList(
                new ChatMessage(ChatMessage.Role.USER, ACTUAL, 1),
                new ChatMessage(ChatMessage.Role.ASSISTANT, "El conjunto de datos es insuficiente para una verdad absoluta.", 2));
        String built = CognitivePrompt.build("", q, new JsonObject(), "Yo soy Salve.", "", "", history,
                Collections.emptyMap(), new JsonArray(), false, 2, 3000);
        JsonObject data = data(built);
        String focus = data.getAsJsonObject("TASK_STATE").get("epistemic_focus").getAsString();
        assertEquals(q, data.get("USER_INPUT").getAsString());
        assertTrue(focus.contains("datos concretos del caso"));
        assertTrue(focus.contains("comprobación distinguiría opciones"));
        assertFalse(focus.contains("18"));
        assertFalse(focus.contains("24"));
        assertFalse(focus.contains("calibración"));
    }

    @Test public void ordinaryConversationHasNoEpistemicMetadataOrExtraTool() {
        String built = CognitivePrompt.build("", "¿Qué te gustaría aprender?", new JsonObject(), "Soy Salve.",
                "", "", Collections.emptyList(), Collections.emptyMap(), new JsonArray(), false, 2, 3000);
        JsonObject task = data(built).getAsJsonObject("TASK_STATE");
        assertFalse(task.has("epistemic_focus"));
        assertFalse(task.has("required_action"));
    }
}
