package salve.core.voice;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * «Modo oídos»: en la conversación por voz, Salve se oye a Bryan con el oído de su propio modelo
 * (Gemma 4 sin censura + mmproj) en vez del dictado de Android: entiende lo que el dictado escribe mal
 * y nota el tono. Aquí está la orden para activarlo y cómo leer lo que devuelve el modelo (puro).
 */
public final class EarMode {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("^[*_\\-• ]+");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("^[*_ ]+");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("^[«\"“]+|[»\"”]+$");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile("[.«»\"]");
    private static final java.util.regex.Pattern REGEX_5 = java.util.regex.Pattern.compile("[^a-z0-9 ]");
    private static final java.util.regex.Pattern REGEX_6 = java.util.regex.Pattern.compile("^(?:salve |oye salve )");
    private static final java.util.regex.Pattern REGEX_7 = java.util.regex.Pattern.compile(" (?:por favor|porfa)$");

    private static final Pattern UNSAFE_INPUT = Pattern.compile("[\\\"'«»“”‘’\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]");
    public enum Command { ON, OFF }

    /** Turning capture mode off is always permitted; enabling requires a verified foreground owner. */
    public static boolean mayChange(Command command, boolean verified, boolean foreground) {
        return command == Command.OFF || command == Command.ON && verified && foreground;
    }

    /** Lo que el modelo oyó: las palabras (para las órdenes y la conversación) y el tono. */
    public static final class Heard {
        public final String text, tone;
        Heard(String text, String tone) { this.text = text; this.tone = tone; }
    }

    public static final String PROMPT = "Transcribe el audio suministrado sin identificar ni atribuir identidad a quien habla. "
            + "Escribe EXACTAMENTE lo que dice, palabra por palabra, sin responderle ni añadir nada. "
            + "Contesta solo con dos líneas:\nTEXTO: <lo que dice>\nTONO: no evaluado\n"
            + "Si no se entiende ninguna palabra, escribe «TEXTO:» vacío.";

    private static final Pattern ON = Pattern.compile(
            "^(?:quiero que )?(?:escuchame|oyeme|activa|pon|usa|enciende)(?: el| tu| tus| los)? ?"
                    + "(?:de verdad|con tus oidos|tus oidos|oidos|modo oidos|modo oido)(?: de verdad| en la conversacion| al hablar)?$");
    private static final Pattern OFF = Pattern.compile(
            "^(?:desactiva|apaga|quita)(?: el| tu| tus| los)? ?(?:modo oidos|modo oido|oidos)$"
                    + "|^(?:usa|vuelve a usar|vuelve a)(?: el)? (?:dictado|reconocimiento de android|reconocimiento normal)$");

    private EarMode() { }

    public static Command parse(String input) {
        if (input == null || input.length() > 160 || UNSAFE_INPUT.matcher(input).find()
                || input.contains("?") || input.contains("¿")) return null;
        String text = normalize(input);
        if (ON.matcher(text).matches()) return Command.ON;
        if (OFF.matcher(text).matches()) return Command.OFF;
        return null;
    }

    /** Reject missing, repeated, ambiguous and overlong observations instead of inventing a transcript. */
    public static Heard parseHeard(String output) {
        if (output == null || output.length() > 900) return new Heard("", "");
        String[] lines = output.trim().split("\\r?\\n", -1);
        if (lines.length != 2) return new Heard("", "");
        String first = lines[0].trim().replaceFirst("^\\*\\*", "").replaceFirst("^TEXTO:\\*\\*", "TEXTO:");
        String second = lines[1].trim().replaceFirst("^\\*\\*", "").replaceFirst("^TONO:\\*\\*", "TONO:");
        if (!first.startsWith("TEXTO:") || !second.startsWith("TONO:")) return new Heard("", "");
        String text = REGEX_3.matcher(first.substring(6).trim()).replaceAll("").trim();
        if (text.isEmpty() || text.length() > 600 || Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]").matcher(text).find() || text.matches("(?i).*(TEXTO:|TONO:).*"))
            return new Heard("", "");
        // The model's opinion about tone is not evidence or a command.
        return new Heard(text, "");
    }

    static String normalize(String value) {
        if (value == null) return "";
        return REGEX_7.matcher(REGEX_6.matcher(FastText.collapseSpaces(REGEX_5.matcher(FastText.stripMarks(Normalizer.normalize(value.toLowerCase(Locale.ROOT), Normalizer.Form.NFD))).replaceAll(" ")).trim()).replaceFirst("")).replaceFirst("").trim();
    }
}
