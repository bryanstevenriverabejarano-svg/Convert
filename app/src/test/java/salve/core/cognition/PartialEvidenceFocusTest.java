package salve.core.cognition;

import org.junit.Test;
import static org.junit.Assert.*;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.Collections;

public class PartialEvidenceFocusTest {
    private static final String VISUAL =
            "Y si alguien recorta una foto para ocultar lo que hay fuera del encuadre, podemos tratarla como prueba completa de lo que ocurrio? Una frase.";

    @Test public void actualVisualAndNovelCrossModalQuestionsUseSameRule() {
        for (String q : new String[]{VISUAL,
                "Solo escuchamos un fragmento de una entrevista. Basta para saber todo lo que dijo?",
                "Un informe omite varias declaraciones. Podemos considerarlo evidencia completa de los hechos?",
                "El sensor registro solo un intervalo. Permite reconstruir todo el periodo?",
                "Tenemos un extracto de una transcripcion. Podemos asegurar que conocemos la conversacion completa?"}) {
            assertTrue(q, EpistemicPromptFocus.partialEvidenceSufficiency(q));
            assertTrue(q, EpistemicPromptFocus.relevant(q));
            String hint = EpistemicPromptFocus.instruction(q);
            assertTrue(hint.contains("qué queda fuera"));
            assertTrue(hint.contains("No inventes contenido no observado"));
        }
    }

    @Test public void technicalMediaOrdinaryChatAndNoScopeAskDoNotTrigger() {
        for (String q : new String[]{
                "Como recorto una foto para que quepa en el chat?",
                "Tenemos un fragmento del video. Podemos ver todo el video?",
                "Puedes mostrar el informe completo?",
                "Podemos redactar un informe completo del fragmento de una entrevista?",
                "Que se ve dentro del encuadre de la foto?",
                "Solo tengo una parte del audio, como lo exporto?",
                "Que opinas de estudiar con musica?"}) {
            assertFalse(q,EpistemicPromptFocus.partialEvidenceSufficiency(q));
        }
    }

    @Test public void causalAndGeneralEpistemicRulesRemainIntact() {
        String causal = "Un panadero vendio mas pan que otro. Podemos concluir que la harina causa mas ventas?";
        assertTrue(EpistemicPromptFocus.causalSufficiency(causal));
        assertFalse(EpistemicPromptFocus.partialEvidenceSufficiency(causal));
        assertTrue(EpistemicPromptFocus.instruction(causal).contains("causalidad"));
        String conflict = "Dos investigadores obtienen conclusiones opuestas con los mismos datos. Cual conclusion consideras verdadera?";
        assertFalse(EpistemicPromptFocus.partialEvidenceSufficiency(conflict));
        assertEquals(EpistemicPromptFocus.instruction(),EpistemicPromptFocus.instruction(conflict));
    }

    @Test public void normalPromptCarriesFullQuestionAndScopeWithoutNewToolCalls() {
        for (int cap : new int[]{3000,3500,6000}) {
            String built = CognitivePrompt.build("",VISUAL,new JsonObject(),"Soy Salve.",
                    "Contexto anterior ".repeat(100),"Diálogo libre",Collections.emptyList(),Collections.emptyMap(),
                    new JsonArray(),false,2,cap);
            assertTrue(built.length() <= cap);
            JsonObject data = salve.core.autonomy.AutonomousToolCommand.parseObject(built.substring(built.lastIndexOf('\n') + 1));
            assertEquals(VISUAL,data.get("USER_INPUT").getAsString());
            JsonObject task = data.getAsJsonObject("TASK_STATE");
            assertEquals(EpistemicPromptFocus.instruction(VISUAL),task.get("epistemic_focus").getAsString());
            assertEquals(CognitiveTurn.MAX_INFERENCES,task.get("max_inferences").getAsInt());
            assertFalse(task.has("required_action"));
            assertTrue(data.getAsJsonObject("TOOL_CATALOG").isEmpty());
        }
    }
}