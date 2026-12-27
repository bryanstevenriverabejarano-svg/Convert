package salve.core.cognition;

import org.junit.Test;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import salve.core.conversation.ChatMessage;
import salve.core.conversation.TurnThought;

public class CausalSufficiencyFocusTest {
    private static final String STUDENTS = "Salve, un amigo estudio con musica y saco 9, otro estudio en silencio y saco 6. Podemos concluir que la musica causa mejores notas? Dos frases.";
    private static final String BAKERS = "Dos panaderos probaron harinas distintas y uno vendio mas pan. Hay evidencia suficiente para afirmar que la harina causa mas ventas? Que evidencia te faltaria?";

    @Test public void statedObservationsWithOrWithoutEvidenceWordActivateCausalAssessment() {
        for (String request : new String[]{STUDENTS, BAKERS,
                "Dos plantas crecieron de forma distinta. ¿Basta con eso para afirmar que la luz causa la diferencia?",
                "Dos hospitales aplicaron protocolos distintos y uno tuvo menos reingresos. ¿Hay suficiente evidencia para atribuir la mejora al protocolo?",
                "¿La correlación demuestra causalidad?",
                "Un estudio aleatorio controló el resto de factores. ¿Podemos inferir que el tratamiento produce el efecto?"}) {
            assertTrue(request,EpistemicPromptFocus.causalSufficiency(request));
            assertTrue(request,EpistemicPromptFocus.relevant(request));
        }
    }

    @Test public void ordinaryCausalExplanationOrUnrelatedJudgmentDontReceiveSufficiencyFocus() {
        for (String request : new String[]{"¿Por qué la música puede mejorar la atención?",
                "¿Qué causa la lluvia?", "¿Podemos concluir que los días duran 24 horas?",
                "¿Qué te interesa aprender?", "Cuéntame un relato de panaderos.",
                "¿Cuáles son tus recuerdos?"}) {
            assertFalse(request,EpistemicPromptFocus.causalSufficiency(request));
        }
    }

    @Test public void causalGuidanceSeparatesAssociationAndEvidenceWithoutPrescribingVerdictOrMemory() {
        String guide = EpistemicPromptFocus.instruction(STUDENTS);
        assertTrue(guide.contains("causalidad o sólo asociación"));
        assertTrue(guide.contains("controles o alternativas que faltan si procede"));
        assertTrue(guide.contains("respuesta previa no es prueba"));
        assertTrue(guide.contains("No afirmes memoria persistente sin recibo"));
        assertEquals(guide,EpistemicPromptFocus.instruction(BAKERS));
        for (String subject : new String[]{"música","notas","harina","ventas","9","6","no causa"}) {
            assertFalse(subject,guide.contains(subject));
        }
        String controlled = "En un ensayo aleatorio, ¿podemos concluir que el tratamiento causa la diferencia observada?";
        assertEquals(guide,EpistemicPromptFocus.instruction(controlled));
    }

    private static JsonObject data(String prompt) {
        return salve.core.autonomy.AutonomousToolCommand.parseObject(prompt.substring(prompt.lastIndexOf('\n') + 1));
    }

    @Test public void repeatedWrongPriorAnswerDoesNotDisplaceCausalEvidenceFocus() {
        List<ChatMessage> history = Arrays.asList(
                new ChatMessage(ChatMessage.Role.USER, STUDENTS,1),
                new ChatMessage(ChatMessage.Role.ASSISTANT,"La música mejora las notas necesariamente.",2),
                new ChatMessage(ChatMessage.Role.USER, STUDENTS,3));
        TurnThought thought = TurnThought.observe(STUDENTS, history);
        assertTrue(thought.repeated());
        for (int cap : new int[]{3000,3500,6000}) {
            String built = CognitivePrompt.build("",STUDENTS,new JsonObject(),"Soy Salve.",
                    "Contexto anterior",thought.brief(),history,Collections.emptyMap(),new JsonArray(),false,2,cap);
            assertTrue(built.length() <= cap);
            JsonObject json = data(built);
            JsonObject task = json.getAsJsonObject("TASK_STATE");
            assertEquals(STUDENTS,json.get("USER_INPUT").getAsString());
            assertEquals(EpistemicPromptFocus.instruction(STUDENTS),task.get("epistemic_focus").getAsString());
            assertFalse(task.has("required_action"));
            assertEquals(CognitiveTurn.MAX_INFERENCES,task.get("max_inferences").getAsInt());
            if (cap >= 6000) assertFalse(json.getAsJsonArray("HISTORY").isEmpty());
        }
    }

    @Test public void novelCaseGetsSameMethodWithoutMemoryClaimsOrNewTools() {
        String built = CognitivePrompt.build("",BAKERS,new JsonObject(),"Soy Salve.","","",
                Collections.emptyList(),Collections.emptyMap(),new JsonArray(),false,2,3000);
        JsonObject json = data(built),task=json.getAsJsonObject("TASK_STATE");
        assertEquals(BAKERS,json.get("USER_INPUT").getAsString());
        assertEquals(EpistemicPromptFocus.instruction(BAKERS),task.get("epistemic_focus").getAsString());
        assertFalse(task.has("required_action"));
        assertTrue(json.getAsJsonObject("TOOL_CATALOG").isEmpty());
    }
}
