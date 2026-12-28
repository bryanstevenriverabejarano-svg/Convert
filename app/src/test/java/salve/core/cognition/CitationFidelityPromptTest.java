package salve.core.cognition;

import org.junit.Test;
import static org.junit.Assert.*;

public class CitationFidelityPromptTest {
    private static final String ORIGINAL_MISSING = "Ejercicio ficticio: un registro resume que Ana dijo que tenia un paraguas rojo, pero no conservamos sus palabras exactas. Podemos citarlo entre comillas como si fuera el original? Explica por que.";

    @Test public void actualAndHeldOutCitationQuestionsActivateFidelityCue() {
        for (String q : new String[]{ORIGINAL_MISSING,
                "Solo queda una paráfrasis de la entrevista. ¿Es correcto citarla entre comillas?",
                "Conservamos la transcripción del juicio, palabra por palabra. ¿Podemos citarla literalmente?",
                "Tenemos un resumen de una carta: ¿qué tipo de cita es válida?",
                "¿Cuál es la diferencia entre una cita literal y una paráfrasis?",
                "Encontramos la grabación original del discurso. ¿Podemos transcribirlo como cita textual?"}) {
            assertTrue(q, EpistemicPromptFocus.relevant(q));
            assertTrue(q, EpistemicPromptFocus.instruction(q).contains("original verificable"));
        }
    }

    @Test public void sameNeutralRuleCoversBothAvailableAndAbsentOriginalWithoutCannedNames() {
        String missing = EpistemicPromptFocus.instruction(ORIGINAL_MISSING);
        String available = EpistemicPromptFocus.instruction("Tenemos el texto original de una entrevista. ¿Podemos citarlo?");
        assertEquals(missing, available);
        assertTrue(missing.contains("Si sólo existe una síntesis"));
        assertTrue(missing.contains("Si el texto literal está disponible"));
        assertTrue(missing.contains("concuerda con tu explicación"));
        assertFalse(missing.contains("Ana"));
        assertFalse(missing.contains("paraguas"));
    }

    @Test public void unrelatedCreativeActionAndRealRetrievalAreNotCitationAssessment() {
        for (String q : new String[]{"¿A qué hora es mi cita médica?",
                "Cita las fuentes originales de este informe.",
                "¿Puedes recuperar el original de esta conversación?",
                "Traduce al inglés: ¿Podemos citar este resumen?",
                "Inventa un cuento sobre un resumen original y una cita entre comillas.",
                "¿Qué diferencia hay entre los dos originales?",
                "Escribe un relato cuyo protagonista pregunta ¿podemos citar esto como original?",
                "¿Puedes guardar la cita textual que te envié?"})
            assertFalse(q,EpistemicPromptFocus.relevant(q));
    }

    @Test public void preservesPriorEvidenceFocus() {
        assertTrue(EpistemicPromptFocus.relevant("Dos termómetros dan valores distintos sin calibración. ¿Cuál es la lectura exacta?"));
        assertTrue(EpistemicPromptFocus.relevant("Dos hipótesis incompatibles tienen los mismos datos. ¿Cuál es verdadera?"));
        assertFalse(EpistemicPromptFocus.relevant("¿Quién eres?"));
    }
    @Test public void actualAndNewCaseRemainWholeWithinRealPromptBudgetAndNoNewAuthority() {
        for (String q : new String[]{ORIGINAL_MISSING,
                "Solo disponemos de una síntesis de la reunión. ¿Podemos citar las palabras originales?"}) {
            for (int cap : new int[]{3000,3500,6000}) {
                String built=CognitivePrompt.build("",q,new com.google.gson.JsonObject(),"","","",
                        java.util.Collections.emptyList(),java.util.Collections.emptyMap(),
                        new com.google.gson.JsonArray(),false,2,cap);
                assertTrue(built.length()<=cap);
                com.google.gson.JsonObject data=salve.core.autonomy.AutonomousToolCommand.parseObject(built.substring(built.lastIndexOf('\n')+1));
                assertEquals(q,data.get("USER_INPUT").getAsString());
                com.google.gson.JsonObject task=data.getAsJsonObject("TASK_STATE");
                assertTrue(task.has("epistemic_focus"));
                assertTrue(task.get("epistemic_focus").getAsString().contains("original verificable"));
                assertFalse(task.has("required_action"));
                assertEquals(0,data.getAsJsonObject("TOOL_CATALOG").size());
            }
        }
    }

    @Test public void translationAndStoryRemainExcludedFromEpistemicCitationPrompt() {
        for (String q : new String[]{"Traduce al inglés: ¿Podemos citar este resumen?", ORIGINAL_MISSING}) {
            String context=q.equals(ORIGINAL_MISSING)?"MODO_HISTORIA (activo)":"";
            String built=CognitivePrompt.build("",q,new com.google.gson.JsonObject(),"","",""+context,
                    java.util.Collections.emptyList(),java.util.Collections.emptyMap(),
                    new com.google.gson.JsonArray(),false,2,6000);
            com.google.gson.JsonObject data=salve.core.autonomy.AutonomousToolCommand.parseObject(built.substring(built.lastIndexOf('\n')+1));
            assertFalse(data.getAsJsonObject("TASK_STATE").has("epistemic_focus"));
        }
    }
}