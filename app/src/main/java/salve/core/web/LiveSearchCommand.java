package salve.core.web;

import java.text.Normalizer;
import java.util.Locale;
import salve.core.text.FastText;

/** Órdenes sobre la mini ventana donde Salve enseña lo que busca y lo que suena. */
public final class LiveSearchCommand {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[¿?¡!.,;:]");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("^salve ");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile(" por favor$");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile("(?:no (?:me )?(?:muestres|ensenes)|oculta(?:me)?|deja de (?:mostrar|ensenar)(?:me)?) (?:tus|las) busquedas");
    private static final java.util.regex.Pattern REGEX_5 = java.util.regex.Pattern.compile("(?:cierra|quita) (?:la )?mini ?ventana|(?:para|quita|apaga|deten|detén) (?:la )?musica|para el video");

    public enum Action { SHOW, HIDE, CLOSE }

    private LiveSearchCommand() { }

    public static Action parse(String input) {
        if (input == null || input.length()>500 || input.codePoints().anyMatch(c->Character.isISOControl(c)||Character.getType(c)==Character.FORMAT)) return null;
        String raw=input.trim();
        if(raw.contains("?")||raw.contains("¿")||raw.startsWith("\"")||raw.startsWith("«")||
                raw.startsWith("“")||raw.startsWith("'")||raw.startsWith("`")) return null;
        String t = input == null ? "" : REGEX_3.matcher(REGEX_2.matcher(FastText.collapseSpaces(REGEX_1.matcher(FastText.stripMarks(Normalizer.normalize(input.toLowerCase(Locale.ROOT), Normalizer.Form.NFD))).replaceAll(" ")).trim()).replaceFirst("")).replaceFirst("");
        if (REGEX_4.matcher(t).matches())
            return Action.HIDE;
        if (input != null && !input.contains("?") && !input.contains("¿") && t.matches("(?:muestra(?:me)?|ensena(?:me)?|quiero ver) (?:tus|las) busquedas(?: en (?:tiempo real|directo|vivo))?"
                + "|(?:activa|abre) (?:la )?mini ?ventana|ensename lo que buscas"
                + "|(?:muestra(?:me)?|ensena(?:me)?|quiero ver) (?:lo que (?:haces|estas haciendo|piensas|escribes)|como (?:piensas|escribes|trabajas))"
                + "|(?:abre|activa) (?:la ventana de )?salve en directo"))
            return Action.SHOW;
        if (REGEX_5.matcher(t).matches())
            return Action.CLOSE;
        return null;
    }
}
