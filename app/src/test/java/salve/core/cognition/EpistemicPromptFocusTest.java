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

    @Test public void actualAndNewExperimentalContrastsDistinguishPredictionFromEvidence() {
        for (String request : new String[]{
                "Si observo mas iguanas al sol que a la sombra, puedo asegurar que se orientan por el sol o solo que prefieren el calor?",
                "Pero luz y temperatura cambian a la vez. Que dato faltaria para distinguir las dos explicaciones?",
                "Y si comparo dos lugares con la misma temperatura pero distinta luz, que podria concluir si las iguanas prefieren uno?",
                "Si ahora ambas plantas reciben la misma agua, pero una tiene mas luz, sabes cual crecera mas?",
                "Dos recipientes reciben la misma cantidad de mezcla pero diferente temperatura. ¿Sabemos cuál obtendrá mayor rendimiento?",
                "Veo más gotas sobre la superficie lisa que sobre la rugosa. ¿Puedo concluir que es por la forma?",
                "El espacio y la ventilación varían al mismo tiempo. ¿Qué mediciones necesitamos para distinguirlos?"
        }) {
            assertTrue(request, EpistemicPromptFocus.experimentalContrast(request));
            assertTrue(request, EpistemicPromptFocus.relevant(request));
            String hint = EpistemicPromptFocus.instruction(request);
            assertTrue(request, hint.contains("no inventes su dirección"));
            assertTrue(request, hint.contains("Controlar un factor no prueba"));
            assertFalse(hint.contains("iguanas"));
            assertFalse(hint.contains("plantas"));
        }
    }

    @Test public void contrastHintDoesNotInterfereWithOrdinaryChoicesOrOperations() {
        for (String request : new String[]{
                "Tenemos la misma camiseta pero distinto color, ¿cuál prefieres?",
                "¿Sabes cuál es tu nombre?",
                "Dibuja dos círculos con la misma forma pero distinto color.",
                "Traduce: Si observo mas gotas que ayer, puedo asegurar que llueve?",
                "Busca dos sitios con la misma temperatura pero distinta luz, ¿qué podría concluir?",
                "Inventa un cuento en que dos plantas tienen la misma agua pero distinta luz, ¿sabes cuál crecerá?"
        }) assertFalse(request, EpistemicPromptFocus.experimentalContrast(request));
    }

    @Test public void experimentalContrastReachesBoundedPromptWithoutNewTool() {
        String q = "Si ahora ambas plantas reciben la misma agua, pero una tiene mas luz, sabes cual crecera mas?";
        String built = CognitivePrompt.build("", q, new JsonObject(), "Yo soy Salve.", "", "",
                Collections.emptyList(), Collections.emptyMap(), new JsonArray(), false, 2, 3000);
        JsonObject task = data(built).getAsJsonObject("TASK_STATE");
        assertTrue(task.get("epistemic_focus").getAsString().contains("no inventes su dirección"));
        assertFalse(task.has("required_action"));
        assertEquals(0, data(built).getAsJsonObject("TOOL_CATALOG").size());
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
