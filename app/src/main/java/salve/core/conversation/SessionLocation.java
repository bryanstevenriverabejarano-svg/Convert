package salve.core.conversation;

import java.time.Instant;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/** A user declaration, never geolocation or a long-term residence/profile fact. */
final class SessionLocation {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[\\p{L}\\p{N} ,'-]+");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("[.!]+$");

    static final long TTL_MILLIS = 2 * 60 * 60 * 1000L;
    private static final Pattern DECLARATION = Pattern.compile(
            "^(?:(?:no,|correcci[oó]n,?|en realidad,?)\\s+)?(?:ahora\\s+)?"
                    + "(?:estoy en|mi ubicaci[oó]n (?:actual )?es)\\s+(.+)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    // A compound correction must begin with a direct negative declaration and
    // contain a separate direct positive declaration, not a quoted/conditional one.
    private static final Pattern CORRECTION = Pattern.compile(
            "^(?:ya\\s+)?(?:no\\s+estoy\\s+en|mi\\s+ubicaci[oó]n\\s+ya\\s+no\\s+es)\\s+"
                    + "[^.!?;\\n]+?(?:[,;.]\\s*|\\s+sino\\s+)((?:ahora\\s+)?(?:estoy en|mi ubicaci[oó]n (?:actual )?es)\\s+.+)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern NON_LOCATION = Pattern.compile(
            "^(?:(?:el|la|un|una)\\s+)?(?:desacuerdo|acuerdo|contra|favor|proceso|estado|condiciones|condicion|contacto|"
                    + "relacion|busca|busqueda|espera|duda|dudas|problemas|peligro|deuda|tratamiento|"
                    + "terapia|recuperacion|shock|forma|paz|guerra|crisis|depresion|silencio|"
                    + "lo cierto|lo correcto|lo mismo|ello|eso|error|situacion|relacion)\\b.*");
    private static final Pattern RELEVANT = Pattern.compile(
            ".*\\b(?:donde estoy|donde me encuentro|mi ubicacion|mi localizacion|ubicacion actual|"
                    + "ubicacion declarada)\\b.*");
    private static final Pattern LOCAL_TIME = Pattern.compile(
            ".*\\b(?:que hora|que fecha|que dia)\\b.*\\b(?:aqui|alli|donde estoy)\\b.*");

    private final String place;
    private final long declaredAt;

    private SessionLocation(String place, long declaredAt) {
        this.place = place;
        this.declaredAt = declaredAt;
    }

    static SessionLocation fromUser(String input, long nowMillis) {
        if (input == null || nowMillis < 0) return null;
        // Capture a leading declarative sentence, including "Estoy en Quito. ¿Qué hora es?".
        // Questions, quotes, conditions and indirect reports cannot create a location.
        String directInput = input.trim();
        Matcher correction = CORRECTION.matcher(directInput);
        if (correction.matches()) directInput = correction.group(1).trim();
        String firstSentence = directInput.split("[.!\\n]|,\\s*[¿?]", 2)[0].trim();
        if (firstSentence.indexOf('?') >= 0 || firstSentence.indexOf('¿') >= 0) return null;
        Matcher match = DECLARATION.matcher(firstSentence);
        if (!match.matches()) return null;
        String place = match.group(1).trim();
        if (place.isEmpty() || place.length() > 120 || !REGEX_1.matcher(place).matches()) return null;
        String normalized = normalize(place);
        if (NON_LOCATION.matcher(normalized).matches()
                || normalized.matches(".*\\b(?:porque|pero|aunque|si|cuando|que|donde|cuanto|como|"
                    + "y (?:ahora|quiero|necesito|son|tengo|estoy))\\b.*")) return null;
        return new SessionLocation(place, nowMillis);
    }

    static boolean relevantTo(String query) {
        String text = normalize(query);
        return RELEVANT.matcher(text).matches() || LOCAL_TIME.matcher(text).matches()
                || fromUser(query, 0L) != null;
    }

    boolean isCurrent(long nowMillis) {
        // A wall-clock correction backwards invalidates the observation rather than extending it.
        return nowMillis >= declaredAt && nowMillis - declaredAt < TTL_MILLIS;
    }

    boolean isDeniedBy(String input) {
        String declaration = REGEX_2.matcher(normalize(input)).replaceAll("").trim();
        String oldPlace = normalize(place);
        for (String prefix : new String[]{"no estoy en ", "ya no estoy en ", "mi ubicacion ya no es "}) {
            String denied = prefix + oldPlace;
            if (declaration.equals(denied)) return true;
            if (declaration.startsWith(denied)) {
                String suffix = declaration.substring(denied.length());
                // Invalidate even when no new location is sufficiently certain.
                if (suffix.matches("^[,;.!].*") || suffix.matches("^ (?:sino|ahora|pero)\\b.*")) return true;
            }
        }
        return false;
    }

    String promptContext() {
        return "UBICACIÓN TEMPORAL DECLARADA: «" + place + "». "
                + "Fuente: declaración directa del usuario en esta sesión; recibida "
                + Instant.ofEpochMilli(declaredAt) + "; válida como contexto durante un máximo de 2 horas. "
                + "Es un dato proporcionado por el usuario, no una lectura GPS ni una residencia permanente. "
                + "No determina por sí solo la zona horaria ni confirma que el usuario siga allí.";
    }

    private static String normalize(String value) {
        return FastText.foldWords(value);
    }
}
