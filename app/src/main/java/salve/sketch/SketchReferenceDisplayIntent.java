package salve.sketch;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Explicit playback of the public image used for a drawing, never a request to draw. */
public final class SketchReferenceDisplayIntent {
    private SketchReferenceDisplayIntent() {}
    private static String normalize(String s) {
        return Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).trim();
    }
    private static final Pattern SHOW = Pattern.compile("^\\s*¿?\\s*(?:(?:por favor[, ]+)|(?:puedes |podrias ))?(?:muestrame|mostrame|ensename|mostrarme|ensenarme|quiero ver|deja(?:me)? ver)\\b");
    public static boolean matchesLastSubject(String input, String title) {
        String n = normalize(input);
        // An explicitly named different drawing is not silently replaced by the newest one.
        java.util.regex.Matcher m = Pattern.compile("\\b(?:dibujo|boceto) de ([^.!?]+)").matcher(n);
        if (!m.find()) return true;
        String subject = normalize(title);
        String named = m.group(1).trim().replaceFirst("^(?:la|el|una|un) ", "");
        subject = subject.replaceFirst("^(?:la|el|una|un) ", "");
        return !subject.isEmpty() && named.equals(subject);
    }
    public static boolean requested(String input) {
        String n = normalize(input);
        return SHOW.matcher(n).find()
                && n.matches("(?s).*\\b(?:foto(?:grafia)?|imagen)\\b.*")
                && n.matches("(?s).*\\breferencia\\b.*")
                && n.matches("(?s).*\\b(?:dibujo|boceto|dibujaste|trazaste)\\b.*");
    }
}
