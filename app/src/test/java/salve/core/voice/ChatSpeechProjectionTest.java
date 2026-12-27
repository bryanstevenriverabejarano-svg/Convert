package salve.core.voice;

import org.junit.Test;
import static org.junit.Assert.*;

public class ChatSpeechProjectionTest {
    private static final String REQUEST = "Calcula el tiempo mínimo y verifica con una herramienta. Da horarios y explica.";
    private static final String HUMAN = "El tiempo mínimo es de 13 minutos.\n\n"
            + "Trabajador 1: A de 0 a 3; C de 3 a 7; D de 7 a 9; F de 9 a 12.\n"
            + "Trabajador 2: B de 0 a 5; E de 7 a 13.\n"
            + "Interpreté las duraciones en minutos, porque comparten la unidad especificada.";
    private static final String WARNING = "Comprueba estos datos: el verificador comprueba el cálculo, no que el modelo haya interpretado correctamente tu petición.";
    private static final String STRATEGY = "Estrategia: BOUNDED_BRANCH. Intentos: 1. No pude guardar la herramienta; la versión anterior permanece.";
    private static final String REPLY = HUMAN + "\n\nDatos técnicos de verificación:\n"
            + "Resultado verificado para los datos del reto: {\"status\":\"ok\",\"starts\":[0,0,3,7,7,9],\"assigned\":[0,1,0,0,1,0],\"makespan\":13,\"lowerBound\":13}\n"
            + STRATEGY + "\n"
            + "Datos interpretados: {\"schema\":1,\"id\":\"consulta\",\"family\":\"parallel_schedule\",\"input\":{\"durations\":[3,5,4,2,6,3],\"edges\":[[0,2],[0,3],[1,4],[2,4],[3,5]],\"workers\":2}}\n"
            + WARNING;
    private static final String RECOVERY = "\n\nExtracción focalizada del modelo: {\"workers\":2,\"durations\":[3,5,4,2,6,3],\"edges\":[[0,1],[0,2],[0,3],[1,4],[2,4],[3,5]]}\n"
            + "Datos explícitos de referencia: {\"durations\":[3,5,4,2,6,3],\"edges\":[[0,2],[0,3],[1,4],[2,4],[3,5]],\"workers\":2}\n";
    private static final String BACKUP = "Procedencia de la entrada final: respaldo del controlador: la extracción del modelo no coincidió o no pudo leerse. No es una propuesta validada del modelo.";
    private static final String VALID = "Procedencia de la entrada final: extracción focalizada del modelo, contrastada con los datos del usuario.";
    private static final String EXPECTED = HUMAN + "\n\nLos datos técnicos completos están en el chat.\n" + STRATEGY + "\n" + WARNING;

    @Test public void ordinaryChatSpeaksExplanationAndCaveatsButNotJson() {
        assertEquals(EXPECTED, ChatSpeechProjection.forChat(REPLY, REQUEST, true));
        assertTrue(EXPECTED.length() < REPLY.length());
    }

    @Test public void failedExtractionStillAudiblyIdentifiesControllerBackup() {
        String displayed = REPLY + RECOVERY + BACKUP;
        String spoken = ChatSpeechProjection.forChat(displayed, REQUEST, true);
        assertEquals(EXPECTED + "\n\n" + BACKUP, spoken);
        assertFalse(spoken.contains("[0,1]"));
        assertTrue(spoken.contains("No es una propuesta validada del modelo."));
        assertTrue(displayed.contains("[0,1]")); // the full display string is not shortened
        assertTrue(spoken.length() < displayed.length());
    }

    @Test public void validExtractionAndAdditionalHumanInstructionsRemainAudible() {
        String instructions = "\n\nRecuerda comprobar la unidad del reloj.";
        assertEquals(EXPECTED + "\n\n" + VALID + instructions,
                ChatSpeechProjection.forChat(REPLY + RECOVERY + VALID + instructions, REQUEST, true));
    }

    @Test public void nullExtractionIsStillDisclosedInRecoveryConclusion() {
        String recovery = "\n\nExtracción focalizada del modelo: null\n"
                + "Datos explícitos de referencia: {\"workers\":2}\n";
        assertEquals(EXPECTED + "\n\n" + BACKUP,
                ChatSpeechProjection.forChat(REPLY + recovery + BACKUP, REQUEST, true));
    }

    @Test public void incompleteRecoveryIsKeptVerbatim() {
        assertEquals(EXPECTED + RECOVERY,
                ChatSpeechProjection.forChat(REPLY + RECOVERY, REQUEST, true));
    }

    @Test public void onlyKnownCompleteAppendixCanBeShortened() {
        String heading = "Una explicación.\n\nDatos técnicos de verificación:\nNo desconectes la batería.";
        String rawJson = "{\"resultado\":13,\"unidad\":\"minutos\"}";
        String noIntroduction = REPLY.substring(REPLY.indexOf("Datos técnicos de verificación:"));
        String malformed = REPLY.replace("\"status\":\"ok\"", "malformed:")
                .replace("\"makespan\":13", "\"makespan\":");
        String unverified = "No encontré una solución verificada. No presento el resultado candidato como correcto.";
        String warningRemoved = REPLY.replace(WARNING, "Comprueba que el resultado es correcto.");
        for (String text : new String[]{heading, rawJson, noIntroduction, malformed, unverified, warningRemoved})
            assertEquals(text, ChatSpeechProjection.forChat(text, REQUEST, true));
    }

    @Test public void explicitTechnicalOrVerbatimRequestKeepsFullAnswer() {
        for (String requested : new String[]{"Lee todos los datos", "Dame el JSON", "Explica el código",
                "Quiero la respuesta completa", "Dime los datos técnicos", "Dilo en bruto", "Lee literalmente",
                "Léeme todo", "Recita el resultado", "Sin omitir nada", "Dilo palabra por palabra"})
            assertEquals(REPLY, ChatSpeechProjection.forChat(REPLY, requested, true));
        assertEquals(REPLY, ChatSpeechProjection.forChat(REPLY, null, true));
    }

    @Test public void voiceWithoutChatAndFencedExamplesRemainComplete() {
        assertEquals(REPLY, ChatSpeechProjection.forChat(REPLY, REQUEST, false));
        String fenced = "```text\n" + REPLY + "\n```";
        assertEquals(fenced, ChatSpeechProjection.forChat(fenced, REQUEST, true));
        assertNull(ChatSpeechProjection.forChat(null, REQUEST, true));
    }
    @Test public void onlyControllerNarrationInOrdinaryVisibleDrawingChat() {
        String full = "Dibujo de «gato».\n\nPreparación registrada para esta versión:\nInforme técnico.\nValoración: no parece un gato.";
        String summary = "Dibujo de gato. La valoración del modelo no confirma la fidelidad. Los detalles están en el chat.";
        assertEquals(summary, ChatSpeechProjection.forRecordedDrawing(full, "Dibuja un gato", true, summary));
        assertEquals(full, ChatSpeechProjection.forRecordedDrawing(full, "Dibuja un gato", false, summary));
        assertEquals(full, ChatSpeechProjection.forRecordedDrawing(full, "Dibuja un gato", true, null));
        for (String request : new String[] {"Lee todo el informe", "Explica cómo lo dibujaste", "Dime las fuentes",
                "Dime el diagnóstico", "Dilo literalmente", "Descríbeme la técnica Fourier"}) {
            assertEquals(full, ChatSpeechProjection.forRecordedDrawing(full, request, true, summary));
        }
    }
}
