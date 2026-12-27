package salve.core.cognition;

import org.junit.Test;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static org.junit.Assert.*;
import salve.core.conversation.ChatMessage;

public class MethodPromptFocusTest {
    private static final String FIRST = "Pensemos en algo cotidiano: dos cubitos de hielo iguales, uno al sol y otro a la sombra. Como compararias cuanto tardan en derretirse de manera justa? En dos frases.";
    private static final String SECOND = "Esa es una prediccion interesante, pero no sabemos si se cumplira. Que medicion concreta harias y que condiciones mantendrias iguales? Dos frases.";
    private static final String THIRD = "Bien, ahora falta decidir como sabremos cual se derrite primero. Que medida concreta comparariamos al final? Una frase.";

    @Test public void actualNaturalQuestionsAndUnseenFairComparisonsRequestMethod() {
        for (String request : new String[]{FIRST, SECOND, THIRD,
                "Dos macetas reciben distinta cantidad de agua. ¿Cómo compararías su crecimiento de manera justa?",
                "¿Cómo medirías el consumo eléctrico de dos lámparas durante el mismo periodo?",
                "Dos métodos de estudio podrían mejorar el rendimiento. ¿Qué prueba concreta harías?",
                "¿Qué condiciones mantendrías constantes?",
                "¿Cómo comprobarías si un cambio de material influye en el resultado?"}) {
            assertTrue(request, MethodPromptFocus.relevant(request));
        }
    }

    @Test public void openCuriosityPredictionsAndUnrelatedComparisonsStayUnchanged() {
        for (String request : new String[]{"¿Qué te despierta curiosidad?", "¿Qué cubito crees que se derretirá primero?",
                "¿Cuánto tarda en derretirse el hielo?", "¿Cómo compararías dos poemas?",
                "¿Cómo verificarías que soy yo?", "Inventa un cuento sobre un experimento.",
                "¿Qué criterio elegirías para elegir una película?"}) {
            assertFalse(request, MethodPromptFocus.relevant(request));
        }
    }

    @Test public void methodInstructionDistinguishesResultFromExplanatoryFactorWithoutBakingAnswer() {
        String guide = MethodPromptFocus.instruction();
        assertTrue(guide.contains("resultado observable"));
        assertTrue(guide.contains("criterio y unidad"));
        assertTrue(guide.contains("factor cambia"));
        assertTrue(guide.contains("condiciones mantendrías iguales"));
        assertTrue(guide.contains("predicción"));
        assertTrue(guide.contains("medición real"));
        for (String specific : new String[]{"hielo","sol","temperatura","segundos","maceta","agua","lámpara"}) {
            assertFalse(specific, guide.contains(specific));
        }
    }

    private static JsonObject data(String prompt) {
        return salve.core.autonomy.AutonomousToolCommand.parseObject(prompt.substring(prompt.lastIndexOf('\n') + 1));
    }

    @Test public void firstPassHintRetainsActualQuestionAndContextWithoutChangingInferenceOrToolBudget() {
        List<ChatMessage> history = Arrays.asList(
                new ChatMessage(ChatMessage.Role.USER, FIRST, 1),
                new ChatMessage(ChatMessage.Role.ASSISTANT, "La exposición al sol podría acelerar el cambio.", 2));
        for (int cap : new int[]{3000,3500,6000}) {
            for (String request : new String[]{FIRST,SECOND,THIRD}) {
                String built = CognitivePrompt.build("",request,new JsonObject(),"Soy Salve.",
                        "Contexto previo", "Conversemos",history,Collections.emptyMap(),
                        new JsonArray(),false,2,cap);
                assertTrue(built.length() <= cap);
                JsonObject json = data(built);
                assertEquals(request,json.get("USER_INPUT").getAsString());
                JsonObject task = json.getAsJsonObject("TASK_STATE");
                assertEquals(MethodPromptFocus.instruction(), task.get("method_focus").getAsString());
                assertEquals(CognitiveTurn.MAX_INFERENCES,task.get("max_inferences").getAsInt());
                assertEquals(2,task.get("tools_remaining").getAsInt());
                assertFalse(task.has("required_action"));
                assertTrue(json.getAsJsonObject("TOOL_CATALOG").isEmpty());
                assertTrue(json.has("SELF_MODEL"));
                if (cap >= 6000) assertFalse(json.getAsJsonArray("HISTORY").isEmpty());
            }
        }
    }

    @Test public void ordinaryAndNarrativePromptDontGainMethodMetadata() {
        String normal = CognitivePrompt.build("", "¿Qué te interesa aprender?", new JsonObject(),"Soy Salve.","","",
                Collections.emptyList(),Collections.emptyMap(),new JsonArray(),false,2,3000);
        assertFalse(data(normal).getAsJsonObject("TASK_STATE").has("method_focus"));
        String story = CognitivePrompt.build("", FIRST,new JsonObject(),"Soy Salve.","",
                "MODO_HISTORIA (activo)",Collections.emptyList(),Collections.emptyMap(),new JsonArray(),false,2,3000);
        assertFalse(data(story).getAsJsonObject("TASK_STATE").has("method_focus"));
    }
}
