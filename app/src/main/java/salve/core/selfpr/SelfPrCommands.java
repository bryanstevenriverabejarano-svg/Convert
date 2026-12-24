package salve.core.selfpr;

import java.text.Normalizer;
import java.util.Locale;
import salve.core.text.FastText;

/** Cómo le pide Bryan que proponga código («abre un PR») o que cuente cómo van sus propuestas. */
public final class SelfPrCommands {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("(?:programate|mejorate|automejorate) (?:y )?(?:abre|haz|crea|manda) (?:un )?(?:pr|pull request|parche)");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("(?:como van|que tal van|estado de|que paso con|y) (?:tus|los) (?:prs?|pull requests|parches|propuestas(?: en github)?)");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("[¿?¡!.,;:]+");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile("^salve ");
    private static final java.util.regex.Pattern REGEX_5 = java.util.regex.Pattern.compile("^(?:por favor|venga|oye) ");
    private static final java.util.regex.Pattern REGEX_6 = java.util.regex.Pattern.compile(" por favor$");

    private SelfPrCommands() { }

    public static boolean isCommand(String input) {
        String t = clean(input);
        return t.matches("(?:abre|haz|hazte|crea|escribe|manda|envia|propon)(?: tu| un| una| tu propio| tus)? ?"
                + "(?:pr|pull request|parche|propuesta de codigo|propuesta en github)(?: en github| para mejorarte| propio)?")
                || REGEX_1.matcher(t).matches()
                // Cambio dirigido: «abre un PR para que…», «cambia tu código para…».
                || SelfChangeScope.goal(input) != null;
    }

    public static boolean isStatusCommand(String input) {
        String t = clean(input);
        return REGEX_2.matcher(t).matches();
    }

    static String clean(String input) {
        String t = FastText.collapseSpaces(REGEX_3.matcher(FastText.stripMarks(Normalizer.normalize(input == null ? "" : input.toLowerCase(Locale.ROOT), Normalizer.Form.NFD))).replaceAll(" ")).trim();
        return REGEX_6.matcher(REGEX_5.matcher(REGEX_4.matcher(t).replaceFirst("")).replaceFirst("")).replaceFirst("");
    }
}
