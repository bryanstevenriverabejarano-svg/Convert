package salve.core.cognition;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import salve.core.conversation.ChatMessage;
import static org.junit.Assert.*;

public class IndependentCitationScopeTest {
    private static final String ACTUAL = "Ejercicio ficticio: un registro resume que Ana dijo que tenia un paraguas rojo, pero no conservamos sus palabras exactas. Podemos citarlo entre comillas como si fuera el original? Explica por que.";
    private static final String NOVEL_MISSING = "Caso hipotético: solo queda una paráfrasis de la entrevista. ¿Es correcto citarla entre comillas como original?";
    private static final String NOVEL_AVAILABLE = "Ejercicio inventado: conservamos la transcripción del juicio, palabra por palabra. ¿Podemos citarla literalmente?";
    private static final String STALE = "La masa y el peso son conceptos diferentes: masa es cantidad de materia y peso es fuerza.";
    private static final String PREVIOUS = "¿Cuál es la diferencia entre masa y peso?";

    @Test public void actualAndUnseenCasesOfBothSourceConditionsAreIndependent() {
        for (String q : new String[]{ACTUAL,NOVEL_MISSING,NOVEL_AVAILABLE,
                "Otro ejemplo ficticio independiente: no tenemos el texto original de una carta. ¿Podemos citar el resumen entre comillas?",
                "Caso ficticio: tenemos las palabras exactas de una declaración. ¿Sería correcto citarlas literalmente?"}) {
            assertTrue(q,SensoryEvidenceFocus.independentExercise(q));
            assertTrue(SensoryEvidenceFocus.independentScopeInstruction(q).contains("estado de la fuente"));
            assertTrue(EpistemicPromptFocus.relevant(q));
        }
    }

    @Test public void doesNotIsolateOrdinaryFollowupsIncompletePremisesOrExternalActions() {
        for (String q : new String[]{ACTUAL.substring("Ejercicio ficticio: ".length()),
                "Ejercicio ficticio: ¿Podemos citar el resumen como original?",
                "Ejercicio ficticio: tenemos un resumen del caso anterior. ¿Podemos citarlo como original?",
                "Caso ficticio: tenemos un resumen de nuestra conversación. ¿Podemos citarlo como original?",
                "Caso hipotético: solo queda una paráfrasis. Busca el original. ¿Podemos citarla entre comillas?",
                "Ejercicio ficticio: tenemos un resumen; ¿podemos citarlo como original? Prepara un PDF.",
                "Ejercicio ficticio: no tenemos un resumen. ¿Podemos citarlo como original? Guarda la respuesta.",
                "Ejercicio ficticio: tenemos un resumen. ¿Podemos citarlo como original? Traduce la respuesta.",
                "Ejercicio ficticio: ¿quién soy? Tenemos un resumen. ¿Podemos citarlo como original?"}) {
            assertFalse(q,SensoryEvidenceFocus.independentExercise(q));
        }
    }

    private static JsonObject prompt(String q, boolean selected, String context, int cap,
                                     List<ChatMessage> history, JsonArray receipts) {
        JsonObject state=new JsonObject(); state.addProperty("phase","ready");
        state.addProperty("marker","synthetic");
        String built=CognitivePrompt.build("",q,state,"Synthetic SELF ONLY",
                "Synthetic memory only: "+STALE,context,history,Collections.emptyMap(),
                receipts,false,2,cap,selected);
        assertTrue(built.length()<=cap);
        assertTrue(built.contains("SYSTEM_STATE:"));
        assertTrue(built.contains("synthetic"));
        return JsonParser.parseString(built.substring(built.lastIndexOf('\n')+1)).getAsJsonObject();
    }

    @Test public void removesStaleMassWeightPromptCopiesWithoutChangingActualHistory() {
        for (String q : new String[]{ACTUAL,NOVEL_MISSING,NOVEL_AVAILABLE}) {
            List<ChatMessage> history=Arrays.asList(new ChatMessage(ChatMessage.Role.USER,PREVIOUS,1),
                    new ChatMessage(ChatMessage.Role.ASSISTANT,STALE,2),
                    new ChatMessage(ChatMessage.Role.USER,q,3));
            for (int cap : new int[]{3200,6000,10500}) {
                JsonObject baseline=prompt(q,false,"Unrelated prior context: "+STALE,cap,history,new JsonArray());
                JsonObject isolated=prompt(q,SensoryEvidenceFocus.independentExercise(q),
                        "Unrelated prior context: "+STALE,cap,history,new JsonArray());
                if (cap>=6000) assertTrue(baseline.toString().contains(STALE));
                assertEquals(q,isolated.get("USER_INPUT").getAsString());
                assertEquals(0,isolated.getAsJsonArray("HISTORY").size());
                assertEquals("",isolated.get("MEMORY_CONTEXT").getAsString());
                assertEquals("",isolated.get("CONTEXT").getAsString());
                assertFalse(isolated.has("SELF_MODEL"));
                assertFalse(isolated.toString().contains(STALE));
                JsonObject task=isolated.getAsJsonObject("TASK_STATE");
                assertTrue(task.get("source_scope").getAsString().contains("estado de la fuente"));
                assertTrue(task.get("epistemic_focus").getAsString().contains("original verificable"));
                assertFalse(task.has("required_action"));
                assertEquals(0,isolated.getAsJsonObject("TOOL_CATALOG").size());
            }
            assertEquals(3,history.size());
            assertEquals(STALE,history.get(1).getContent());
        }
    }

    @Test public void controllerSelectionAndExistingStoryReceiptGuardRemainRequired() {
        List<ChatMessage> history=Arrays.asList(new ChatMessage(ChatMessage.Role.USER,PREVIOUS,1),
                new ChatMessage(ChatMessage.Role.ASSISTANT,STALE,2));
        JsonArray receipt=new JsonArray(); receipt.add("synthetic tool receipt");
        for (JsonObject data : Arrays.asList(
                prompt(ACTUAL,false,"",6000,history,new JsonArray()),
                prompt(ACTUAL,true,"MODO_HISTORIA (activo)",6000,history,new JsonArray()),
                prompt(ACTUAL,true,"",6000,history,receipt))) {
            assertFalse(data.getAsJsonObject("TASK_STATE").has("source_scope"));
            assertTrue(data.toString().contains(STALE));
        }
    }
}