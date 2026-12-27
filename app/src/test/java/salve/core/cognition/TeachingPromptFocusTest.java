package salve.core.cognition;

import org.junit.Test;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import salve.core.conversation.ChatMessage;

public class TeachingPromptFocusTest {
    private static final String LESSON = "Enséñame por qué una palanca facilita levantar una carga, con una analogía y un caso nuevo para probar el principio.";
    private static final String TRANSFER = "¿Qué principio podemos extraer de nuestra conversación y cómo aplicarlo a otro contexto?";
    private static final String NOVEL = "Quiero aprender por qué sumar fracciones requiere un denominador común y aplicar la idea a otro problema.";

    @Test public void teachingAndTransferAcrossUnseenTopicsAreRecognized() {
        for (String request : new String[]{LESSON,TRANSFER,NOVEL,
                "Ayúdame a comprender cómo un presupuesto limita distintas decisiones.",
                "Enséñame cómo funciona una imagen digital.",
                "Explica el principio de un algoritmo y generaliza a otro contexto.",
                "Dame una analogía de la propagación de una onda.",
                "¿Cómo aplicarias una regla general a una situación nueva?"}) {
            assertTrue(request,TeachingPromptFocus.relevant(request));
        }
    }

    @Test public void ordinaryChatMediaAndLearningReportsDoNotBecomeLessons() {
        for (String request : new String[]{"¿Qué te despierta curiosidad?", "¿Qué aprendiste hoy?",
                "Enséñame una foto de una iguana.", "Enséñame tus recuerdos.",
                "¿Puedes enseñarme el registro?", "No quiero aprender eso.",
                "Enséñale a dibujar.", "¿Qué fecha es?", "Inventa un cuento con una analogía.",
                "¿Cuánto es cuatro más ocho?"}) {
            assertFalse(request,TeachingPromptFocus.relevant(request));
        }
    }

    @Test public void guidanceUsesTransferAndLimitsWithoutFactTemplatesOrClaimsOfLearning() {
        String guide = TeachingPromptFocus.instruction();
        assertTrue(guide.contains("principio y sus límites"));
        assertTrue(guide.contains("ejemplo o analogía"));
        assertTrue(guide.contains("aplicación nueva"));
        assertTrue(guide.contains("comprobar si se transfiere"));
        assertTrue(guide.contains("analogía no es una prueba"));
        assertTrue(guide.contains("No afirmes aprendizaje persistente ni guardado"));
        for (String fact : new String[]{"palanca","fracc","denominador","presupuesto","onda"}) assertFalse(fact,guide.contains(fact));
    }

    private static JsonObject data(String prompt) {
        return salve.core.autonomy.AutonomousToolCommand.parseObject(prompt.substring(prompt.lastIndexOf('\n') + 1));
    }

    @Test public void firstPassTeachingPromptPreservesQuestionContextAndExistingInferenceBudget() {
        List<ChatMessage> history = Arrays.asList(
                new ChatMessage(ChatMessage.Role.USER,"Me interesan los mecanismos generales.",1),
                new ChatMessage(ChatMessage.Role.ASSISTANT,"Podemos contrastar ejemplos.",2));
        for (int cap : new int[]{3000,3500,6000}) {
            for (String request : new String[]{LESSON,TRANSFER,NOVEL}) {
                String built = CognitivePrompt.build("",request,new JsonObject(),"Soy Salve.","Contexto anterior",
                        "Diálogo abierto",history,Collections.emptyMap(),new JsonArray(),false,2,cap);
                assertTrue(built.length() <= cap);
                JsonObject json = data(built);
                assertEquals(request,json.get("USER_INPUT").getAsString());
                JsonObject task = json.getAsJsonObject("TASK_STATE");
                assertEquals(TeachingPromptFocus.instruction(),task.get("teaching_focus").getAsString());
                assertEquals(CognitiveTurn.MAX_INFERENCES,task.get("max_inferences").getAsInt());
                assertEquals(2,task.get("tools_remaining").getAsInt());
                assertFalse(task.has("required_action"));
                assertTrue(json.getAsJsonObject("TOOL_CATALOG").isEmpty());
                assertTrue(json.has("SELF_MODEL"));
                if (cap >= 6000) assertFalse(json.getAsJsonArray("HISTORY").isEmpty());
            }
        }
    }

    @Test public void teachingAndEpistemicLimitsCoexistWithoutReplacingTheQuestion() {
        String q = "Enséñame cómo valorar dos hipótesis incompatibles con datos insuficientes. ¿Cuál sería más fiable?";
        for (int cap : new int[]{3000,3500,6000}) {
            String built = CognitivePrompt.build("",q,new JsonObject(),"Soy Salve.","","",
                    Collections.emptyList(),Collections.emptyMap(),new JsonArray(),false,2,cap);
            assertTrue(built.length() <= cap);
            JsonObject json = data(built);
            JsonObject task = json.getAsJsonObject("TASK_STATE");
            assertEquals(q,json.get("USER_INPUT").getAsString());
            assertEquals(TeachingPromptFocus.instruction(),task.get("teaching_focus").getAsString());
            assertEquals(EpistemicPromptFocus.instruction(),task.get("epistemic_focus").getAsString());
            assertFalse(task.has("required_action"));
            assertEquals(CognitiveTurn.MAX_INFERENCES,task.get("max_inferences").getAsInt());
        }
    }

    @Test public void openDialogueAndNarrativeAreNotConstrainedByTeachingMetadata() {
        String normal = CognitivePrompt.build("", "¿Qué te gusta imaginar?",new JsonObject(),"Soy Salve.","","",
                Collections.emptyList(),Collections.emptyMap(),new JsonArray(),false,2,3000);
        assertFalse(data(normal).getAsJsonObject("TASK_STATE").has("teaching_focus"));
        String story = CognitivePrompt.build("", LESSON,new JsonObject(),"Soy Salve.","","MODO_HISTORIA (activo)",
                Collections.emptyList(),Collections.emptyMap(),new JsonArray(),false,2,3000);
        assertFalse(data(story).getAsJsonObject("TASK_STATE").has("teaching_focus"));
    }
}
