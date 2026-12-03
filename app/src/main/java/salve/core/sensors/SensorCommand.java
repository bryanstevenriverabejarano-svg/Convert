package salve.core.sensors;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/** Explicit, bounded access to physical measurements; never an emotion inference. */
public final class SensorCommand {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[.!]+$");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("^¿\\s*");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("\\s*\\?$");

    public enum Action { START, STOP, STATUS }
    public final Action action;
    public final long durationMillis;
    private SensorCommand(Action action, long durationMillis) {
        this.action = action; this.durationMillis = durationMillis;
    }
    private static final Pattern START = Pattern.compile(
            "^activa (?:tus )?sensores(?: (?:durante )?(30|60) segundos)?$");

    public static SensorCommand parse(String input) {
        if (input == null || input.length() > 200) return null;
        String text = FastText.collapseSpaces(FastText.stripMarks(Normalizer.normalize(input.trim(), Normalizer.Form.NFD))
                .toLowerCase(Locale.ROOT));
        // ASR may append declarative punctuation. Keep question marks intact so
        // asking about activation never authorizes a hardware session.
        text = REGEX_1.matcher(text).replaceFirst("").trim();
        Matcher start = START.matcher(text);
        if (start.matches()) return new SensorCommand(Action.START,
                start.group(1) == null ? 30_000L : Long.parseLong(start.group(1)) * 1000L);
        if (text.equals("desactiva tus sensores") || text.equals("desactiva sensores")
                || text.equals("deten sensores")) return new SensorCommand(Action.STOP, 0);
        String statusText = REGEX_3.matcher(REGEX_2.matcher(text).replaceFirst("")).replaceFirst("").trim();
        if (statusText.equals("estado de los sensores") || statusText.equals("consultar sensores")
                || statusText.equals("que percibes ahora")) return new SensorCommand(Action.STATUS, 0);
        return null;
    }
}
