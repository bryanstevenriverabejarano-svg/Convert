package salve.core.identity;

import java.util.regex.Pattern;

/** Detect only an explicit leading presentation, not a quoted or hypothetical identity. */
public final class DeclaredSpeaker {
    private static final Pattern LEADING = Pattern.compile(
            "^\\s*(?:(?:hola|buenas)\\s*[,!.]?\\s*)?(?:soy|me llamo|mi nombre(?: completo)? es)\\s+.+",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private DeclaredSpeaker() {}
    /** A correction requires a current verified session and an explicit, non-fictional name declaration. */
    public static boolean verifiedOwnerCorrection(String input, SessionIdentity session, long now) {
        return session != null && session.memoryVerificationStamp(now) > 0
                && !salve.core.memory.MemoryWritePolicy.nonFactualNarrative(input)
                && salve.core.mind.Interlocutor.explicitNameCorrection(input);
    }
    public static String leadingDeclaration(String input) {
        if (input == null || input.trim().isEmpty()) return null;
        String cleaned = input.trim().replaceFirst("(?iu)^(?:hola|buenas)\\s*[,!.]?\\s+", "");
        // Do not infer identity from dialogue, roleplay quotations, or a question about a speaker.
        if (!LEADING.matcher(cleaned).matches() || cleaned.startsWith("¿") || cleaned.startsWith("?")) return null;
        if (cleaned.endsWith("?") && !cleaned.matches("(?s).*[.,!¿\\r\\n].*")) return null;
        String first = cleaned.split("[.,!?¿\\r\\n]", 2)[0].trim();
        if (first.isEmpty() || first.matches("(?s).*[«»\\\"“”].*")) return null;
        return first;
    }
}
