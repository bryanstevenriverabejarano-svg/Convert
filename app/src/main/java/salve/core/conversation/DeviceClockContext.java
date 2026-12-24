package salve.core.conversation;

import java.text.Normalizer;
import java.time.Clock;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/** A current device observation, independent of the model and of any declared location. */
public final class DeviceClockContext {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[¿?¡!.,]");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("^por favor ");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile(" por favor$");

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ROOT);
    private static final Pattern TIME_QUESTION = Pattern.compile(
            "(?:que hora es(?: ahora)?|que hora tienes|dime la hora(?: actual)?|hora actual"
                    + "|que hora marca (?:el movil|el telefono)|que hora es en (?:el movil|el telefono))");
    private static final Pattern DATE_QUESTION = Pattern.compile(
            "(?:que fecha es(?: hoy)?|que dia es hoy|que dia es|a que dia estamos"
                    + "|en que fecha estamos|dime la fecha(?: de hoy)?|fecha actual|cual es la fecha de hoy)");

    private final Clock clock;
    private final Supplier<ZoneId> deviceZone;

    public DeviceClockContext() {
        this(Clock.systemUTC(), ZoneId::systemDefault);
    }

    /** Re-evaluates the zone on each observation so a device timezone change is respected. */
    public DeviceClockContext(Clock clock, Supplier<ZoneId> deviceZone) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.deviceZone = Objects.requireNonNull(deviceZone, "deviceZone");
    }

    public String promptContext() {
        ZonedDateTime now = now();
        if (now == null) return "RELOJ DEL DISPOSITIVO: lectura no disponible; no inventes la hora ni la zona.";
        return "RELOJ DEL DISPOSITIVO: " + DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(now)
                + "; zona configurada=" + now.getZone().getId() + ". "
                + "Fuente: reloj y configuración horaria del teléfono, no una consulta de internet. "
                + "Es la hora del dispositivo; no demuestra la ubicación del usuario ni la hora de otra ciudad. "
                + "No deduzcas una zona horaria de una ubicación declarada sin una conversión verificada.";
    }

    /** Null leaves contextual, compound, event and other-location questions to the conversation. */
    public String directReply(String input) {
        String question = normalize(input);
        boolean time = TIME_QUESTION.matcher(question).matches();
        boolean date = DATE_QUESTION.matcher(question).matches();
        if (!time && !date) return null;
        ZonedDateTime now = now();
        if (now == null) return "No pude leer el reloj o la zona horaria del teléfono.";
        String source = " (zona " + now.getZone().getId() + ", " + offsetLabel(now) + ").";
        return time ? "Según el reloj del teléfono, son las " + TIME.format(now) + source
                : "Según el calendario del teléfono, hoy es " + DATE.format(now) + source;
    }

    private ZonedDateTime now() {
        try { return clock.instant().atZone(Objects.requireNonNull(deviceZone.get(), "deviceZone value")); }
        catch (RuntimeException unavailable) { return null; }
    }

    private static String offsetLabel(ZonedDateTime now) {
        String offset = now.getOffset().getId();
        return offset.equals("Z") ? "UTC+00:00" : "UTC" + offset;
    }

    private static String normalize(String input) {
        if (input == null) return "";
        return REGEX_3.matcher(REGEX_2.matcher(FastText.collapseSpaces(REGEX_1.matcher(FastText.stripMarks(Normalizer.normalize(input.toLowerCase(Locale.ROOT), Normalizer.Form.NFD))).replaceAll(" ")).trim()).replaceFirst("")).replaceFirst("");
    }
}
