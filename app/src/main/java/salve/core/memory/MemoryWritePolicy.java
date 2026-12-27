package salve.core.memory;

import java.util.Locale;
import java.util.regex.Pattern;
import salve.core.text.FastText;
import salve.core.mind.Interlocutor;

/** Decide qué mensajes declarativos merecen memoria a largo plazo. */
public final class MemoryWritePolicy {
    private static final Pattern STABLE_USER_FACT = Pattern.compile(
            "\\b(mi nombre(?: completo)? es|me llamo|vivo en|soy de|trabajo en|prefiero|no me gusta|"
                    + "mi objetivo es|mi cumpleaños es|soy alérgic[oa] a)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern NONFACTUAL = Pattern.compile(
            "^(?:(?:salve|hola|buenas)[,!. ]+)?(?:imagina|imaginate|supongamos|supon|finge|simula|inventa|caso hipotetico|ejemplo hipotetico|"
            + "en un(?:a)? (?:cuento|historia|ejemplo|situacion|escenario)|un personaje|una personaje|"
            + "si (?:te )?(?:invento|inventamos|imagino|imaginamos|creo|creamos) (?:un|una) personaje|"
            + "si yo fuera|si me llamara|si yo me llamara)\\b.*"
            + "|.*\\b(?:personaje fictici[oa]|personaje imaginari[oa]|historia ficticia|fictici[oa]s?|hipotetic[oa]s?|hipoteticamente|imaginari[oa]s?|en la historia|"
            + "en el cuento|en este ejemplo|roleplay|como si (?:fuera|yo fuera)|si me llamara|si yo me llamara|"
            + "dice que se llama|dice soy|dijo soy|dice me llamo|dijo me llamo)\\b.*");
    private static final Pattern NAME_CLAIM = Pattern.compile("\\b(?:me llamo|mi nombre(?: completo)? es)\\b");

    private MemoryWritePolicy() {}

    /** Quoted, hypothetical and fictional material is never a personal or causal write. */
    public static boolean nonFactualNarrative(String input) {
        if (input == null) return false;
        return input.matches("(?s).*[«»\"“”‘’].*") || input.matches("(?s).*(?:^|\\s)'[^']+'.*") || NONFACTUAL.matcher(FastText.foldWords(input)).matches();
    }

    public static boolean shouldPersist(String input) {
        if (input == null) return false;
        String normalized = input.trim().toLowerCase(Locale.ROOT);
        if (normalized.length() < 5 || normalized.contains("?") || normalized.contains("¿") || nonFactualNarrative(input)) return false;
        if (NAME_CLAIM.matcher(normalized).find() && Interlocutor.directNameDeclaration(input) == null) return false;
        return STABLE_USER_FACT.matcher(normalized).find();
    }

    public static MemoryProfileFact extractProfileFact(String input) {
        if (!shouldPersist(input)) return null;
        MemoryProfileFact fact = MemoryProfileFact.parse(input);
        if (fact != null && "name".equals(fact.getCategory()) && Interlocutor.directNameDeclaration(input) == null) return null;
        return fact;
    }
}
