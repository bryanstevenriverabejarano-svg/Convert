package salve.core.cognition;

import org.junit.Test;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.Arrays;
import java.util.Collections;
import salve.core.conversation.ChatMessage;
import static org.junit.Assert.*;

public class UncontrolledEvidencePromptTest {
    private static final String CASE = "El trayecto A tardó 4,5 min y el B tardó 6 min. No medimos el tráfico. ¿Qué conclusión es segura?";
    private static JsonObject prompt(String input, String context, int cap) {
        String built=CognitivePrompt.build("",input,new JsonObject(),"Soy Salve.","Dato previo: 99 min",context,
                Arrays.asList(new ChatMessage(ChatMessage.Role.USER,"Dato previo: 99 min",1)),
                Collections.emptyMap(),new JsonArray(),false,2,cap);
        assertTrue(built.length()<=cap);
        return salve.core.autonomy.AutonomousToolCommand.parseObject(built.substring(built.lastIndexOf('\n')+1));
    }

    @Test public void explicitCaseGivesLiteralControllerFrameNotConclusion() {
        JsonObject data=prompt(CASE,"",6000);
        JsonObject task=data.getAsJsonObject("TASK_STATE");
        JsonObject frame=task.getAsJsonObject("uncontrolled_evidence");
        assertNotNull(frame);
        assertEquals("El trayecto A tardó 4,5 min y el B tardó 6 min.",frame.get("comparison").getAsString());
        assertEquals("No medimos el tráfico.",frame.get("control_limit").getAsString());
        assertEquals("4,5",frame.get("first_value").getAsString());
        assertEquals("6",frame.get("second_value").getAsString());
        assertEquals("min",frame.get("unit").getAsString());
        assertTrue(frame.get("source").getAsString().contains("no verificado externamente"));
        assertFalse(frame.toString().contains("99"));
        assertFalse(frame.has("cause")); assertFalse(frame.has("conclusion"));
        assertEquals(CASE,data.get("USER_INPUT").getAsString());
        assertTrue(task.get("uncontrolled_evidence_rule").getAsString().contains("no hechos probados ni permisos"));
        assertFalse(task.has("required_action"));
        assertEquals(0,data.getAsJsonObject("TOOL_CATALOG").size());
    }

    @Test public void fullQuestionSurvivesOptionalMetadataAtSmallCaps() {
        for(int cap:new int[]{2800,3000,3500,6000}) {
            JsonObject data=prompt(CASE,"",cap);
            assertEquals(CASE,data.get("USER_INPUT").getAsString());
            JsonObject task=data.getAsJsonObject("TASK_STATE");
            assertEquals(task.has("uncontrolled_evidence"),task.has("uncontrolled_evidence_rule"));
        }
    }

    @Test public void noFrameForMixedMissingOrCreativeDataOrStoryContext() {
        for(String input:new String[]{
                CASE.replace("6 min","6"), CASE.replace("6 min","6 s"),
                "Inventa un cuento. "+CASE, "Guarda esto en recuerdos. "+CASE, "Traduce al inglés: "+CASE,
                "¿Cuál es la conclusión segura?", "No medimos el tráfico. ¿Qué conclusión es segura?"
        }) assertFalse(input,prompt(input,"",6000).getAsJsonObject("TASK_STATE").has("uncontrolled_evidence"));
        assertFalse(prompt(CASE,"MODO_HISTORIA (activo)",6000).getAsJsonObject("TASK_STATE").has("uncontrolled_evidence"));
    }

    @Test public void historyOrContextAloneCannotCreateFrame() {
        JsonObject data=prompt("¿Cuál es la conclusión segura?",CASE,6000);
        assertFalse(data.getAsJsonObject("TASK_STATE").has("uncontrolled_evidence"));
    }
}
