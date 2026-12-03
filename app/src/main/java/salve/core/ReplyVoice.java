package salve.core;

import java.util.regex.Pattern;

/**
 * Retoques de la voz de Salve en lo que dice a Bryan. El modelo pequeño a veces confunde los
 * papeles y le llama por el nombre de ella («Con gusto, Salve.»): Salve nunca se habla a sí misma.
 */
public final class ReplyVoice {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[^a-z0-9ñ]");

    // Expresiones fijas compiladas una sola vez (antes se recompilaban en cada llamada).
    private static final java.util.regex.Pattern DRAW_TAG_PATTERN =
            java.util.regex.Pattern.compile("\\[\\[salve_draw:([^\\]]*)\\]\\]");

    private ReplyVoice() { }

    /** «Con gusto, Salve.» · «Claro Salve,» · «Hola, Salve!» al empezar (tras saludo o asentimiento). */
    private static final Pattern OPENING = Pattern.compile(
            "^(\\s*(?:\\[\\[[^\\]]*\\]\\]\\s*)*)"                              // marcas de dibujo delante
            + "((?:con gusto|claro|vale|de acuerdo|perfecto|genial|gracias|muchas gracias|hola|buenas|"
            + "buenos d[ií]as|buenas tardes|buenas noches|por supuesto|entendido|listo|venga|s[ií]))"
            + "\\s*,?\\s+salve\\s*([.,;:!?¡]?)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** «…, Salve.» al final de una frase dirigida a Bryan. */
    private static final Pattern CLOSING = Pattern.compile(",\\s*salve\\s*([.!?]+)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** Quita el vocativo «Salve» dirigido a Bryan; no toca «Salve» como sujeto («Salve dibujó…»). */
    public static String withoutSelfVocative(String text) {
        if (text == null || text.isEmpty()) return text;
        String out = OPENING.matcher(text).replaceFirst("$1$2$3");
        out = CLOSING.matcher(out).replaceAll("$1");
        return out;
    }

    /** ¿La marca de dibujo ([[salve_draw:…]]) es de este motivo? Sin motivo conocido, se da por bueno. */
    public static boolean sketchAbout(String tagged, String subject) {
        if (subject == null || subject.trim().isEmpty()) return true;
        String want = REGEX_1.matcher(salve.sketch.SketchLibrary.normalize(subject)).replaceAll("");
        java.util.regex.Matcher m = DRAW_TAG_PATTERN.matcher(tagged);
        boolean any = false;
        while (m.find()) {
            any = true;
            String key = REGEX_1.matcher(salve.sketch.SketchLibrary.normalize(m.group(1))).replaceAll("");
            if (!want.isEmpty() && (key.contains(want) || (key.length() >= 3 && want.contains(key)))) return true;
        }
        return !any;
    }

}
