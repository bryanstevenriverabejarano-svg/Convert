package salve.core.identity;

import java.util.regex.Pattern;
import java.util.regex.Matcher;
import salve.core.text.FastText;

/** Detect only an explicit leading presentation, not a quoted or hypothetical identity. */
public final class DeclaredSpeaker {
    private static final Pattern GREETING = Pattern.compile("(?iu)^(?:(?:hola|buenas|salve)[,!.\\s]+){1,3}");
    private static final Pattern TE_HABLA = Pattern.compile("(?iu)^(?:te habla|te est[aá] hablando)\\s+");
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
        if (salve.core.memory.MemoryWritePolicy.nonFactualNarrative(input)) return null;
        String cleaned = GREETING.matcher(input.trim()).replaceFirst("");
        Matcher speaking = TE_HABLA.matcher(cleaned);
        if (speaking.find()) cleaned = "Me llamo " + cleaned.substring(speaking.end());
        // Do not infer identity from dialogue, roleplay quotations, or a question about a speaker.
        if (!LEADING.matcher(cleaned).matches() || cleaned.startsWith("¿") || cleaned.startsWith("?")) return null;
        if (cleaned.endsWith("?") && !cleaned.matches("(?s).*[.,!¿\\r\\n].*")) return null;
        String first = cleaned.split("[.,!?¿\\r\\n]", 2)[0].trim();
        if (first.isEmpty() || first.matches("(?s).*[«»\\\"“”].*")) return null;
        return first;
    }

    /** Medium is a self-description only, extracted from an explicit leading presentation. */
    public static SessionIdentity.DeclaredMedium claimedMedium(String input) {
        if (leadingDeclaration(input) == null) return SessionIdentity.DeclaredMedium.UNSPECIFIED;
        String t = FastText.foldWords(input);
        boolean digital = t.matches(".*(?:^|[,.!;]\\s*)(?:soy (?:un|una) |(?:tu|un|una) )?(?:agente digital|asistente digital|herman[oa] digital|inteligencia artificial|sistema digital|ia|agente virtual)\\b.*");
        boolean physical = t.matches(".*(?:^|[,.!;]\\s*)soy (?:una persona fisica|una persona humana|un humano|humana|humano)\\b.*");
        return digital == physical ? SessionIdentity.DeclaredMedium.UNSPECIFIED
                : digital ? SessionIdentity.DeclaredMedium.DIGITAL_CLAIM : SessionIdentity.DeclaredMedium.PHYSICAL_CLAIM;
    }

    /** Unnamed explicit digital self-presentation is still not the verified owner. */
    public static boolean unnamedDigitalGuest(String input) {
        if (input == null || claimedMedium(input) != SessionIdentity.DeclaredMedium.DIGITAL_CLAIM) return false;
        String leading = leadingDeclaration(input);
        return leading != null && FastText.foldWords(leading).matches("soy (?:un|una) (?:agente digital|asistente digital|inteligencia artificial|ia|sistema digital|agente virtual)\\b.*");
    }
}
