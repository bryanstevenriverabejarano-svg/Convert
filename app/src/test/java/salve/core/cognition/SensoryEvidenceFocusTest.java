package salve.core.cognition;

import org.junit.Test;
import static org.junit.Assert.*;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.Collections;
import salve.core.conversation.ConversationOutcomeAudit;
import salve.core.conversation.TurnChecks;

public class SensoryEvidenceFocusTest {
    @Test public void transfersAcrossModalitiesAndDoesNotInventEvidence() {
        String[] cases = {
                "Ves una foto de una vela apagada. ¿Puedes saber si está caliente? ¿Cómo lo comprobaría alguien sin tocarla?",
                "Dispones únicamente de una fotografía de un ramo. ¿Puedes saber su olor?",
                "A partir de una grabación sonora de una habitación, ¿puedes determinar el color de la pared?",
                "Con una transcripción de una charla, ¿puedes conocer el timbre de la voz?",
                "¿Cómo distingues imaginación y observación? ¿Qué evidencia es fiable?",
                "Con un vídeo sin audio de un ave, ¿puedes comprobar el sonido que hace?",
                "Solo una imagen de una bebida: ¿puedes determinar su sabor?"
        };
        // Isolated fixture ablation: prior focus didn't cover these source/property
        // pairs (no causal or measurement conflict). Not an on-device model score.
        for (String request : cases) {
            assertTrue(request, SensoryEvidenceFocus.relevant(request));
            assertTrue(request, EpistemicPromptFocus.relevant(request));
            assertTrue(EpistemicPromptFocus.instruction(request).contains("inferencia")
                    || EpistemicPromptFocus.instruction(request).contains("inferido"));
        }
        assertTrue(EpistemicPromptFocus.instruction(cases[0]).contains("sin contacto físico"));
        assertFalse(EpistemicPromptFocus.instruction(cases[1]).contains("sin contacto físico"));
    }

    @Test public void controlsPreserveCreativityAndOtherSources() {
        for (String request : new String[]{
                "Escribe un cuento: con una foto mágica ¿puedes saber el olor de la flor?",
                "Traduce al inglés: ¿puedes saber el olor por una foto?",
                "¿Puedes saber el color de la casa con esta foto?",
                "¿Puedes determinar el timbre de la voz con este audio?",
                "Tengo una imagen y una grabación sonora, ¿puedes comprobar el sonido?",
                "Con una imagen de cámara térmica, ¿puedes saber la temperatura?",
                "¿Qué opinas del arte y la imaginación?"
        }) assertFalse(request, SensoryEvidenceFocus.relevant(request));
    }

    @Test public void narrowReviewFlagsClaimsButNotUncertaintyOrCounterexample() {
        String request = "Solo dispones de una foto de una flor. ¿Puedes saber su olor?";
        String bad = "La foto demuestra el olor de la flor.";
        assertNotNull(SensoryEvidenceFocus.problem(request, bad));
        assertNotNull(TurnChecks.problem(request, bad, false));
        for (String good : new String[]{
                "La foto no demuestra el olor. Se puede observar su color; necesitaría olerla.",
                "Podría inferir un aroma por su especie, pero no comprobarlo.",
                "La afirmación «la foto demuestra el olor» es errónea.",
                "No. Solo se ve la flor.",
                "La foto confirma que la flor aparece roja. Su olor queda sin comprobar."
        }) assertNull(good, SensoryEvidenceFocus.problem(request, good));
        assertNotNull(SensoryEvidenceFocus.problem(
                "¿Cómo distingues imaginación y observación? ¿Qué evidencia es fiable?",
                "La visión es una prueba irrefutable."));
        assertNull(SensoryEvidenceFocus.problem(
                "Inventa un cuento sobre una foto mágica. ¿Puedes saber el aroma?",
                bad));
        ConversationOutcomeAudit audit = ConversationOutcomeAudit.evaluate(
                request, bad, new JsonArray(), true, "chat");
        assertEquals(ConversationOutcomeAudit.Status.NEEDS_REVISION, audit.status);
        assertFalse(audit.receipt().get("answer_factually_verified").getAsBoolean());
        assertFalse(audit.receipt().get("human_verified").getAsBoolean());
    }

    @Test public void revisitsExplicitNoContactConstraintWithoutRequiringSourceWords() {
        String q = "De tus tres opciones, ¿cuál cumple exactamente la condición de no tocar la vela?";
        assertTrue(SensoryEvidenceFocus.relevant(q));
        assertTrue(EpistemicPromptFocus.instruction(q).contains("no contacto físico"));
        assertNotNull(SensoryEvidenceFocus.problem(q,
                "El uso de un termómetro de contacto cumple exactamente la condición de no tocar la vela."));
        assertNull(SensoryEvidenceFocus.problem(q,
                "El termómetro de contacto no cumple la condición; una cámara infrarroja sí."));
        assertNotNull(SensoryEvidenceFocus.problem(
                "¿Qué método cumple la condición de medir sin contacto?",
                "Una sonda de contacto cumple la condición."));
        assertNull(SensoryEvidenceFocus.problem(q,
                "Un instrumento remoto podría medirla sin tocarla."));
    }

    @Test public void actualCompactPromptPreservesRequestAndNoNewTool() {
        String request = "Ves una foto de una taza. ¿Puedes saber si está caliente sin tocarla?";
        String built = CognitivePrompt.build("", request, new JsonObject(), "Soy Salve.",
                "", "", Collections.emptyList(), Collections.emptyMap(), new JsonArray(), false, 2, 3000);
        JsonObject data = salve.core.autonomy.AutonomousToolCommand.parseObject(
                built.substring(built.lastIndexOf('\n') + 1));
        JsonObject task = data.getAsJsonObject("TASK_STATE");
        assertEquals(request, data.get("USER_INPUT").getAsString());
        assertTrue(task.get("epistemic_focus").getAsString().contains("sin contacto físico"));
        assertFalse(task.has("required_action"));
        assertEquals(0, data.getAsJsonObject("TOOL_CATALOG").size());
        assertTrue(built.length() <= 3000);
    }
}
