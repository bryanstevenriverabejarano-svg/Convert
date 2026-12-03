package salve.core.schema;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * Cuándo y cómo razona con esquemas: la herramienta cognition.abstract se ofrece solo cuando el
 * mensaje lo pide (un porqué, una metáfora, un concepto abstracto), y las frases directas
 * («descompón el concepto de libertad», «¿qué conceptos has abstraído?») se responden sin modelo.
 */
public final class Abstraction {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[«»\"“”]");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("^[,.;:\\s]+");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("[\\s.]+$");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile("[^\\p{L}]");
    private static final java.util.regex.Pattern REGEX_5 = java.util.regex.Pattern.compile("^(?:el |la |los |las |un |una )");
    private static final java.util.regex.Pattern REGEX_6 = java.util.regex.Pattern.compile(".*\\b(foto|escena|imagen|documento|texto)\\b.*");
    private static final java.util.regex.Pattern REGEX_7 = java.util.regex.Pattern.compile(".*\\b(que|cuales) (conceptos|esquemas) (has abstraido|has anclado|conoces|tienes|entiendes)\\b.*");
    private static final java.util.regex.Pattern REGEX_8 = java.util.regex.Pattern.compile("(tus|mis) (conceptos|esquemas)( abstraidos| anclados)?");

    // Expresiones fijas compiladas una sola vez (antes se recompilaban en cada llamada).
    private static final java.util.regex.Pattern CUT_PATTERN =
            java.util.regex.Pattern.compile("(?iu)\\s*(?:[.;!?]+\\s+|,?\\s+y\\s+(?=¿|(?:por qu|qu[eé]\\s|c[oó]mo\\s|cu[aá]l|d[oó]nde|" + "explica|dime|cu[eé]ntame|tambi[eé]n|luego|despu[eé]s|ahora|descomp|abstrae|desmonta)))");

    private Abstraction() { }

    public static final String TOOL = "cognition.abstract";

    /** Corta: el catálogo de herramientas entero cabe en 500 caracteres. */
    public static String toolDescription() {
        return "{concepto:string}: lo descompones en esquemas (soporte, camino, frontera…) y sus consecuencias, para razonar por analogía";
    }

    private static final Pattern WHY = Pattern.compile(
            "\\b(por que|que significa|que quiere decir|como se entiende|metafora|analogia|en el fondo|como funciona|que es (?:la|el|una|un) )");

    /** Se ofrece con un porqué, una metáfora o cuando el texto ya delata un esquema. */
    public static boolean offered(String input) {
        String t = ImageSchemas.normalize(input);
        return t.length() >= 8 && (WHY.matcher(t + " ").find() || !ImageSchemas.detect(t).isEmpty());
    }

    private static final Pattern DECOMPOSE = Pattern.compile(
            "^(?:salve )?(?:descompon|descomponme|abstrae|abstraeme|desmonta|analiza)(?: el concepto de| la idea de| el concepto| la idea)? (.{3,50})$");

    /**
     * Cuando pide dos cosas a la vez («descompón el concepto de libertad y ¿por qué decimos que
     * alguien está hundido?»): {concepto, el resto tal cual lo escribió}. null si no empieza
     * pidiendo descomponer. El resto puede estar vacío.
     */
    public static String[] decomposeAndRest(String input) {
        if (input == null) return null;
        String clean = FastText.collapseSpaces(REGEX_1.matcher(input).replaceAll(" ")).trim();
        Matcher cut = CUT_PATTERN.matcher(clean);
        String first = clean, rest = "";
        if (cut.find() && cut.start() > 0) { first = clean.substring(0, cut.start()); rest = clean.substring(cut.end()).trim(); }
        String concept = decomposeRequest(first);
        if (concept == null) return null;
        rest = REGEX_3.matcher(REGEX_2.matcher(rest).replaceFirst("")).replaceFirst("").trim();
        if (REGEX_4.matcher(rest).replaceAll("").length() < 3) rest = "";
        return new String[]{concept, rest};
    }

    /** «Descompón el concepto de libertad» → «libertad»; null si no es eso. */
    public static String decomposeRequest(String input) {
        Matcher m = DECOMPOSE.matcher(ImageSchemas.normalize(input));
        if (!m.find()) return null;
        String c = REGEX_5.matcher(m.group(1)).replaceFirst("").trim();
        return c.isEmpty() || REGEX_6.matcher(c).matches() ? null : c;
    }

    /** «¿Qué conceptos has abstraído?», «tus esquemas», «¿qué esquemas conoces?» */
    public static boolean asksForList(String input) {
        String t = ImageSchemas.normalize(input);
        return REGEX_7.matcher(t).matches()
                || REGEX_8.matcher(t).matches();
    }

    /** Cómo lo entiende, en palabras normales, sin nombres técnicos. */
    public static String explain(ConceptStore.Concept c) {
        StringBuilder b = new StringBuilder("Así entiendo «").append(c.name).append("» por dentro:");
        for (SceneSchemas.Instance i : c.instances()) {
            List<String> inf = i.schema.infer(i.a, i.b);
            b.append("\n• Como ").append(i.schema.gloss).append(": ").append(inf.get(0)).append('.');
            for (int k = 1; k < inf.size(); k++) b.append(' ').append(capital(inf.get(k))).append('.');
        }
        if (!c.words.isEmpty()) b.append("\nLo mismo vale para: ").append(String.join(", ", c.words)).append('.');
        return b.toString();
    }

    /** Lista para Bryan. */
    public static String list(List<ConceptStore.Concept> all, List<String> pending) {
        if (all.isEmpty()) return "Todavía no he anclado ningún concepto." + (pending.isEmpty() ? "" : " Tengo pendientes para mi sueño: "
                + String.join(", ", pending) + ".") + " Pídeme «descompón el concepto de …» y lo hago ahora.";
        StringBuilder b = new StringBuilder("He anclado ").append(all.size()).append(all.size() == 1 ? " concepto: " : " conceptos: ");
        List<String> items = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0 && items.size() < 15; i--) {
            ConceptStore.Concept c = all.get(i);
            List<String> labels = new ArrayList<>();
            for (SceneSchemas.Instance x : c.instances()) labels.add(x.schema.label);
            items.add(c.name + " (" + String.join(", ", labels) + ")");
        }
        b.append(String.join("; ", items)).append('.');
        if (!pending.isEmpty()) b.append(" Pendientes para mi sueño: ").append(String.join(", ", pending)).append('.');
        return b.toString();
    }

    private static String capital(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }
}
