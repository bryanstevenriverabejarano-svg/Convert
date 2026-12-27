package salve.core.cognition;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.Test;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import salve.core.conversation.ChatMessage;
import salve.core.identity.SessionIdentity;
import salve.core.identity.TurnDispatchContext;
import static org.junit.Assert.*;

public class TurnParticipantPromptTest {
    @Test public void tinyPromptRetainsDeclaredGuestAcrossHistoryEvictionAndRepair() {
        SessionIdentity identity = new SessionIdentity();
        identity.onDeclaredName("Nouclau", "Bryan", Collections.emptyList(), 1000, SessionIdentity.DeclaredMedium.DIGITAL_CLAIM);
        TurnDispatchContext participant = TurnDispatchContext.capture(identity, "Bryan", 1001);
        JsonObject state = new JsonObject();
        state.add("TURN_PARTICIPANT", participant.toJson());
        List<ChatMessage> history = new ArrayList<>();
        for (int i = 0; i < 16; i++) history.add(new ChatMessage(ChatMessage.Role.USER, "texto anterior ".repeat(100), i));
        for (boolean repair : new boolean[]{false, true}) {
            String prompt = CognitivePrompt.build("", "Distingue ambos mundos.", state, "modelo propio ".repeat(300),
                    "memoria ".repeat(800), "", history, Collections.emptyMap(), new JsonArray(), repair, 2, 3000);
            assertTrue(prompt.length() <= 3000);
            assertTrue(prompt.contains("\"TURN_PARTICIPANT\":"));
            assertTrue(prompt.contains("\"declared_alias\":\"Nouclau\""));
            assertTrue(prompt.contains("\"declared_medium\":\"DIGITAL_CLAIM\""));
            assertTrue(prompt.contains("no está verificado"));
            assertTrue(prompt.contains("Distingue ambos mundos."));
        }
    }

    @Test public void literalReadingStillHasAddressMetadataButNotOldSelfModelOrHistory() {
        SessionIdentity identity = new SessionIdentity();
        identity.onDeclaredName("Nouclau", "Bryan", Collections.emptyList(), 1000, SessionIdentity.DeclaredMedium.DIGITAL_CLAIM);
        JsonObject state = new JsonObject();
        state.add("TURN_PARTICIPANT", TurnDispatchContext.capture(identity, "Bryan", 1001).toJson());
        String request = "Ejercicio ficticio de comprension lectora: Vera guarda una llave amarilla en una caja roja. De que color es la caja? Responde en una frase.";
        String prompt = CognitivePrompt.build("", request, state, "Identidad vieja que no debe copiarse",
                "", "", Collections.emptyList(), Collections.emptyMap(), new JsonArray(), true, 1, 3500);
        assertTrue(prompt.contains("\"declared_alias\":\"Nouclau\""));
        assertTrue(prompt.contains(request));
        assertFalse(prompt.contains("Identidad vieja que no debe copiarse"));
        assertFalse(prompt.contains("\"SELF_MODEL\":"));
    }

    @Test public void guestReadingEchoRepairPreservesBothLiteralFocusAndControllerParticipant() {
        SessionIdentity identity = new SessionIdentity();
        identity.onDeclaredName("Nouclau", "Bryan", Collections.emptyList(), 1000, SessionIdentity.DeclaredMedium.DIGITAL_CLAIM);
        JsonObject state = new JsonObject();
        state.add("TURN_PARTICIPANT", TurnDispatchContext.capture(identity, "Bryan", 1001).toJson());
        String request = "Ejercicio de comprension: Marina deja un cuaderno verde en una estanteria blanca y una taza azul en una mesa negra. De que color es la estanteria? Responde en una frase.";
        String oldReply = "La caja es roja.";
        String repair = salve.core.conversation.TurnFocus.textExerciseProblem(request, oldReply, Collections.singletonList(oldReply));
        assertEquals(salve.core.conversation.TurnFocus.TEXT_EXERCISE_ECHO_REVIEW, repair);
        List<ChatMessage> earlier = Collections.singletonList(new ChatMessage(ChatMessage.Role.ASSISTANT, oldReply, 2));
        String prompt = CognitivePrompt.build("", request, state, "Identidad vieja", "memoria vieja",
                repair, earlier, Collections.emptyMap(), new JsonArray(), false, 1, 3000);
        JsonObject data = salve.core.autonomy.AutonomousToolCommand.parseObject(prompt.substring(prompt.lastIndexOf('\n') + 1));
        assertEquals(request, data.get("USER_INPUT").getAsString());
        assertEquals(repair, data.getAsJsonObject("TASK_STATE").get("focus_revision").getAsString());
        assertFalse(data.has("SELF_MODEL"));
        assertTrue(data.getAsJsonArray("HISTORY").isEmpty());
        assertFalse(prompt.contains(oldReply));
        assertTrue(prompt.contains("\"declared_alias\":\"Nouclau\""));
        assertTrue(prompt.contains("\"declared_medium\":\"DIGITAL_CLAIM\""));
        assertTrue(prompt.length() <= 3000);
    }
}
