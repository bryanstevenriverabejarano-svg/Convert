package salve.core.mind;

import java.text.Normalizer;
import java.util.Locale;
import salve.core.text.FastText;

/** «Enséñame el mapa de tu mente», «abre tu mapa mental»… (frase exacta, no palabras sueltas). */
public final class MindMapCommand {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[¿?¡!.,;:]+");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("^salve ");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("(?:(?:ensename|muestrame|abre(?:me)?|quiero ver|pon(?:me)?) )?(?:el |tu )?mapa (?:de tu mente|mental|de la mente)(?: de salve)?");

    private MindMapCommand() { }
    public static boolean matches(String input) {
        if(!FamilyFacts.plainDeclaration(input))return false;
        String t = REGEX_2.matcher(FastText.collapseSpaces(REGEX_1.matcher(FastText.stripMarks(Normalizer.normalize(input == null ? "" : input.toLowerCase(Locale.ROOT), Normalizer.Form.NFD))).replaceAll(" ")).trim()).replaceFirst("");
        return REGEX_3.matcher(t).matches();
    }
}
