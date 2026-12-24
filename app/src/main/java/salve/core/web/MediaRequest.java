package salve.core.web;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * «Pon música de Queen», «ponme Bohemian Rhapsody en YouTube», «busca tutoriales de Java en
 * YouTube». Solo se reconoce cuando hay una señal clara de vídeo o música, para no confundirlo
 * con «pon una alarma» o «pon mi huella».
 */
public final class MediaRequest {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("(?:la |el |mi |tu |tus |te )?(?:alarma|huella|temporizador|recordatorio|cara|voz|mente|camara)\\b.*");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("(?:tu|tus|te|mi|mis) .*");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("^(?:de|del|a|al) ");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile(" (?:por favor|porfa|ya|ahora)$");
    private static final java.util.regex.Pattern REGEX_5 = java.util.regex.Pattern.compile("[¿?¡!.,;:\"«»]");
    private static final java.util.regex.Pattern REGEX_6 = java.util.regex.Pattern.compile("^salve ");
    private static final java.util.regex.Pattern REGEX_7 = java.util.regex.Pattern.compile("^(?:puedes|podrias) ");

    // Expresiones fijas compiladas una sola vez (antes se recompilaban en cada llamada).
    private static final java.util.regex.Pattern YOUTUBE_ID_PATTERN =
            java.util.regex.Pattern.compile("[?&]v=([A-Za-z0-9_-]{11})");

    public final String query;
    /** true: reproducir el primer resultado; false: mostrar los resultados. */
    public final boolean autoplay;

    private MediaRequest(String query, boolean autoplay) { this.query = query; this.autoplay = autoplay; }

    private static final Pattern YOUTUBE_SEARCH = Pattern.compile(
            "^(?:busca(?:me)?|encuentra|mira) (?:en youtube )?(.+?)(?: en youtube)$|^busca en youtube (.+)$");
    private static final Pattern PLAY = Pattern.compile(
            "^(?:pon(?:me|nos)?|reproduce|reproduceme|toca|quiero (?:escuchar|oir|ver)|escuchemos|dale a) "
                    + "(?:(?:un poco de|algo de|la|el|una|un) )?(?:(musica|cancion|canciones|tema|video|videos|playlist|lista)(?: de| del)? )?"
                    + "(.+?)(?: (?:en|por|desde) youtube)?$");

    public static MediaRequest parse(String input) {
        if (input == null || input.length()>500 || input.codePoints().anyMatch(c->Character.isISOControl(c)||Character.getType(c)==Character.FORMAT)) return null;
        String raw=input.trim();
        if(raw.contains("?")||raw.contains("¿")||raw.startsWith("\"")||raw.startsWith("«")||
                raw.startsWith("“")||raw.startsWith("'")||raw.startsWith("`")) return null;
        String text = normalize(salve.core.devicecontrol.AppAliases.normalize(input));
        if (text.isEmpty()) return null;
        // «pon música en Spotify» (o «spoty fay» dictado) es de Spotify, no de YouTube.
        if (text.contains("spotify") && !text.contains("youtube")) return null;
        // «pon reggaetón», «pon música relajante»: un género va a Spotify (AppActionCommand), no a YouTube.
        if (!text.contains("youtube") && salve.core.devicecontrol.AppActionCommand.isGenreRequest(input)) return null;
        // El dictado a veces junta «pon te arrepentirás» en «ponte arrepentirás»: con YouTube es un título.
        if (text.startsWith("ponte ") && text.contains("youtube")) text = "pon te " + text.substring(6);
        Matcher search = YOUTUBE_SEARCH.matcher(text);
        if (search.matches()) {
            String q = clean(search.group(1) != null ? search.group(1) : search.group(2));
            return q.isEmpty() ? null : new MediaRequest(q, false);
        }
        Matcher play = PLAY.matcher(text);
        if (!play.matches()) return null;
        boolean youtube = text.contains("youtube");
        boolean music = play.group(1) != null || text.startsWith("reproduce") || text.startsWith("quiero escuchar")
                || text.startsWith("escuchemos") || text.startsWith("toca ");
        String q = clean(play.group(2));
        // «te/tu/mi …» suele ser otra cosa («ponte guapa», «pon tu voz»), salvo que pida YouTube o diga
        // «canción/música…»: entonces es un título («Te arrepentirás», «Tu falta de querer», «Mi gente»).
        boolean explicitMedia = youtube || play.group(1) != null;
        if ((!youtube && !music) || q.isEmpty() || REGEX_1.matcher(q).matches()
                || (!explicitMedia && REGEX_2.matcher(q).matches())) return null;
        // «pon la lista/playlist X» sin YouTube es una lista de Spotify (AppActionCommand.PLAYLIST).
        if (!youtube && play.group(1) != null && (play.group(1).equals("lista") || play.group(1).equals("playlist"))) return null;
        if (play.group(1) != null && play.group(1).startsWith("musica") && !q.isEmpty()) q = "música " + q;
        return new MediaRequest(q, true);
    }

    public String searchUrl() { return searchUrl(query); }

    public static String searchUrl(String query) {
        try { return "https://m.youtube.com/results?search_query=" + URLEncoder.encode(query.trim(), StandardCharsets.UTF_8.name()); }
        catch (java.io.UnsupportedEncodingException impossible) { throw new AssertionError(impossible); }
    }

    /** Identificador de vídeo de un enlace /watch?v=… de YouTube, o null. */
    public static String videoId(String href) {
        if (href == null) return null;
        try {
            java.net.URI uri = java.net.URI.create(href);
            if (uri.isAbsolute()) {
                if (!salve.core.NetworkResourcePolicy.validateKnowledgeUrl(href).allowed) return null;
                String host = uri.getHost().toLowerCase(Locale.ROOT);
                if (!host.equals("www.youtube.com") && !host.equals("m.youtube.com") && !host.equals("youtube.com")) return null;
            } else if (uri.getRawAuthority() != null || !href.startsWith("/watch?")) return null;
            if (!"/watch".equals(uri.getPath())) return null;
            String found = null;
            if (uri.getRawQuery() == null) return null;
            for (String part : uri.getRawQuery().split("&")) {
                if (!part.startsWith("v=")) continue;
                if (found != null || !part.substring(2).matches("[A-Za-z0-9_-]{11}")) return null;
                found = part.substring(2);
            }
            return found;
        } catch (RuntimeException invalid) { return null; }
    }

    private static String clean(String value) {
        return value == null ? "" : REGEX_4.matcher(REGEX_3.matcher(value).replaceAll("")).replaceAll("").trim();
    }

    private static String normalize(String value) {
        return value == null ? "" : REGEX_7.matcher(REGEX_6.matcher(FastText.collapseSpaces(REGEX_5.matcher(FastText.stripMarks(Normalizer.normalize(value.toLowerCase(Locale.ROOT), Normalizer.Form.NFD))).replaceAll(" ")).trim()).replaceFirst("")).replaceFirst("");
    }
}
