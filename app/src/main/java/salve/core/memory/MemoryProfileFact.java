package salve.core.memory;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/** Dato estable del usuario con una clave que permite reemplazar contradicciones. */
public final class MemoryProfileFact {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("^(?:(?:correccion(?: de mi nombre)?|corrijo mi nombre|en realidad)[,:]?\\s+|no,\\s+)?(?:ahora\\s+)?");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("el|la|los|las|un|una|unos|unas");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("[^a-z0-9_]");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile("[.!]+$");

    private static final Pattern FIXED_FACT = Pattern.compile(
            "^(mi nombre completo es|mi nombre es|me llamo|vivo en|soy de|trabajo en|mi objetivo es|mi cumpleanos es)\\s+(.+)$");
    private static final Pattern PREFERENCE = Pattern.compile(
            "^(prefiero|no me gusta)\\s+(.+)$");

    private final String category;
    private final String statement;

    private MemoryProfileFact(String category, String statement) {
        this.category = category;
        this.statement = statement;
    }

    public String getCategory() {
        return category;
    }

    public String getStatement() {
        return statement;
    }

    public String getStorageTag() {
        return "profile:" + category;
    }

    public static MemoryProfileFact parse(String input) {
        if (input == null || input.trim().isEmpty() || input.trim().endsWith("?")) return null;
        String normalized = REGEX_1.matcher(normalize(input)).replaceFirst("");

        Matcher fixed = FIXED_FACT.matcher(normalized);
        if (fixed.matches()) {
            String category;
            switch (fixed.group(1)) {
                case "mi nombre completo es":
                case "mi nombre es":
                case "me llamo": category = "name"; break;
                case "vivo en": category = "residence"; break;
                case "soy de": category = "origin"; break;
                case "trabajo en": category = "work"; break;
                case "mi objetivo es": category = "goal"; break;
                default: category = "birthday";
            }
            if ("name".equals(category) && (input.contains("?") || input.contains("¿"))) return null;
            return new MemoryProfileFact(category, input.trim());
        }

        Matcher preference = PREFERENCE.matcher(normalized);
        if (preference.matches()) {
            String topic = firstMeaningfulWord(preference.group(2));
            if (!topic.isEmpty()) {
                return new MemoryProfileFact("preference_" + topic, input.trim());
            }
        }
        return null;
    }

    private static String firstMeaningfulWord(String value) {
        for (String word : value.split("\\s+")) {
            if (!REGEX_2.matcher(word).matches()) {
                return REGEX_3.matcher(word).replaceAll("");
            }
        }
        return "";
    }

    private static String normalize(String input) {
        return FastText.collapseSpaces(REGEX_4.matcher(FastText.stripMarks(Normalizer.normalize(input.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD))).replaceAll(""));
    }
}
