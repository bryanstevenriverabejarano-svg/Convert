package salve.core.cognition;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.Test;
import salve.core.autonomy.AutonomousToolCommand;
import salve.core.conversation.ChatMessage;
import salve.core.conversation.IdentityContextFocus;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static org.junit.Assert.*;

public class IdentityContextFocusTest {
    private static final String OWN="Mi nombre [recuerdos:42, declaración]: Liria\nINTERLOCUTOR: declarado";
    private static final String APP="Aplicación: Aster. Nombre personal sin confirmar en este turno.\nINTERLOCUTOR: invitado";
    private static final List<ChatMessage> HISTORY=Arrays.asList(
        new ChatMessage(ChatMessage.Role.USER,"Soy Gemma 4, una cita de prueba.",1),
        new ChatMessage(ChatMessage.Role.ASSISTANT,"Soy Gemma 4, un modelo de lenguaje.",2));
    private JsonObject build(String question,String self,int cap){
        JsonObject state=new JsonObject();state.addProperty(SocialConversationPrompt.FLAG,true);
        String prompt=CognitivePrompt.build("",question,state,self,"","CONVERSACION_COTIDIANA: responde al mensaje actual.",HISTORY,
                Collections.emptyMap(),new JsonArray(),false,2,cap);
        assertTrue(prompt.length()<=cap);
        return AutonomousToolCommand.parseObject(prompt.substring(prompt.lastIndexOf('\n')+1));
    }
    @Test public void ownNameIsSourcedNotHardcoded(){
        for(int cap:new int[]{3200,6000,10000}){
            JsonObject data=build("Quien eres?",OWN,cap), focus=data.getAsJsonObject("TASK_STATE").getAsJsonObject("identity_evidence");
            assertNotNull(focus);assertEquals("Liria",focus.get("declared_name").getAsString());
            assertEquals("declaracion_propia_disponible",focus.get("source").getAsString());
            assertFalse(focus.has("application_label"));
            assertEquals("Quien eres?",data.get("USER_INPUT").getAsString());
            assertTrue(data.getAsJsonArray("HISTORY").toString().contains("cita de prueba"));
            assertTrue(data.getAsJsonArray("HISTORY").toString().contains("un modelo de lenguaje"));
            assertTrue(data.getAsJsonArray("HISTORY").toString().contains("dialogo_previo_no_prueba_de_identidad"));
            assertFalse(data.getAsJsonArray("HISTORY").get(0).getAsJsonObject().has("identity_evidence_status"));
        }
        assertEquals("Soy Gemma 4, un modelo de lenguaje.",HISTORY.get(1).getContent());
    }
    @Test public void publicNameIsNotPersonalAndMissingStaysMissing(){
        JsonObject focus=IdentityContextFocus.evidence(APP);
        assertEquals("Aster",focus.get("application_label").getAsString());assertFalse(focus.has("declared_name"));
        assertEquals("sin_declaracion_confirmada",IdentityContextFocus.evidence("").get("source").getAsString());
        assertFalse(IdentityContextFocus.evidence("not evidence\n"+OWN).has("declared_name"));
        assertFalse(IdentityContextFocus.evidence("Mi nombre [recuerdos:42, declaración]: Gemma 4").has("declared_name"));
    }
    @Test public void ordinaryHistoryIsNotChanged(){
        JsonObject data=build("Hola, como estas?",OWN,8000);
        assertFalse(data.getAsJsonObject("TASK_STATE").has("identity_evidence"));
        assertTrue(data.getAsJsonArray("HISTORY").toString().contains("un modelo de lenguaje"));
    }
}
