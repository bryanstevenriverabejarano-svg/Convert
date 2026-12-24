package salve.core.research;

import java.text.Normalizer;
import java.util.Locale;
import salve.core.text.FastText;

/** Local recall is distinct from a request to refresh the web. */
public final class ResearchRecallCommand {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[¿?¡!.,:;]");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("^salve ");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile(" por favor$");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile("que (?:buscaste|investigaste|encontraste) (?:la ultima vez|antes)");

    private ResearchRecallCommand() { }
    public static boolean matches(String input) {
        String text = REGEX_3.matcher(REGEX_2.matcher(FastText.collapseSpaces(REGEX_1.matcher(FastText.stripMarks(Normalizer.normalize(input == null ? "" : input, Normalizer.Form.NFD)).toLowerCase(Locale.ROOT)).replaceAll(" ")).trim()).replaceFirst("")).replaceFirst("");
        return text.matches("(?:(?:muestra(?:me)?|recupera|recuerda|cual fue|resultado de) )?"
                + "(?:(?:la|tu|mi) )?ultima (?:busqueda|investigacion)")
                || REGEX_4.matcher(text).matches();
    }
}
