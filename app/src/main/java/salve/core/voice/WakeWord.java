package salve.core.voice;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * Detecta que Bryan llama a Salve por su nombre al empezar a hablar: «Salve», «oye Salve»,
 * «hola Salve, ¿qué tiempo hace?». Lo que dice detrás del nombre es su primera petición.
 *
 * <p>Solo cuenta al principio de la frase: «Dios te salve» o «me salvé por poco» no la despiertan.</p>
 */
public final class WakeWord {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("^(?:oye|hola|hey|ey|eh|vale|venga|buenas)\\s+");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("[¿?¡!.,]");

    private WakeWord() { }

    private static final Pattern CALL = Pattern.compile(
            "^(?:(?:oye|hola|hey|ey|eh|vale|venga|buenas)\\s+)?salve\\b[\\s,.:;!-]*(.*)$");

    /** El resultado de escuchar una frase. */
    public static final class Hit {
        /** Lo que dijo después de «Salve» (vacío si solo la llamó). */
        public final String request;
        Hit(String request) { this.request = request; }
    }

    /** null si la frase no empieza llamándola. */
    public static Hit detect(String heard) {
        if (heard == null || heard.length() > 400 || heard.codePoints().anyMatch(Character::isISOControl)) return null;
        String plain = FastText.stripMarks(Normalizer.normalize(heard.toLowerCase(Locale.ROOT), Normalizer.Form.NFD));
        if (!REGEX_1.matcher(heard.toLowerCase(Locale.ROOT).trim()).replaceFirst("").startsWith("salve")
                && REGEX_1.matcher(plain.trim()).replaceFirst("").startsWith("salve")) {
            return null; // «salvé» con tilde es otra palabra
        }
        Matcher m = CALL.matcher(FastText.collapseSpaces(plain.trim()));
        if (!m.matches()) return null;
        // Se devuelve el resto en su forma original (con tildes), recortando lo mismo que se reconoció.
        String original = FastText.collapseSpaces(heard.trim());
        // Accent folding may change UTF-16 length (decomposed text). Never cut a
        // different command by using offsets from a differently sized string.
        if (original.length() != FastText.collapseSpaces(plain.trim()).length()) return null;
        int cut = original.length() - m.group(1).length();
        String rest = cut >= 0 && cut <= original.length() ? original.substring(cut).trim() : m.group(1).trim();
        return new Hit(rest);
    }

    private static String plain(String input) {
        return FastText.foldWords(input, REGEX_2);
    }

    /** «Escúchame siempre», «activa la palabra Salve», «quiero llamarte por tu nombre». */
    public static boolean asksToEnable(String input) {
        if (input == null || input.contains("?") || input.contains("¿")
                || input.codePoints().anyMatch(Character::isISOControl)) return false;
        String t = plain(input);
        return t.length() < 120 && t.matches("(?:salve )?(?:activa|enciende|pon|quiero) (?:la )?(?:palabra (?:de activacion|salve)|escucha (?:continua|permanente)"
                + "|modo escucha|que me escuches siempre)|(?:salve )?escuchame siempre|(?:salve )?quiero (?:llamarte|despertarte) (?:por tu nombre|diciendo salve)");
    }

    /** «Deja de escuchar tu nombre», «desactiva la palabra Salve». */
    public static boolean asksToDisable(String input) {
        String t = plain(input);
        return t.length() < 120 && t.matches("(?:salve )?(?:desactiva|apaga|quita) (?:la )?(?:palabra (?:de activacion|salve)|escucha (?:continua|permanente)|modo escucha)"
                + "|(?:salve )?(?:deja de|no) escuchar? (?:tu nombre|siempre)|(?:salve )?no me escuches siempre");
    }
}
