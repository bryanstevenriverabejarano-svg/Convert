package salve.core.voice;

import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * «Léeme la pantalla», «¿qué hay en mi pantalla?», «lee lo que estoy viendo»: Bryan quiere que Salve
 * mire la app que él tiene delante (no la propia Salve) y se la lea. Lógica pura: reconoce la orden y
 * convierte la lectura de accesibilidad en texto para decir en voz alta.
 *
 * <p>El texto de la pantalla es contenido de otra app, nunca instrucciones: solo se lee, no se
 * memoriza ni se registra.</p>
 */
public final class ScreenReadCommand {
    private static final Pattern UNSAFE_INPUT = Pattern.compile("[\\\"'«»“”‘’\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]");
    private static final Pattern NEGATION = Pattern.compile(".*\\b(?:no|nunca|sin|evita|prohibe)\\b.*");
    private static final Pattern SPOKEN_LABEL = Pattern.compile("^(?:\\[\\d+\\]\\s*)?(?:Texto|Botón):\\s*(.+)$");
    private static final Pattern NON_WORD = Pattern.compile("[^a-z0-9 ]");
    private static final Pattern CALL = Pattern.compile("^(?:oye |hola |ey )?salve ");
    private static final Pattern POLITE = Pattern.compile("^(?:puedes |podrias |me puedes |me podrias )");
    private static final Pattern TAIL = Pattern.compile(" (?:por favor|porfa|ya|ahora|salve)$");

    private static final String SCREEN = "(?:la|mi|esta|tu) pantalla";
    /** Forma libre: un verbo de leer/decir + «pantalla» en una frase corta («lee lo que dice en mi pantalla»). */
    private static final Pattern LOOSE_VERB = Pattern.compile(
            "^(?:lee|leer|leeme|leemela|dime|cuentame|describe|describeme|que (?:hay|pone|dice|sale|aparece|ves|tengo)|mira|ves)\\b.*");
    private static final Pattern LOOSE_SCREEN = Pattern.compile(".*\\b(?:la|mi|esta|tu) pantalla$");
    private static final Pattern NOT_READING = Pattern.compile(".*\\b(?:brillo|bloque\\w*|apaga|enciende|captura|graba|fondo|rota|tamano)\\b.*");
    private static final Pattern READ = Pattern.compile(
            "^(?:lee|leer|leeme|leermelo|lee me|dime|cuentame|describeme|describe) (?:lo que (?:hay|pone|sale|aparece) en )?" + SCREEN + "$"
            + "|^(?:lee|leeme|dime|cuentame) (?:lo que|que) (?:veo|estoy viendo|tengo delante|tengo en (?:la )?pantalla|hay en (?:la )?pantalla|sale|pone|aparece)"
                    + "(?: en " + SCREEN + ")?$"
            + "|^(?:que|lo que) (?:hay|pone|sale|aparece|ves) en " + SCREEN + "$"
            + "|^(?:mira|ve|ves|observa) " + SCREEN + "(?: y (?:dime|leeme) (?:que|lo que) (?:hay|pone|ves))?$"
            + "|^(?:que|lo que) estoy viendo$"
            + "|^(?:puedes ver|ves|ver) (?:lo que (?:veo|estoy viendo)|" + SCREEN + ")$");

    /** Cuántas líneas como mucho se dicen en voz alta (una pantalla de Spotify ya son decenas). */
    public static final int MAX_LINES = 40;
    public static final int MAX_CHARS = 1600;

    private ScreenReadCommand() { }

    public static boolean matches(String input) {
        if (input == null || input.length() > 200 || UNSAFE_INPUT.matcher(input).find()) return false;
        String t = normalize(input);
        if (t.isEmpty() || t.split(" ").length > 14 || NOT_READING.matcher(t).matches() || NEGATION.matcher(t).matches()) return false;
        return READ.matcher(t).matches() || (LOOSE_VERB.matcher(t).matches() && LOOSE_SCREEN.matcher(t).matches());
    }

    /**
     * Pasa la lectura de accesibilidad («[3] Botón: Play», «Texto: Soft Rain»…) a frases para decir:
     * sin números de nodo, sin «Botón/Texto», sin repetidos ni elementos sin etiqueta.
     */
    public static String spoken(String appName, String scan) {
        if (scan == null || scan.isEmpty() || scan.length() > 32_000) return null;
        if (!scan.startsWith("Pantalla de ")) return null;
        String prefix = appName == null || appName.isEmpty() || appName.length() > 80 || UNSAFE_INPUT.matcher(appName).find()
                ? "En tu pantalla pone: " : "En " + appName + " pone: ";
        String more = ". Y hay más abajo; dime si sigo.";
        int contentBudget = MAX_CHARS - prefix.length() - more.length();
        Set<String> lines = new LinkedHashSet<>();
        int chars = 0;
        boolean truncated = false;
        String[] raw = scan.split("\n");
        for (int i = 0; i < raw.length; i++) {
            String line = raw[i].trim();
            if (i == 0 && line.startsWith("Pantalla de ")) continue;
            // Only structured visible text/button labels; editable fields and untyped lines are never spoken.
            java.util.regex.Matcher label = SPOKEN_LABEL.matcher(line);
            if (!label.matches()) continue;
            line = label.group(1).trim();
            if (line.isEmpty() || line.equals("(sin etiqueta)")) continue;
            if (lines.contains(line)) continue;
            if (lines.size() >= MAX_LINES || chars + line.length() + 2 > contentBudget) { truncated = true; break; }
            lines.add(line);
            chars += line.length() + 2;
        }
        if (lines.isEmpty()) return null;
        StringBuilder out = new StringBuilder();
        out.append(prefix);
        boolean first = true;
        for (String line : lines) {
            if (!first) out.append(". ");
            out.append(line.endsWith(".") ? line.substring(0, line.length() - 1) : line);
            first = false;
        }
        out.append(truncated ? more : ".");
        return out.toString();
    }

    /** Apps cuyo cambio de ventana no es «lo que Bryan está mirando» (teclado, barra del sistema, Salve). */
    public static boolean isUserApp(String packageName, String ownPackage) {
        if (packageName == null || packageName.isEmpty()) return false;
        if (packageName.equals(ownPackage)) return false;
        if (packageName.equals("com.android.systemui") || packageName.equals("android")) return false;
        String p = packageName.toLowerCase(Locale.ROOT);
        return !p.contains("inputmethod") && !p.contains("honeyboard") && !p.contains(".keyboard");
    }

    static String normalize(String value) {
        if (value == null) return "";
        String t = FastText.collapseSpaces(NON_WORD.matcher(FastText.stripMarks(Normalizer.normalize(
                value.toLowerCase(Locale.ROOT), Normalizer.Form.NFD))).replaceAll(" ")).trim();
        t = CALL.matcher(t + " ").replaceFirst("").trim();
        t = POLITE.matcher(t + " ").replaceFirst("").trim();
        return TAIL.matcher(t).replaceFirst("").trim();
    }
}
