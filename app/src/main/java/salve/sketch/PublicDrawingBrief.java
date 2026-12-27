package salve.sketch;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Retain the requested public subject, rather than reducing a new version to a known motif name. */
final class PublicDrawingBrief {
    private static final int OPTIONS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern DIRECT = Pattern.compile(
            "^\\s*(?:salve\\s*,?\\s*)?(?:por favor\\s*,?\\s*)?"
            + "(?:dibuja|dib[uú]jame|pinta|p[ií]ntame|ilustra|il[uú]strame|traza|tr[aá]zame|"
            + "(?:crea|haz|inventa|creame|hazme)\\s+(?:un|una)\\s+(?:dibujo|ilustraci[oó]n)(?:\\s+original)?(?:\\s+(?:de|del))?)\\s+(.+)$", OPTIONS);
    private static final Pattern CONTROL = Pattern.compile(
            "\\b(?:busca|buscar|consulta|mira|usa|utiliza)\\s+(?:[\\p{L}]+\\s+){0,3}(?:referencias|im[aá]genes|fotos|internet)\\b"
            + "|\\b(?:haz|crea|dibuja)\\s+(?:una|otra)\\s+versi[oó]n\\b"
            + "|\\b(?:no uses|no utilices|sin usar)\\s+(?:[\\p{L}]+\\s+){0,3}(?:repertorio|internet)\\b", OPTIONS);
    private static final Pattern LEADING_ARTICLE = Pattern.compile("^(?:un|una|el|la|unos|unas|los|las)\\s+", OPTIONS);
    private static final Pattern TRAILING = Pattern.compile("(?:\\s*[,]?\\s+\\by|[\\s,;:])+$", OPTIONS);
    private static final Pattern WORDS = Pattern.compile("\\s+");
    private PublicDrawingBrief() { }

    /** Only explicit direct drawing requests. Raw words remain subject to the existing network privacy gate. */
    static String subject(String input) {
        if (input == null || input.length() > 400) return "";
        input = DrawingRequestText.command(input);
        String first = input.split("[\\r\\n.!?;]", 2)[0].trim();
        Matcher direct = DIRECT.matcher(first);
        if (!direct.matches()) return "";
        String tail = direct.group(1).trim();
        Matcher clause = CONTROL.matcher(tail);
        if (clause.find()) tail = tail.substring(0, clause.start());
        tail = TRAILING.matcher(tail).replaceAll("").trim();
        tail = LEADING_ARTICLE.matcher(tail).replaceFirst("").trim();
        if (tail.isEmpty() || tail.length() > 100 || tail.matches("(?iu)eso|lo mismo|anterior|foto|imagen|fotografia|fotografía")) return "";
        return tail;
    }

    /** Leave short canonical motif names to the existing parser (e.g. muñeco de nieve). */
    static String detailedSubject(String input) {
        String value = subject(input);
        return hasDetails(value) ? value : ""; 
    }

    private static boolean hasDetails(String value) {
        return value != null && (WORDS.split(value.trim()).length >= 4
                || value.matches("(?iu).*\\b(?:con|sobre|junto)\\b.*"));
    }

    /** Keep a detailed original-language query when the model offers only a generic translation. */
    static String preferredTerm(String subject, String hint) {
        if (hint == null || hint.trim().isEmpty()) return subject;
        if (hasDetails(subject)
                && WORDS.split(hint.trim()).length <= 2) return subject;
        return hint;
    }

    /** Bounded public search reformulation: never replaces the full brief used for visual review. */
    static java.util.List<String> reformulations(String subject) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (!hasDetails(subject)) return out;
        String t = subject.trim();
        // Keep the first distinguishing attribute while dropping a later conjunction.
        Matcher conjunction = Pattern.compile("\\s+(?:y|and)\\s+", OPTIONS).matcher(t);
        if (conjunction.find()) addShorter(out, t.substring(0, conjunction.start()), t);
        // Keep the object and its noun phrase (e.g. "casa de campo"), not just the first word.
        Matcher relation = Pattern.compile("\\s+(?:con|sobre|junto a|detr[aá]s de|delante de|debajo de|encima de|with|on|beside)\\s+", OPTIONS).matcher(t);
        if (relation.find()) addShorter(out, t.substring(0, relation.start()), t);
        return out;
    }

    private static void addShorter(java.util.List<String> out, String raw, String full) {
        String q=raw.trim();
        if (!q.isEmpty() && q.length() < full.length() && !out.contains(q)) out.add(q);
    }
}
