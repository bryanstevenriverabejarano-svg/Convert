package salve.core.memory;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import salve.core.text.FastText;

/**
 * Bounded second-pass retrieval for an EXPLICIT recall, not unrestricted
 * re-search or memory writing. The source question is already resolved against
 * USER dialogue by MemoryRecall.query in MotorConversacional.
 *
 * Rationale: a lexical index can return EMPTY while the semantic embedding
 * benefits from a clean 2-4 token subject phrase instead of conversational
 * fillers such as "¿te acuerdas de lo que hablamos de...?".
 */
public final class MemoryRetryPlanner {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile(".*\\b(?:mi ubicacion actual|mi posicion actual|donde estoy|gps)\\b.*");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile(".*\\b(?:borra|olvida|elimina|desactiva)\\b.*");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("[^a-z0-9 ]");

    private MemoryRetryPlanner() { }

    public static String secondQuery(String originalInput, String firstQuery,
            ConversationMemoryGrounding.Status firstStatus, boolean explicitRecall,
            boolean verifiedOwner) {
        if (!verifiedOwner || !explicitRecall
                || firstStatus != ConversationMemoryGrounding.Status.EMPTY
                || firstQuery == null || firstQuery.length() > 512
                || originalInput == null || originalInput.length() > 512
                || containsPrivateLocator(originalInput) || containsPrivateLocator(firstQuery)
                || ConversationMemoryGrounding.chronologyDirection(originalInput) != 0
                || ConversationMemoryGrounding.chronologyDirection(firstQuery) != 0)
            return null;
        String intent = normalized(originalInput);
        if (REGEX_1.matcher(intent).matches()
                || REGEX_2.matcher(intent).matches())
            return null; // Commands and live sensor states are never memory recovery.
        List<String> terms = MemorySearchQuery.parse(firstQuery).terms();
        if (terms.size() < 2 || terms.size() > MemorySearchQuery.MAX_TERMS) return null;
        String subject = String.join(" ", terms);
        String previous = FastText.collapseSpaces(REGEX_3.matcher(normalized(firstQuery)).replaceAll(" ")).trim();
        if (subject.equals(previous) || subject.isEmpty()) return null;
        // Never include an assistant-generated hypothesis, another person's profile,
        // a raw URL or an entire transcript in the follow-up query.
        if (subject.length() > 100) return null;
        return subject;
    }

    private static boolean containsPrivateLocator(String s) {
        String lower = s.toLowerCase(Locale.ROOT);
        return lower.contains("://") || lower.contains("www.") || lower.contains("@")
                || s.codePoints().anyMatch(Character::isISOControl);
    }
    private static String normalized(String s) {
        return FastText.fold(s);
    }
}
