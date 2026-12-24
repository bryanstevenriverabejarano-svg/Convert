package salve.core.memory;

import java.util.Locale;
import java.util.regex.Pattern;

/** Decide qué mensajes declarativos merecen memoria a largo plazo. */
public final class MemoryWritePolicy {
    private static final Pattern STABLE_USER_FACT = Pattern.compile(
            "\\b(mi nombre(?: completo)? es|me llamo|vivo en|soy de|trabajo en|prefiero|no me gusta|"
                    + "mi objetivo es|mi cumpleaños es|soy alérgic[oa] a)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private MemoryWritePolicy() {}

    public static boolean shouldPersist(String input) {
        if (input == null) return false;
        String normalized = input.trim().toLowerCase(Locale.ROOT);
        if (normalized.length() < 5 || normalized.contains("?") || normalized.contains("¿")
                || normalized.codePoints().anyMatch(Character::isISOControl)) return false;
        // Only direct statements; a quoted example or negation is not a user fact.
        if (MemoryProfileFact.parse(input) != null) return true;
        java.util.regex.Matcher statement = STABLE_USER_FACT.matcher(normalized);
        return statement.lookingAt() && !normalized.substring(statement.end()).trim().isEmpty()
                && !normalized.matches("(?s).*[«»“”\"].*");
    }

    public static MemoryProfileFact extractProfileFact(String input) {
        return shouldPersist(input) ? MemoryProfileFact.parse(input) : null;
    }
}
