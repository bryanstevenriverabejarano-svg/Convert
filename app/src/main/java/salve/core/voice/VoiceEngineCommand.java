package salve.core.voice;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * «Usa tu voz nueva», «pon una voz más femenina» → la voz neuronal de Salve; «usa la voz de
 * Android», «vuelve a tu voz de antes» → la de siempre. Lógica pura para pruebas JVM.
 */
public final class VoiceEngineCommand {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[^a-z0-9 ]");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("^(?:salve |oye salve )");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("^(?:puedes |podrias )");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile("\\b(?:tu|una|la|el|mi|esa|esta)\\b ?");
    private static final java.util.regex.Pattern REGEX_5 = java.util.regex.Pattern.compile(" (?:por favor|porfa)$");

    public enum Target { NEURAL, ANDROID }

    private static final Pattern VERB = Pattern.compile(
            "^(?:quiero que |a partir de ahora )?(?:us[ae]\\w*|pon\\w*|activ\\w*|cambi\\w*|desc\\w{0,3}g[ae]\\w*|instal\\w*|habla\\w*|vuelv\\w*|volver|quit\\w*|desactiv\\w*|apag\\w*|deshabilit\\w*)\\b.*");
    private static final Pattern NEURAL = Pattern.compile(
            "\\bvoz (?:nueva|neuronal|natural|mas natural|humana|mas humana|de mujer|femenina|mas femenina|realista|mejor)\\b");
    private static final Pattern ANDROID = Pattern.compile(
            "\\bvoz (?:de android|de google|de antes|antigua|vieja|de siempre|normal|del sistema|robotica)\\b");
    private static final Pattern REMOVE = Pattern.compile("^(?:quit\\w*|desactiv\\w*)\\b");

    private VoiceEngineCommand() { }

    public static Target parse(String input) {
        if (input == null || input.indexOf('"') >= 0 || input.contains("«") || input.contains("»")
                || input.contains("“") || input.contains("”") || input.contains("‘") || input.contains("’")
                || input.indexOf(39) >= 0
                || input.codePoints().anyMatch(c -> Character.isISOControl(c)
                    || Character.getType(c) == Character.FORMAT
                    || Character.getType(c) == Character.LINE_SEPARATOR
                    || Character.getType(c) == Character.PARAGRAPH_SEPARATOR)
                || input.contains("?") || input.contains("¿")) return null;
        String text = normalize(input);
        if (text.isEmpty() || text.split(" ").length > 14 || !VERB.matcher(text).matches()) return null;
        boolean neural = NEURAL.matcher(text).find(), android = ANDROID.matcher(text).find();
        if (neural && android) return null;
        // «quita la voz nueva» = volver a la de Android.
        if (neural && (REMOVE.matcher(text).find() || text.startsWith("apaga ") || text.startsWith("deshabilita "))) return Target.ANDROID;
        if (neural == android) return null;
        return neural ? Target.NEURAL : Target.ANDROID;
    }

    static String normalize(String value) {
        if (value == null) return "";
        return REGEX_5.matcher(FastText.collapseSpaces(REGEX_4.matcher(REGEX_3.matcher(REGEX_2.matcher(FastText.collapseSpaces(REGEX_1.matcher(FastText.stripMarks(Normalizer.normalize(value.toLowerCase(Locale.ROOT), Normalizer.Form.NFD))).replaceAll(" ")).trim()).replaceFirst("")).replaceFirst("")).replaceAll(""))).replaceFirst("").trim();
    }
}
