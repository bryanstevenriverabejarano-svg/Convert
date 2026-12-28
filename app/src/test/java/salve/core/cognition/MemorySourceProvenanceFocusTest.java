package salve.core.cognition;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import salve.core.conversation.ChatMessage;
import static org.junit.Assert.*;

public class MemorySourceProvenanceFocusTest {
    private static final String ACTUAL = "La sensacion tambien puede enganar. Si guardamos una foto original con fecha y una interpretacion posterior del mismo acontecimiento, cual seria tu fuente y como marcarias la otra?";

    @Test public void actualAndIndependentCasesUseProvenanceNotVividness() {
        for (String request : new String[]{ACTUAL,
                "¿Cómo distinguir una grabación original de una explicación escrita días después?",
                "¿Qué fuente sería fiable entre un diario contemporáneo y un relato posterior?",
                "Dos recuerdos tienen distinta intensidad emocional. ¿Cuál es la prueba más fiable?",
                "¿Una memoria muy vívida demuestra que un hecho ocurrió?",
                "Una etiqueta de laboratorio dice 23 grados. Un informe escrito una semana despues dice 26 grados. Que puedes afirmar con seguridad y que falta comprobar? No busques en internet.",
                "No sabemos si ambas mediciones eran de la misma muestra. Puedes corregir tu conclusion anterior separando lo observado de lo supuesto? Una frase por cada caso.",
                "No consta si los registros proceden del mismo instrumento. ¿Qué puedes afirmar y qué falta comprobar?",
                "Si tenemos una fotografía fechada pero alterada y una reconstrucción posterior, ¿cómo verificarías las fuentes?"}) {
            assertTrue(request, EpistemicPromptFocus.memorySourceProvenance(request));
            assertTrue(request, EpistemicPromptFocus.relevant(request));
            String focus = EpistemicPromptFocus.instruction(request);
            assertTrue(focus.contains("vividez, emoción o confianza no prueban exactitud"));
            assertTrue(focus.contains("fecha tampoco garantiza autenticidad"));
            assertTrue(focus.contains("integridad, atribución"));
            assertTrue(focus.contains("Diferencias entre registros no prueban cambios"));
            assertTrue(focus.contains("conserva las unidades declaradas sin completarlas"));
            assertTrue(focus.contains("Reevalúa la conclusión anterior"));
            assertTrue(focus.contains("inferencia e hipótesis"));
            assertTrue(focus.contains("No inventes fuentes ni verificaciones"));
            assertFalse(focus.contains("Neral"));
        }
    }

    @Test public void directOperationsAndOrdinaryConversationAreNotProvenanceQuestions() {
        for (String request : new String[]{
                "Busca en mis recuerdos la foto original con fecha y la interpretación posterior. ¿Cuál era?",
                "Guarda la grabación original y el relato posterior. ¿De acuerdo?",
                "Inventa un relato sobre una memoria vívida. ¿Puedes?",
                "¿Qué recuerdos tienes de ayer?",
                "¿Qué emoción expresa la fotografía?",
                "¿Cómo funciona una cámara?",
                "Traduce: ¿Qué fuente de memoria vívida es fiable?"}) {
            assertFalse(request, EpistemicPromptFocus.memorySourceProvenance(request));
        }
    }

    @Test public void promptKeepsActualQuestionAndNoRequiredAction() {
        String previous = "La intensidad sensorial garantiza que recuerdo algo exacto.";
        for (int cap : new int[]{3000,3500,6000}) {
            String built = CognitivePrompt.build("", ACTUAL, new JsonObject(), "Soy Salve.", "", "",
                    Arrays.asList(new ChatMessage(ChatMessage.Role.USER, "¿Cómo distingues los recuerdos?",1),
                            new ChatMessage(ChatMessage.Role.ASSISTANT,previous,2)),
                    Collections.emptyMap(), new JsonArray(), false, 2, cap);
            JsonObject data = salve.core.autonomy.AutonomousToolCommand.parseObject(built.substring(built.lastIndexOf('\n') + 1));
            JsonObject task = data.getAsJsonObject("TASK_STATE");
            assertEquals(ACTUAL, data.get("USER_INPUT").getAsString());
            assertEquals(EpistemicPromptFocus.instruction(ACTUAL), task.get("epistemic_focus").getAsString());
            assertFalse(task.has("required_action"));
            assertEquals(0, data.getAsJsonObject("TOOL_CATALOG").size());
            assertTrue(built.length() <= cap);
        }
    }
}
