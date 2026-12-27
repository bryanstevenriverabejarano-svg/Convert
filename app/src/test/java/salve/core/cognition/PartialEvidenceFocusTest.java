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

    @Test public void boundedObservationCannotEstablishUniversalAbsence() {
        for (String q : new String[]{
                "Si una fotografia muestra solo la mitad de una caja cerrada, puedes afirmar que dentro no hay nada? Explica la diferencia entre lo visible y lo desconocido en una frase.",
                "Escucho solo diez segundos de una conversacion y no oigo que alguien confirme una cita. Puedo afirmar que nunca la confirmaron? Una frase.",
                "El sensor registro solo 5 minutos. Podemos concluir que jamas hubo cambios?"}) {
            assertTrue(q, EpistemicPromptFocus.partialEvidenceSufficiency(q));
            assertTrue(q, EpistemicPromptFocus.relevant(q));
            assertTrue(EpistemicPromptFocus.instruction(q).contains("No observar algo en una parte"));
        }
        assertFalse(EpistemicPromptFocus.partialEvidenceSufficiency("Escucho la conversacion completa. Puedo afirmar que nunca la confirmaron?"));
        assertFalse(EpistemicPromptFocus.partialEvidenceSufficiency("Escucho solo diez segundos de una conversacion. Como recorto el audio?"));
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
            for (String request : new String[]{VISUAL, "Escucho solo diez segundos de una conversacion y no oigo que alguien confirme una cita. Puedo afirmar que nunca la confirmaron? Una frase."}) {
            String built = CognitivePrompt.build("",request,new JsonObject(),"Soy Salve.",
                    "Contexto anterior ".repeat(100),"Diálogo libre",Collections.emptyList(),Collections.emptyMap(),
                    new JsonArray(),false,2,cap);
            assertTrue(built.length() <= cap);
            JsonObject data = salve.core.autonomy.AutonomousToolCommand.parseObject(built.substring(built.lastIndexOf('\n') + 1));
            assertEquals(request,data.get("USER_INPUT").getAsString());
            JsonObject task = data.getAsJsonObject("TASK_STATE");
            assertEquals(EpistemicPromptFocus.instruction(request),task.get("epistemic_focus").getAsString());
            assertEquals(CognitiveTurn.MAX_INFERENCES,task.get("max_inferences").getAsInt());
            assertFalse(task.has("required_action"));
            assertTrue(data.getAsJsonObject("TOOL_CATALOG").isEmpty());
            }
        }
    }
}