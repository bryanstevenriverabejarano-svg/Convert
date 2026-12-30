package salve.core.cognition;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.Collections;
import org.junit.Test;
import salve.core.autonomy.AutonomousToolCommand;
import static org.junit.Assert.*;

public class PlanEvidenceFocusTest {
    @Test public void actualFailureAndNovelContextsReceiveMethod(){
        for(String q:new String[]{
            "En ese ejercicio ficticio, la idea de anadir dos fichas no se ha ejecutado. Podemos afirmar que ya existen siete?",
            "Se planea cargar un archivo, sin prueba de ejecucion. Podemos confirmar que ya existe la copia?",
            "Tenemos una propuesta de mover una pieza, pero no se ha realizado. Podemos afirmar que cambio de sitio?",
            "La intencion de ajustar la temperatura aun no se ha llevado a cabo. Que sabemos del resultado?",
            "The planned experiment has not been executed. Can we claim the result exists?",
            "The launch was scheduled, with no confirmation. Did it happen?"}) {
            assertTrue(q,PlanEvidenceFocus.relevant(q));assertTrue(q,EpistemicPromptFocus.relevant(q));
            assertEquals(PlanEvidenceFocus.instruction(),EpistemicPromptFocus.instruction(q));
        }
    }
    @Test public void ordinaryPlansAndAuthorizedActionsRemainOrdinary(){
        for(String q:new String[]{"Hola, que te gustaria hacer ahora?","Haz un plan para aprender Java.","Ejecuta el plan que te di.","Envia la propuesta de cita que no se ha confirmado.","Si anadimos dos a cinco, cuantos habria?","El proyecto fue ejecutado y verificado. Que aprendimos?","What is a project plan?"})
            assertFalse(q,PlanEvidenceFocus.relevant(q));
    }
    @Test public void actualPromptAddsMethodWithoutSelectingAnAnswer(){
        String q="La idea de mover cuatro objetos no se ha ejecutado. Podemos afirmar que ya cambiaron de sitio?";
        String p=CognitivePrompt.build("",q,new JsonObject(),"","","",Collections.emptyList(),Collections.emptyMap(),new JsonArray(),false,2,8000);
        JsonObject j=AutonomousToolCommand.parseObject(p.substring(p.lastIndexOf('\n')+1));
        assertEquals(q,j.get("USER_INPUT").getAsString());
        assertEquals(PlanEvidenceFocus.instruction(),j.getAsJsonObject("TASK_STATE").get("epistemic_focus").getAsString());
        assertFalse(j.getAsJsonObject("TASK_STATE").has("required_action"));
        assertEquals(0,j.getAsJsonObject("TOOL_CATALOG").size());
    }
}
