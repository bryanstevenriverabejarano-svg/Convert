package salve.core.memory;

import java.text.Normalizer;
import java.util.Locale;

/** Explicit cloud control is not a public web query or an invented model action. */
public final class CloudMemoryCommand {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("^salve ");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile(" por favor$");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("(?:recupera|restaura|sincroniza) (?:tus |los |mis )?recuerdos(?: (?:de|desde|con) (?:la nube|pcloud))?");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile("(?:estado de (?:tus |los |mis )?recuerdos|estado de (?:la nube|pcloud)|como va (?:la sincronizacion|la recuperacion))");
    private static final java.util.regex.Pattern REGEX_5 = java.util.regex.Pattern.compile(".*\\b(p ?cloud|la nube)\\b.*");
    private static final java.util.regex.Pattern REGEX_6 = java.util.regex.Pattern.compile(".*\\b(recuerdo|recuerdos|memoria|memorias|recuerdas)\\b.*");

    public enum Action { RESTORE, STATUS, ASK }
    private CloudMemoryCommand() { }
    public static Action parse(String input) {
        // Con erratas de teclado corregidas («rexupera tus recuerdos»).
        String text = REGEX_2.matcher(REGEX_1.matcher(TypoTolerantText.forRouting(input).replace('ñ', 'n')).replaceFirst("")).replaceFirst("");
        // Fuzzy routing strips punctuation. Never infer mutation from a question or quotation.
        if (REGEX_3.matcher(text).matches() && input != null
                && !input.matches("(?s).*[¿?«»“”\"].*")
                && input.codePoints().noneMatch(Character::isISOControl)) return Action.RESTORE;
        if (REGEX_4.matcher(text).matches()) return Action.STATUS;
        // Preguntas sobre recuerdos de la nube («¿y el primer recuerdo que tienes en p cloud?»):
        // si pCloud no está conectada en esta instalación, hay que decirlo en vez de responder
        // con los recuerdos locales como si fueran toda la historia.
        if (REGEX_5.matcher(text).matches() && REGEX_6.matcher(text).matches()) return Action.ASK;
        return null;
    }
}
