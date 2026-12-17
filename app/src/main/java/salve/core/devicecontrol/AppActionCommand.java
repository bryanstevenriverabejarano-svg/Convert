package salve.core.devicecontrol;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Órdenes directas del usuario para otras apps: ruta en Maps, música, llamadas y abrir apps.
 *
 * <p>Solo se aplica a lo que el usuario dice o escribe; nunca a texto de páginas, mensajes
 * recibidos ni salida del modelo. Navegar y poner música se hacen al momento (se deshacen solos);
 * llamar siempre pasa por una confirmación en pantalla con el nombre y el número.</p>
 */
public final class AppActionCommand {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("(?iu)^salve[,:]?\\s+");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("^[¿¡]+");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("[.!?¿¡ ]+$");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile("[^0-9]");
    private static final java.util.regex.Pattern REGEX_5 = java.util.regex.Pattern.compile("(?iu)^(?:el|la|los|las)\\s+(?=\\S)");
    private static final java.util.regex.Pattern REGEX_6 = java.util.regex.Pattern.compile("(?iu)(?:(?:mi|tu|la|algo de|un poco de)\\s+)?(?:m[uú]sica|musiquita|algo|canciones|temas)"
            + "|(?:una|alguna|cualquier|otra)\\s+(?:canci[oó]n|tema)(?:\\s+(?:cualquiera|que (?:te|me) guste))?");
    /** «¿Puedes poner…?», «podrías ponerme…»: la misma orden dicha con cortesía. */
    private static final java.util.regex.Pattern POLITE = java.util.regex.Pattern.compile("(?iu)^(?:me\\s+)?(?:puedes|podr[ií]as)\\s+(poner(?:me|nos)?|reproducir|abrir|llamar|buscar)\\b");
    private static final java.util.regex.Pattern REGEX_7 = java.util.regex.Pattern.compile("(?iu)(?:(?:la|las|los|el|mis)\\s+)?(?:compra|tareas|pendientes|deberes|cosas|invitados|contactos|regalos)\\b.*");
    private static final java.util.regex.Pattern REGEX_8 = java.util.regex.Pattern.compile("(?iu).*\\b(?:y|luego|despu[eé]s|que|para)\\b.*");

    /** PLAYLIST: una lista de Spotify; LIKED: «Tus me gusta»; MUSIC_SEARCH: abrir la búsqueda de Spotify. */
    public enum Type { NAVIGATE, MUSIC, PLAYLIST, LIKED, MUSIC_SEARCH, CALL, OPEN_APP }

    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern NAVIGATE = Pattern.compile(
            "^(?:ll[eé]vame|navega|gu[ií]ame|(?:pon|ponme|dame|traza) (?:la |una )?ruta|c[oó]mo (?:llego|voy)|vamos)"
                    + "\\s+(?:a|al|hasta|hacia|para)\\s+(.+)$", FLAGS);
    private static final Pattern NAVIGATE_MAPS = Pattern.compile(
            "^(?:abre|abrir|busca) (?:en )?(?:google )?maps (?:a|al|hacia|hasta|con|para)\\s+(.+)$", FLAGS);
    private static final Pattern MUSIC_CUE = Pattern.compile(
            "^(?:pon|ponme|reproduce|toca|quiero escuchar|escuchar)\\s+(?:(?:la |algo de )?m[uú]sica de|canciones de|la canci[oó]n|"
                    + "algo de|el (?:disco|[aá]lbum))\\s+(.+?)(?:\\s+en spotify)?$", FLAGS);
    private static final Pattern MUSIC_SPOTIFY = Pattern.compile(
            "^(?:pon|ponme|reproduce|toca)\\s+(.+?)\\s+en spotify$", FLAGS);
    /** «pon reggaetón», «ponme algo de salsa», «toca rock en Spotify»: un género, sin «música de». */
    private static final Pattern MUSIC_GENRE = Pattern.compile(
            "^(?:pon|ponme|ponnos|reproduce|toca|quiero escuchar)\\s+(?:(?:un poco de|algo de|m[uú]sica|musiquita)\\s+)?"
                    + "((?:reggaet[oó]n|reguet[oó]n|regaet[oó]n|reggaeton|salsa|bachata|merengue|cumbia|rock(?: and roll)?|pop|jazz|blues|"
                    + "rap|hip hop|trap|techno|tecno|house|electr[oó]nica|flamenco|rumba|m[uú]sica cl[aá]sica|cl[aá]sica|lo-?fi|"
                    + "baladas|rancheras|corridos|dembow|k-?pop|metal|indie|soul|funk|disco|ochentera|de los 80|de los 90|"
                    + "romántica|rom[aá]ntica|relajante|para dormir|para estudiar|para conducir|latina|en espa[nñ]ol)"
                    + "(?:\\s+(?:antiguo|nuevo|de los 2000|cl[aá]sico|actual))?)(?:\\s+en spotify)?$", FLAGS);
    private static final Pattern MUSIC_PLAIN = Pattern.compile(
            "^(?:reproduce|quiero escuchar)\\s+(.+)$", FLAGS);
    /** «pon mi lista Gym», «ponme la playlist Para correr en Spotify», «reproduce mi lista de reproducción Relax». */
    private static final Pattern PLAYLIST = Pattern.compile(
            "^(?:pon|ponme|reproduce|toca|quiero escuchar|abre|dale a)\\s+(?:mi|la|una de mis|mis?)\\s+"
                    + "(?:listas?(?: de reproducci[oó]n| de m[uú]sica)?|playlists?)\\s+(?:(?:de|que se llama|llamada)\\s+)?(.+?)"
                    + "(?:\\s+(?:en|de) spotify)?$", FLAGS);
    /** «pon mis me gusta», «pon las canciones que me gustan», «pon mis favoritas». */
    private static final Pattern LIKED = Pattern.compile(
            "^(?:pon|ponme|reproduce|toca|quiero escuchar|entra en|abre|ve a|vete a)\\s+(mis me gusta|tus me gusta|me gusta|los me gusta|mis favoritas|mis canciones favoritas|"
                    + "mis canciones guardadas|(?:mis|las) canciones que me gustan)(?:\\s+(?:en|de) spotify)?$", FLAGS);
    /** «busca Rosalía en Spotify»: enseñar resultados sin poner nada. */
    private static final Pattern MUSIC_SEARCH = Pattern.compile(
            "^(?:busca|b[uú]scame|encuentra)\\s+(.+?)\\s+en spotify$", FLAGS);
    private static final Pattern CALL = Pattern.compile(
            "^(?:ll[aá]ma(?:le)?|llamar|telefonea)\\s+a\\s+(.+?)(?:\\s+(?:por tel[eé]fono|con (?:el )?altavoz|en altavoz|ahora))?$", FLAGS);
    /** «abre la cámara», «abre WhatsApp», «lanza Spotify». Solo un nombre corto, sin encadenar acciones. */
    private static final Pattern OPEN_APP = Pattern.compile(
            "^(?:abre|abrir|[aá]breme|lanza|inicia|arranca)\\s+(?:(?:la )?(?:app|aplicaci[oó]n) (?:de |del )?)?(.+)$", FLAGS);
    private static final Pattern SPOTIFY_NAMED = Pattern.compile("(?iu)\\bspotify\\b");
    private static final Pattern NUMBER = Pattern.compile("\\+?[0-9][0-9 ()-]{2,19}");

    public final Type type;
    public final String target;

    private AppActionCommand(Type type, String target) { this.type = type; this.target = target; }

    public static AppActionCommand parse(String input) {
        if (input == null || input.length() > 300 || input.indexOf('\n') >= 0) return null;
        String text = REGEX_3.matcher(REGEX_2.matcher(REGEX_1.matcher(AppAliases.normalize(input).trim()).replaceFirst("")).replaceFirst("")).replaceFirst("").trim();
        text = polite(text);
        if (text.isEmpty()) return null;
        AppActionCommand found = match(Type.NAVIGATE, NAVIGATE, text);
        if (found == null) found = match(Type.NAVIGATE, NAVIGATE_MAPS, text);
        if (found == null) found = match(Type.LIKED, LIKED, text);
        if (found == null) found = match(Type.PLAYLIST, PLAYLIST, text);
        if (found == null) found = match(Type.MUSIC_SEARCH, MUSIC_SEARCH, text);
        if (found == null) found = match(Type.MUSIC, MUSIC_CUE, text);
        if (found == null) found = match(Type.MUSIC, MUSIC_GENRE, text);
        if (found == null) found = match(Type.MUSIC, MUSIC_SPOTIFY, text);
        if (found == null) found = match(Type.MUSIC, MUSIC_PLAIN, text);
        if (found == null) found = match(Type.CALL, CALL, text);
        if (found == null) found = match(Type.OPEN_APP, OPEN_APP, text);
        return found;
    }

    /** «puedes ponerme X» → «ponme X»; «podrías llamar a…» → «llama a…». */
    static String polite(String text) {
        Matcher m = POLITE.matcher(text);
        if (!m.find()) return text;
        String verb = m.group(1).toLowerCase(java.util.Locale.ROOT);
        String imperative = verb.startsWith("poner") ? "pon" + verb.substring(5)
                : verb.equals("reproducir") ? "reproduce" : verb.equals("abrir") ? "abre"
                : verb.equals("llamar") ? "llama" : "busca";
        return imperative + text.substring(m.end());
    }

    /** «pon reggaetón», «pon música relajante»: un género, que va a Spotify (no a YouTube). */
    public static boolean isGenreRequest(String input) {
        if (input == null) return false;
        String text = REGEX_3.matcher(REGEX_2.matcher(REGEX_1.matcher(AppAliases.normalize(input).trim()).replaceFirst("")).replaceFirst("")).replaceFirst("").trim();
        return MUSIC_GENRE.matcher(text).matches();
    }

    /** Número marcable tal cual (sin letras); los nombres se buscan en los contactos. */
    public static boolean isPhoneNumber(String target) {
        return target != null && NUMBER.matcher(target.trim()).matches() && REGEX_4.matcher(target).replaceAll("").length() >= 3;
    }

    /** Texto para {@code DISPLAY_NAME LIKE ? ESCAPE '\'}: los comodines del usuario son literales. */
    public static String likeArgument(String name) {
        String escaped = name.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }

    private static AppActionCommand match(Type type, Pattern pattern, String text) {
        Matcher m = pattern.matcher(text);
        if (!m.matches()) return null;
        String target = REGEX_5.matcher(m.group(1).trim()).replaceFirst(type == Type.MUSIC ? "" : "$0");
        if (target.isEmpty() || target.length() > (type == Type.CALL ? 60 : 160)) return null;
        // «pon música en Spotify»: no hay nada que buscar; se pone su música (Tus me gusta), no una canción llamada «música».
        if (type == Type.MUSIC && REGEX_6.matcher(target).matches()
                && SPOTIFY_NAMED.matcher(text).find())
            return new AppActionCommand(Type.LIKED, "Tus me gusta");
        // «pon la lista de la compra / de tareas» no es música.
        if (type == Type.PLAYLIST && REGEX_7.matcher(target).matches()) return null;
        if (type == Type.OPEN_APP && (target.length() > 40 || target.split("\\s+").length > 4
                || REGEX_8.matcher(target).matches())) return null;
        return new AppActionCommand(type, target);
    }
}
