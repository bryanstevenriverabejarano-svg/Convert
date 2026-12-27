package salve.core.cognition;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/** Explicit sentence limits requested by the user, not a general conciseness policy. */
public final class ResponseFormatDirective {
    private ResponseFormatDirective() { }
    private static final String COUNT = "(una?|dos|tres|cuatro|cinco|[1-5])";
    private static final String UNIT = "(?:frases?|oracion(?:es)?)";
    private static final String LIMIT = "(?:como maximo|maximo|no mas de|hasta)";
    private static final String TRAIL = "(?:\\s*[,;]?\\s*(?:solo conversemos|nada mas|por favor|sin mas|sin extenderte))*[.!?]*\\s*$";
    // A standalone final instruction, not a phrase the user mentioned inside the topic.
    private static final Pattern SUFFIX = Pattern.compile(
            "(?:^|[.!?;]\\s*)(?:en\\s+)?(?:(solo|solamente|exactamente|" + LIMIT + ")\\s+)?"
            + COUNT + "\\s+" + UNIT + TRAIL);
    private static final Pattern DIRECT = Pattern.compile(
            "(?:^|[.!?;]\\s*)(?:responde|contestame|contesta|resume|resumeme|dilo|explicamelo|explicame|explica|dime)"
            + "\\s+(?:(?:brevemente|directamente|solo|solamente|exactamente|en)\\s+)*"
            + "(?:(" + LIMIT + ")\\s+)?" + COUNT + "\\s+" + UNIT + TRAIL);

    private static final Pattern INLINE_SUFFIX = Pattern.compile(
            ",\\s*en\\s+(?:(solo|solamente|exactamente|" + LIMIT + ")\\s+)?"
            + COUNT + "\\s+" + UNIT + TRAIL);

    public static String instruction(String input) {
        String q = FastText.foldWords(input);
        if (q.length() > 1600) return null;
        Matcher match = SUFFIX.matcher(q);
        if (!match.find()) {
            match = DIRECT.matcher(q);
            if (!match.find()) {
                match = INLINE_SUFFIX.matcher(q);
                if (!match.find()) return null;
            }
        }
        String qualifier = match.group(1), count = match.group(2);
        int n;
        switch (count) {
            case "un": case "una": case "1": n = 1; break;
            case "dos": case "2": n = 2; break;
            case "tres": case "3": n = 3; break;
            case "cuatro": case "4": n = 4; break;
            default: n = 5;
        }
        boolean maximum = qualifier != null && qualifier.matches(LIMIT);
        return (maximum ? "Como máximo " : "Exactamente ") + n
                + (n == 1 ? " frase completa" : " frases completas")
                + "; responde la petición concreta dentro del límite.";
    }
}
