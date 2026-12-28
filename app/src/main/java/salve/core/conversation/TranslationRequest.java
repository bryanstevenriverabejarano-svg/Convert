package salve.core.conversation;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Conservative decomposition of explicit translation requests, never a translation engine. */
public final class TranslationRequest {
    private static final String LANG = "(?:ingl[eé]s|espa[nñ]ol|castellano|franc[eé]s|alem[aá]n|"
            + "portugu[eé]s|italiano|catal[aá]n|gallego|euskera|vasco|"
            + "japon[eé]s|coreano|chino|mandar[ií]n|[aá]rabe|ruso|"
            + "hindi|urdu|neerland[eé]s|holand[eé]s|polaco|sueco|griego|"
            + "hebreo|turco|ucraniano|esperanto|lat[ií]n|klingon|"
            + "[a-z]{2,3}(?:-[a-z]{2,8}){1,3})";
    private static final String VERB = "trad[uú]ce(?:me)?";
    private static final String DEST = "(?:al|a(?:l idioma)?|en)\\s+(" + LANG + ")";
    private static final Pattern ONLY = Pattern.compile("(?iu)\\s+(?:solo|s[oó]lo|[uú]nicamente)\\s+la traducci[oó]n[.!?]?\\s*$");
    // Explicit phrase markers delimit the source despite natural wording
    // between target language and colon. Only a terminal metainstruction
    // with an independent sentence boundary is removed; quoted material
    // remains literal, including the same words inside the quotation.
    private static final Pattern PREFIX_LITERAL = Pattern.compile("(?isu)^" + VERB
            + "\\s+" + DEST + "\\s+(?:(?:exactamente|literalmente)\\s+)?(?:esta|la)\\s+(?:frase|oraci[oó]n)\\s*:\\s*(.+)$");
    private static final Pattern NO_EXPLANATIONS = Pattern.compile(
            "(?iu)(?<=[.!?\u201D\u00BB\"])\\s+no\\s+(?:a[nñ]adas|agregues|incluyas)\\s+explicaciones[.!?]?\\s*$");
    private static final Pattern PREFIX = Pattern.compile("(?isu)^" + VERB
            + "\\s+" + DEST + "\\s*:\\s*(.+)$");
    private static final Pattern PREFIX_QUOTED = Pattern.compile("(?isu)^" + VERB
            + "\\s+" + DEST + "\\s+(.+)$");
    private static final Pattern SUFFIX_QUOTED = Pattern.compile("(?isu)^" + VERB
            + "(?:\\s+(?:la frase|el texto))?\\s+(.+?)\\s+" + DEST + "[.!?]?$");
    private static final Pattern SUFFIX_EXPLICIT = Pattern.compile("(?isu)^" + VERB
            + "\\s+(?:la frase|el texto)\\s+(.+?)\\s+" + DEST + "[.!?]?$");
    private static final Pattern OTHER_DEST = Pattern.compile("(?isu).*\\s+" + DEST + "[.!?]?$");
    private static final int MAX_SOURCE_CHARS = 300;

    public final String source, target;
    public final boolean onlyTranslation;

    private TranslationRequest(String source, String target, boolean onlyTranslation) {
        this.source = source; this.target = target; this.onlyTranslation = onlyTranslation;
    }

    /** Unmatched or ambiguous forms stay on the original conversational path. */
    public static TranslationRequest parse(String input) {
        if (input == null || input.length() > 560) return null;
        String request = input.trim();
        Matcher only = ONLY.matcher(request);
        boolean onlyTranslation = only.find();
        if (onlyTranslation) request = request.substring(0, only.start()).trim();
        Matcher literal = PREFIX_LITERAL.matcher(request);
        if (literal.matches()) {
            String body = literal.group(2).trim();
            Matcher noExplanations = NO_EXPLANATIONS.matcher(body);
            if (noExplanations.find()) {
                String candidate = body.substring(0, noExplanations.start()).trim();
                // A quoted body with an outer terminal instruction can be
                // unquoted safely only if the resulting pair is complete.
                TranslationRequest parsed = create(candidate, literal.group(1), true, false);
                if (parsed != null) return parsed;
                return null;
            }
            return create(body, literal.group(1), onlyTranslation, false);
        }
        Matcher m = PREFIX.matcher(request);
        if (m.matches()) return create(m.group(2), m.group(1), onlyTranslation, false);
        m = PREFIX_QUOTED.matcher(request);
        if (m.matches()) return create(m.group(2), m.group(1), onlyTranslation, true);
        m = SUFFIX_QUOTED.matcher(request);
        if (m.matches()) {
            TranslationRequest quoted = create(m.group(1), m.group(2), onlyTranslation, true);
            if (quoted != null) return quoted;
        }
        m = SUFFIX_EXPLICIT.matcher(request);
        if (m.matches() && !OTHER_DEST.matcher(m.group(1).trim()).matches())
            return create(m.group(1), m.group(2), onlyTranslation, false);
        return null;
    }

    private static TranslationRequest create(String raw, String target, boolean only, boolean requiresQuotes) {
        String source = raw.trim();
        boolean quoted = pairedQuotes(source);
        if (requiresQuotes && !quoted) return null;
        if (quoted) source = source.substring(1, source.length() - 1);
        else if (hasOuterQuote(source)) return null;  // malformed or partial quotation
        if (source.trim().isEmpty() || source.length() > MAX_SOURCE_CHARS) return null;
        return new TranslationRequest(source, target, only);
    }

    private static boolean pairedQuotes(String source) {
        if (source.length() < 2) return false;
        char first = source.charAt(0), last = source.charAt(source.length() - 1);
        return (first == '"' && last == '"') || (first == '«' && last == '»')
                || (first == '“' && last == '”') || (first == '\'' && last == '\'');
    }

    private static boolean hasOuterQuote(String source) {
        if (source.isEmpty()) return false;
        char first = source.charAt(0), last = source.charAt(source.length() - 1);
        return "\"«»“”'".indexOf(first) >= 0 || "\"«»“”'".indexOf(last) >= 0;
    }
}
