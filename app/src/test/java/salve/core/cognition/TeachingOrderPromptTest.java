package salve.core.cognition;

import org.junit.Test;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Arrays;
import java.util.Collections;
import salve.core.conversation.ChatMessage;
import static org.junit.Assert.*;

public class TeachingOrderPromptTest {
    private static final String[] REQUESTS = {
        "Salve, sin hablar de los ejemplos anteriores, como explicarias a una persona la diferencia entre observar algo y proponer una hipotesis? Usa un ejemplo sencillo de la vida diaria.",
        "Sin usar los ejemplos anteriores, explica la diferencia entre medir una temperatura y estimar una temperatura? Da un ejemplo cotidiano.",
        "Sin repetir los ejemplos anteriores, explica la diferencia entre masa y peso? Da un ejemplo cotidiano.",
        "Sin hablar de los ejemplos anteriores, explica la diferencia entre velocidad media y aceleracion? Usa un ejemplo sencillo."
    };
    private static final String OLD = "EJEMPLO_ANTERIOR_EXCLUIDO";
    private JsonObject build(String q, boolean selected, boolean retry, int cap) {
        String built = CognitivePrompt.build("private core", q, new JsonObject(), "private self", OLD, OLD,
                Arrays.asList(new ChatMessage(ChatMessage.Role.USER, OLD, 1),
                        new ChatMessage(ChatMessage.Role.ASSISTANT, OLD, 2)),
                Collections.emptyMap(), new JsonArray(), false, 2, cap, selected, retry);
        assertTrue(built.length() <= cap);
        return JsonParser.parseString(built.substring(built.lastIndexOf('\n')+1)).getAsJsonObject();
    }
    @Test public void initialAndExistingReviewPrioritizeConcreteApplicationWithoutCopyingOldContent() {
        for (String q : REQUESTS) for (int cap : new int[]{3200, 6000, 10500}) {
            JsonObject initial=build(q,true,false,cap);
            JsonObject retried=build(q,true,true,cap);
            assertEquals(q,initial.get("USER_INPUT").getAsString());
            assertEquals(q,retried.get("USER_INPUT").getAsString());
            String focus=initial.getAsJsonObject("TASK_STATE").get("source_scope").getAsString();
            assertTrue(focus.startsWith("Empieza con un caso concreto"));
            assertTrue(focus.contains("aplica los dos al mismo ejemplo cotidiano"));
            assertTrue(focus.contains("ambos conceptos"));
            assertFalse(initial.getAsJsonObject("TASK_STATE").has("source_recheck"));
            String retry=retried.getAsJsonObject("TASK_STATE").get("source_recheck").getAsString();
            assertTrue(retry.contains("Comienza por un ejemplo concreto nuevo"));
            assertTrue(retry.contains("ambos conceptos"));
            assertTrue(retry.contains("Sin introducción"));
            assertFalse(initial.toString().contains(OLD));
            assertFalse(retried.toString().contains(OLD));
            assertEquals(0,retried.getAsJsonObject("TOOL_CATALOG").size());
        }
    }
    @Test public void otherIndependentEvidenceKeepsOriginalRecheckAndScope() {
        String q="Otro experimento ficticio independiente: la ruta C tardo 12 min y la ruta D tardo 9 min. No controlamos el viento. Que conclusion es segura y que conclusion no? Dos frases.";
        JsonObject task=build(q,true,true,3200).getAsJsonObject("TASK_STATE");
        assertTrue(task.get("source_scope").getAsString().startsWith("Ejercicio ficticio independiente"));
        assertTrue(task.get("source_recheck").getAsString().startsWith("Vuelve a responder a todas las preguntas"));
        assertFalse(task.get("source_recheck").getAsString().contains("ejemplo concreto"));
    }
    @Test public void noNewScopeOrRecheckOnOrdinaryOrControllerExcludedTurn() {
        String q="Explica la diferencia entre masa y peso? Da un ejemplo cotidiano.";
        assertFalse(build(q,true,true,6000).getAsJsonObject("TASK_STATE").has("source_recheck"));
        assertFalse(build(REQUESTS[0],false,true,6000).getAsJsonObject("TASK_STATE").has("source_recheck"));
    }
}
