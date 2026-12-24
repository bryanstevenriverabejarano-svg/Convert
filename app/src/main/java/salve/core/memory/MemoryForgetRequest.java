package salve.core.memory;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/** Interpreta únicamente solicitudes de olvido de categorías de perfil conocidas. */
public final class MemoryForgetRequest {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("^olvida\\b.*");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile(".*\\b(todo|todos|toda la memoria)\\b.*");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile(".*\\b(mi nombre|como me llamo|nombre)\\b.*");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile(".*\\b(donde vivo|mi residencia|mi direccion|residencia)\\b.*");
    private static final java.util.regex.Pattern REGEX_5 = java.util.regex.Pattern.compile(".*\\b(de donde soy|mi origen|origen)\\b.*");
    private static final java.util.regex.Pattern REGEX_6 = java.util.regex.Pattern.compile(".*\\b(donde trabajo|mi trabajo|trabajo)\\b.*");
    private static final java.util.regex.Pattern REGEX_7 = java.util.regex.Pattern.compile(".*\\b(mi objetivo|objetivo)\\b.*");
    private static final java.util.regex.Pattern REGEX_8 = java.util.regex.Pattern.compile(".*\\b(mi cumpleanos|cumpleanos)\\b.*");
    private static final java.util.regex.Pattern REGEX_9 = java.util.regex.Pattern.compile("el|la|los|las|un|una|unos|unas");
    private static final java.util.regex.Pattern REGEX_10 = java.util.regex.Pattern.compile("[^a-z0-9_]");
    private static final java.util.regex.Pattern REGEX_11 = java.util.regex.Pattern.compile("[.!?]+$");

    private static final Pattern PREFERENCE = Pattern.compile(
            "^(?:olvida|borra|elimina)\\s+(?:mi |la )?preferencia(?: sobre| de)?\\s+(.+)$");

    private final String category;
    private final String description;

    private MemoryForgetRequest(String category, String description) {
        this.category = category;
        this.description = description;
    }

    public String getCategory() {
        return category;
    }

    public String getDescription() {
        return description;
    }

    public static boolean looksLikeForgetCommand(String input) {
        String normalized = normalize(input);
        if (REGEX_1.matcher(normalized).matches()) return true;
        return normalized.matches("^(borra|elimina)\\b.*\\b(mi nombre|nombre|donde vivo|residencia|direccion|"
                + "mi origen|origen|mi trabajo|trabajo|mi objetivo|objetivo|cumpleanos|preferencia|"
                + "memoria|recuerdo|todo|aquello)\\b.*");
    }

    public static MemoryForgetRequest parse(String input) {
        if (input == null || input.matches("(?s).*[¿?«»“”\"].*")
                || input.codePoints().anyMatch(Character::isISOControl)) return null;
        String normalized = normalize(input);
        if (!looksLikeForgetCommand(normalized) || REGEX_2.matcher(normalized).matches()) {
            return null;
        }

        if (normalized.matches("(olvida|borra|elimina) (tu nombre|como te llamas|el nombre que te (di|puse))"))
            return new MemoryForgetRequest(salve.core.mind.Interlocutor.SELF_NAME, "el nombre que me diste");
        String target = normalized.replaceFirst("^(olvida|borra|elimina) +", "");
        switch (target) {
            case "mi nombre": case "como me llamo": return new MemoryForgetRequest("name", "tu nombre");
            case "donde vivo": case "mi residencia": case "mi direccion": return new MemoryForgetRequest("residence", "tu residencia");
            case "de donde soy": case "mi origen": return new MemoryForgetRequest("origin", "tu lugar de origen");
            case "donde trabajo": case "mi trabajo": return new MemoryForgetRequest("work", "tu trabajo");
            case "mi objetivo": return new MemoryForgetRequest("goal", "tu objetivo");
            case "mi cumpleanos": return new MemoryForgetRequest("birthday", "tu cumpleaños");
            default: break;
        }
        Matcher preference = PREFERENCE.matcher(normalized);
        if (preference.matches()) {
            String phrase = preference.group(1).trim();
            // A conjunction or a second subject is ambiguous; ask for one saved preference at a time.
            if (phrase.matches(".*\\b(y|o|todas|todos)\\b.*")) return null;
            String topic = MemoryProfileFact.preferenceTopic(phrase);
            if (!topic.isEmpty()) return new MemoryForgetRequest("preference_" + topic, "tu preferencia sobre " + phrase);
        }
        return null;
    }

    private static String normalize(String input) {
        if (input == null) return "";
        return FastText.collapseSpaces(REGEX_11.matcher(FastText.stripMarks(Normalizer.normalize(input.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD))).replaceAll(""));
    }
}
