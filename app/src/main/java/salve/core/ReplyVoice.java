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
            + "\\s*,?\\s+salve(?![\\p{L}\\p{N}_])\\s*([.,;:!?¡]?)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** «…, Salve.» al final de una frase dirigida a Bryan. */
    private static final Pattern CLOSING = Pattern.compile(",\\s*salve\\s*([.!?]+)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** Quita el vocativo «Salve» dirigido a Bryan; no toca «Salve» como sujeto («Salve dibujó…»). */
    public static String withoutSelfVocative(String text) {
        if (text == null || text.isEmpty()) return text;
        // Never rewrite literal utterances, names or code that the user/model is quoting.
        if (text.indexOf('"')>=0 || text.indexOf('«')>=0 || text.indexOf('»')>=0
                || text.indexOf('“')>=0 || text.indexOf('”')>=0 || text.indexOf('‘')>=0
                || text.indexOf('’')>=0 || text.indexOf('`')>=0) return text;
        String out = OPENING.matcher(text).replaceFirst("$1$2$3");
        out = CLOSING.matcher(out).replaceAll("$1");
        return out;
    }

    /** ¿La marca de dibujo ([[salve_draw:…]]) es de este motivo? Sin motivo conocido, se da por bueno. */
    public static boolean sketchAbout(String tagged, String subject) {
        if (subject == null || subject.trim().isEmpty()) return true;
        String want = salve.sketch.SketchLibrary.normalize(salve.sketch.SketchRequest.cleanName(subject)).replaceFirst("^(un|una|el|la|los|las)\\s+", "");
        if(tagged==null)return false;
        java.util.regex.Matcher m = DRAW_TAG_PATTERN.matcher(tagged);
        boolean any = false;
        while (m.find()) {
            any = true;
            for(String raw : m.group(1).split("\\+")) {
                String key = salve.sketch.SketchLibrary.normalize(raw).replaceFirst("\\s+\\d{1,3}\\s+\\d{1,3}\\s+\\d{1,3}\\s+\\d{1,3}$","");
                if (!want.isEmpty() && key.equals(want)) return true;
            }
        }
        return !any;
    }

}
