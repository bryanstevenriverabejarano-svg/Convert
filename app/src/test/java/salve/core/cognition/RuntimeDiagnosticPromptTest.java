package salve.core.cognition;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import salve.core.autonomy.AutonomousToolCommand;
import salve.core.conversation.ChatMessage;
import static org.junit.Assert.*;

/** Actual live prompt assembly contract: ordinary reasoning retains memory and tools, never unsolicited telemetry. */
public class RuntimeDiagnosticPromptTest {
    private JsonObject state() {
        JsonObject state=new JsonObject(), participant=new JsonObject();
        state.addProperty("source","Android/controller");
        state.addProperty("ram_available",123456);
        state.addProperty("low_memory",false);
        state.addProperty("phase","before_inference");
        state.addProperty("pending_action","none");
        participant.addProperty("address_rule","Interlocutor declarado: Nouclau");
        state.add("TURN_PARTICIPANT",participant);
        return state;
    }
    private JsonObject data(String prompt) {
        return AutonomousToolCommand.parseObject(prompt.substring(prompt.lastIndexOf('\n')+1));
    }
    @Test public void ordinaryComplexQuestionRetainsRealEvidenceAndAuthorizedToolsAtDifferentBudgets() {
        String input="¿Cómo podemos reducir errores al aprender conceptos nuevos?";
        Map<String,CognitiveTurn.Tool> tools=new LinkedHashMap<>();
        tools.put("memory.lookup",new CognitiveTurn.Tool("consulta recuerdos pertinentes",a->new CognitiveTurn.Receipt("ok")));
        tools.put("web.search",new CognitiveTurn.Tool("busca fuentes pertinentes",a->new CognitiveTurn.Receipt("ok")));
        for(int budget:new int[]{3000,6000,10500}) {
            String prompt=CognitivePrompt.build("CONVERSACIÓN\nMi regla propia.\nMETACOGNICIÓN TÉCNICA\nNo pertinente.\nDELIBERACIÓN INTERNA\nCompara evidencia.",
                    input,RuntimeDiagnosticScope.hide(state()),"Salve","Fuente Nuvarel: contrastar hipótesis.",
                    "Contexto del objetivo actual.",
                    Arrays.asList(new ChatMessage(ChatMessage.Role.USER,"Hablemos de aprendizaje.",10),
                            new ChatMessage(ChatMessage.Role.ASSISTANT,"Podemos contrastar ejemplos.",20)),
                    tools,new JsonArray(),false,2,budget);
            assertTrue(prompt.length()<=budget);
            assertEquals(input,data(prompt).get("USER_INPUT").getAsString());
            assertFalse(prompt.contains("ram_available"));
            assertFalse(prompt.contains("METACOGNICIÓN TÉCNICA"));
            assertFalse(prompt.contains("Prima SYSTEM_STATE reciente"));
            assertTrue(prompt.contains("Nouclau"));
            assertTrue(data(prompt).getAsJsonObject("TOOL_CATALOG").has("memory.lookup"));
            assertFalse(data(prompt).getAsJsonObject("TOOL_CATALOG").has("runtime.status"));
            assertTrue(data(prompt).get("MEMORY_CONTEXT").getAsString().contains("Nuvarel"));
            assertFalse(data(prompt).getAsJsonArray("HISTORY").isEmpty());
            assertEquals(prompt,CognitivePrompt.withEngine(prompt,"Gemma NPU confirmado",true,2048));
        }
    }
    @Test public void explicitlyRequestedDiagnosticStillHasCurrentEngineAndRuntimeEvidence() {
        String input="¿Qué RAM tienes disponible?";
        Map<String,CognitiveTurn.Tool> tools=Collections.singletonMap("runtime.status",
                new CognitiveTurn.Tool("mide estado y RAM",a->new CognitiveTurn.Receipt("medido")));
        String prompt=CognitivePrompt.build("",input,state(),"","",
                "",Collections.emptyList(),tools,new JsonArray(),false,2,3200);
        String decorated=CognitivePrompt.withEngine(prompt,"Gemma NPU confirmado",true,2048);
        assertTrue(decorated.contains("ram_available"));
        assertTrue(decorated.contains("execution_provider"));
        assertTrue(decorated.contains("Gemma NPU confirmado"));
        assertTrue(data(decorated).getAsJsonObject("TOOL_CATALOG").has("runtime.status"));
    }
    @Test public void isolatedTranslationRetainsControllerTelemetryBoundary() {
        String q="Traduce al inglés: «La hoja contiene tres materiales»";
        String prompt=CognitivePrompt.build("",q,RuntimeDiagnosticScope.hide(state()),"","",
                "",Collections.emptyList(),Collections.emptyMap(),new JsonArray(),false,2,3200);
        assertFalse(prompt.contains("ram_available"));
        assertEquals(prompt,CognitivePrompt.withEngine(prompt,"Gemma NPU confirmado",true,2048));
    }
}
