package salve.core.voice;

import com.google.gson.JsonParser;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.io.StringReader;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Only shortens speech for the normal chat's known, controller-produced solver appendix.
 * The caller must still deliver the entire original answer to the UI and history.
 */
public final class ChatSpeechProjection {
    private static final String HEADER = "Datos técnicos de verificación:";
    private static final String RESULT = "Resultado verificado para los datos del reto: ";
    private static final String INPUT = "Datos interpretados: ";
    private static final String WARNING = "Comprueba estos datos: el verificador comprueba el cálculo, no que el modelo haya interpretado correctamente tu petición.";
    private static final String EXTRACTION = "Extracción focalizada del modelo: ";
    private static final String REFERENCE = "Datos explícitos de referencia: ";
    private static final String PROVENANCE = "Procedencia de la entrada final: ";
    private static final String DETAILS_IN_CHAT = "Los datos técnicos completos están en el chat.";
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    // Requests to read or inspect exact data get the original audio, even when chat is available.
    private static final Pattern VERBATIM = Pattern.compile(
            "\\b(?:json|codigo|literal|literalmente|exacto|exactamente|completo|completa|completos|completas|"
            + "depuracion|debug|lee|leer|leeme|leelo|leela|leelos|leelas|leas|recita|verbatim|raw|en bruto|"
            + "en voz alta|datos? tecnicos?|todos los datos|todo el texto|sin omitir|sin resumir|palabra por palabra)\\b");

    private static final Pattern DRAWING_DETAILS = Pattern.compile(
            "\\b(?:como|tecnica|fourier|epiciclos|operaciones|informe|registro|diagnostico|trazos|puntos|fuentes|proveedores|referencia)\\b");

    private ChatSpeechProjection() { }

    /** Narration comes only from the controller's bound drawing receipt, never arbitrary reply text. */
    public static String forRecordedDrawing(String full, String request, boolean chatAvailable, String narration) {
        if (chatAvailable && full != null && request != null && !request.trim().isEmpty()
                && narration != null && !narration.trim().isEmpty()
                && !full.contains("```") && !full.contains("~~~")) {
            String normalized = MARKS.matcher(Normalizer.normalize(request, Normalizer.Form.NFD))
                    .replaceAll("").toLowerCase(Locale.ROOT);
            if (!VERBATIM.matcher(normalized).find() && !DRAWING_DETAILS.matcher(normalized).find()) return narration;
        }
        return forChat(full, request, chatAvailable);
    }

    public static String forChat(String text, String request, boolean chatAvailable) {
        if (!chatAvailable || text == null || request == null || request.trim().isEmpty()) return text;
        String normalized = MARKS.matcher(Normalizer.normalize(request, Normalizer.Form.NFD))
                .replaceAll("").toLowerCase(Locale.ROOT);
        if (VERBATIM.matcher(normalized).find() || text.contains("```") || text.contains("~~~")) return text;

        String[] lines = text.split("\\r?\\n", -1);
        for (int i = 2; i + 4 < lines.length; i++) {
            // Require the complete, adjacent block emitted by ToolConversationPresentation.compose.
            // A heading in arbitrary prose, a malformed report or an unverified/no-summary reply
            // must not accidentally hide any instructions.
            if (!HEADER.equals(lines[i]) || !lines[i - 1].trim().isEmpty()
                    || !hasIntroduction(lines, i - 1)
                    || !objectPayload(lines[i + 1], RESULT, false)
                    || !lines[i + 2].startsWith("Estrategia: ")
                    || !lines[i + 2].contains(". Intentos: ")
                    || !objectPayload(lines[i + 3], INPUT, false)
                    || !WARNING.equals(lines[i + 4])) continue;

            List<String> speech = new ArrayList<>();
            for (int j = 0; j < i; j++) speech.add(lines[j]);
            speech.add(DETAILS_IN_CHAT);
            // Keep the strategy, any storage/adaptation warning, and the interpretive caveat.
            speech.add(lines[i + 2]);
            speech.add(lines[i + 4]);

            int j = i + 5;
            // The recovery audit may append a pair of raw numeric projections. Strip both only
            // when the adjacent natural-language provenance survives, so a failed extraction
            // or controller correction can never be made to sound like model success.
            if (j + 3 < lines.length && lines[j].isEmpty()
                    && objectPayload(lines[j + 1], EXTRACTION, true)
                    && objectPayload(lines[j + 2], REFERENCE, false)
                    && lines[j + 3].startsWith(PROVENANCE)
                    && lines[j + 3].length() > PROVENANCE.length()) {
                speech.add(lines[j]);
                j += 3;
            }
            for (; j < lines.length; j++) speech.add(lines[j]);
            return String.join("\n", speech);
        }
        return text;
    }

    private static boolean hasIntroduction(String[] lines, int end) {
        for (int i = 0; i < end; i++) if (!lines[i].trim().isEmpty()) return true;
        return false;
    }

    private static boolean objectPayload(String line, String prefix, boolean allowNull) {
        if (!line.startsWith(prefix)) return false;
        String value = line.substring(prefix.length()).trim();
        if (allowNull && "null".equals(value)) return true;
        if (value.length() > 8192 || !value.startsWith("{") || !value.endsWith("}")) return false;
        try (JsonReader reader = new JsonReader(new StringReader(value))) {
            reader.setStrictness(Strictness.STRICT);
            return JsonParser.parseReader(reader).isJsonObject() && reader.peek() == JsonToken.END_DOCUMENT;
        } catch (IOException | RuntimeException malformed) { return false; }
    }
}
