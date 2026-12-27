package salve.core.cognition;

import org.junit.Test;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static org.junit.Assert.*;
import salve.core.conversation.ChatMessage;

public class ResponseFormatDirectiveTest {
    private static final String CURIOSITY =
            "Me gustaria saber que despierta tu curiosidad. Si pudieras hacer una pregunta sobre algo cotidiano, cual seria y por que? Una frase, solo conversemos.";
    private static final String ICE =
            "Pensemos en algo cotidiano: dos cubitos de hielo iguales, uno al sol y otro a la sombra. Como compararias cuanto tardan en derretirse de manera justa? En dos frases.";

    @Test public void actualAndUnseenSentenceRequestsUseExactCountOrExplicitMaximum() {
        for (String request : new String[]{CURIOSITY, "¿Qué opinas? Responde en una frase.",
                "¿Cómo lo harías?, en una oración.", "Una frase, por favor."}) {
            assertNotNull(request, ResponseFormatDirective.instruction(request));
            assertTrue(request, ResponseFormatDirective.instruction(request).startsWith("Exactamente 1 frase"));
        }
        assertTrue(ResponseFormatDirective.instruction(ICE).startsWith("Exactamente 2 frases"));
        assertTrue(ResponseFormatDirective.instruction("¿Qué observaste? Responde como máximo 3 frases.").startsWith("Como máximo 3 frases"));
        assertTrue(ResponseFormatDirective.instruction("¿Qué te parece? En dos oraciones.").startsWith("Exactamente 2 frases"));
    }

    @Test public void ordinaryConversationMentionedPhraseAndQuotationsStayUnconstrained() {
        for (String request : new String[]{"¿Qué te gustaría aprender?", "Tengo una frase.", "¿Qué significa una frase?",
                "El cartel decía: «Responde en una frase».", "El manual dice responde en una frase.",
                "No respondas en una frase.", "Escribe un relato de cinco capítulos.", "Solo conversemos."}) {
            assertNull(request, ResponseFormatDirective.instruction(request));
        }
    }

    private static JsonObject data(String prompt) {
        return salve.core.autonomy.AutonomousToolCommand.parseObject(prompt.substring(prompt.lastIndexOf('\n') + 1));
    }

    @Test public void promptKeepsLiteralQuestionAndExplicitFormatInSmallContextsWithoutNewInferences() {
        List<ChatMessage> history = Arrays.asList(
                new ChatMessage(ChatMessage.Role.USER, "Hablemos de ciencia.", 1),
                new ChatMessage(ChatMessage.Role.ASSISTANT, "La observación es importante.", 2));
        for (int cap : new int[]{3000,3500,6000}) {
            for (String request : new String[]{CURIOSITY,ICE}) {
                String built = CognitivePrompt.build("",request,new JsonObject(),"Soy Salve.",
                        "Datos anteriores ".repeat(100),"Diálogo libre",history,Collections.emptyMap(),
                        new JsonArray(),false,2,cap);
                assertTrue(built.length() <= cap);
                JsonObject json = data(built);
                assertEquals(request,json.get("USER_INPUT").getAsString());
                JsonObject task = json.getAsJsonObject("TASK_STATE");
                assertEquals(ResponseFormatDirective.instruction(request),task.get("response_format").getAsString());
                assertEquals(CognitiveTurn.MAX_INFERENCES,task.get("max_inferences").getAsInt());
                assertFalse(task.has("required_action"));
                assertTrue(json.getAsJsonObject("TOOL_CATALOG").isEmpty());
            }
        }
    }

    @Test public void unconstrainedChatAndStoryKeepExistingPath() {
        String normal = CognitivePrompt.build("", "Cuéntame algo que te interese",new JsonObject(),"Soy Salve.","","",
                Collections.emptyList(),Collections.emptyMap(),new JsonArray(),false,2,3000);
        assertFalse(data(normal).getAsJsonObject("TASK_STATE").has("response_format"));
        String story = CognitivePrompt.build("", "Continúa el cuento. En dos frases.",new JsonObject(),"Soy Salve.","",
                "MODO_HISTORIA (activo)",Collections.emptyList(),Collections.emptyMap(),new JsonArray(),false,2,3000);
        assertFalse(data(story).getAsJsonObject("TASK_STATE").has("response_format"));
    }
    @Test public void coexistsWithCausalAndTeachingFocusOnRealisticContextBudgets() {
        String causal = "Un grupo practica con musica y otro en silencio; el primero obtiene 9 y el segundo 6. Podemos concluir que la musica causa mejores notas? Dos frases.";
        String teaching = "Ensename un principio de economia con una analogia cotidiana, su limite y una aplicacion diferente. Cuatro frases.";
        for (int cap : new int[]{3000,3500,6000}) {
            for (String request : new String[]{causal,teaching}) {
                String built = CognitivePrompt.build("",request,new JsonObject(),"Soy Salve.",
                        "Datos anteriores ".repeat(100),"Diálogo libre",Collections.emptyList(),Collections.emptyMap(),
                        new JsonArray(),false,2,cap);
                assertTrue(built.length() <= cap);
                JsonObject json = data(built);
                assertEquals(request,json.get("USER_INPUT").getAsString());
                JsonObject task = json.getAsJsonObject("TASK_STATE");
                assertTrue(task.has("response_format"));
                assertTrue(request,task.has(request.equals(causal) ? "epistemic_focus" : "teaching_focus"));
            }
        }
    }
}
