package salve.core.research;

import java.text.Normalizer;
import java.util.Locale;
import salve.core.text.FastText;

/** Local recall is distinct from a request to refresh the web. */
public final class ResearchRecallCommand {
    private ResearchRecallCommand() { }
    public static boolean matches(String input) {
        String text = FastText.collapseSpaces(FastText.stripMarks(Normalizer.normalize(input == null ? "" : input, Normalizer.Form.NFD)).toLowerCase(Locale.ROOT)
                .replaceAll("[¿?¡!.,:;]", " ")).trim()
                .replaceFirst("^salve ", "").replaceFirst(" por favor$", "");
        return text.matches("(?:(?:muestra(?:me)?|recupera|recuerda|cual fue|resultado de) )?"
                + "(?:(?:la|tu|mi) )?ultima (?:busqueda|investigacion)")
                || text.matches("que (?:buscaste|investigaste|encontraste) (?:la ultima vez|antes)");
    }
}
