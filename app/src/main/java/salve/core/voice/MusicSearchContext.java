package salve.core.voice;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * El hilo de la música: si Salve acaba de abrir una búsqueda en Spotify («busca reggaetón») y Bryan
 * dice «dale play», quiere que suene ESO, no que se reanude lo último que sonó (su alarma, una lista
 * vieja…). Recuerda la búsqueda abierta unos minutos y, si puede leer la pantalla de Spotify, saca
 * las opciones que se ven para decírselas. Lógica pura para pruebas JVM.
 */
public final class MusicSearchContext {
    /** Pasado este tiempo, «dale play» vuelve a ser reanudar lo que hubiera. */
    public static final long WINDOW_MS = 10L * 60_000L;

    private static String query;
    private static long openedAt;

    private MusicSearchContext() { }

    /** Se abrió una búsqueda de música con estos términos. */
    public static synchronized void opened(String searched, long now) {
        query = searched == null || searched.trim().isEmpty() ? null : searched.trim();
        openedAt = now;
    }

    /** La búsqueda aún pendiente de reproducir, o null. */
    public static synchronized String pending(long now) {
        if (query == null || now - openedAt > WINDOW_MS || now < openedAt) return null;
        return query;
    }

    /** Ya sonó algo (o Bryan movió la música): «dale play» deja de referirse a la búsqueda. */
    public static synchronized void clear() { query = null; }

    private static final Pattern LINE = Pattern.compile("^(?:\\[\\d+\\]\\s*)?(?:Texto|Botón|Campo):\\s*(.+)$");
    /** Tipos de resultado de Spotify (español e inglés), al principio de la línea de detalle. */
    private static final Pattern TYPE = Pattern.compile(
            "^(lista|playlist|canci[oó]n|song|artista|artist|[aá]lbum|album|podcast|episodio|episode|g[eé]nero|genre|perfil|profile)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Etiqueta en una sola línea: «Título, Lista, Spotify» o «Título • Canción • Artista». */
    private static final Pattern INLINE = Pattern.compile("^(.{2,80}?)\\s*(?:,|•|·|-)\\s*(lista|playlist|canci[oó]n|song|artista|artist|[aá]lbum|album|podcast)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Set<String> NOISE = new LinkedHashSet<>(java.util.Arrays.asList(
            "listas", "canciones", "vídeos", "videos", "artistas", "álbumes", "albumes", "podcasts", "géneros y estados de ánimo",
            "inicio", "buscar", "tu biblioteca", "crear", "home", "search", "your library", "create", "premium"));

    /**
     * Opciones visibles en la pantalla de resultados de Spotify, a partir del texto que da el servicio
     * de accesibilidad («Texto: MANSIÓN REGGAETÓN» seguido de «Texto: Lista • Spotify»). Devuelve
     * «Título (tipo)», sin repetir y como mucho {@code max}.
     */
    public static List<String> options(String screen, int max) {
        List<String> labels = new ArrayList<>();
        if (screen != null) for (String raw : screen.split("\n")) {
            Matcher m = LINE.matcher(raw.trim());
            if (m.matches()) labels.add(m.group(1).trim());
        }
        Set<String> out = new LinkedHashSet<>();
        for (int i = 0; i < labels.size() && out.size() < max; i++) {
            String label = labels.get(i);
            Matcher inline = INLINE.matcher(label);
            if (inline.find() && !TYPE.matcher(label).find()) {
                add(out, inline.group(1), inline.group(2));
                continue;
            }
            if (i + 1 < labels.size()) {
                Matcher type = TYPE.matcher(labels.get(i + 1));
                if (type.find() && !TYPE.matcher(label).find()) { add(out, label, type.group(1)); i++; }
            }
        }
        return new ArrayList<>(out);
    }

    private static void add(Set<String> out, String title, String type) {
        String t = title.trim();
        if (t.isEmpty() || t.length() > 80 || NOISE.contains(t.toLowerCase(Locale.ROOT))) return;
        out.add(t + " (" + type.toLowerCase(Locale.ROOT).replace("playlist", "lista").replace("song", "canción")
                .replace("artist", "artista").replace("cancion", "canción") + ")");
    }

    /** Lo que dice Salve tras abrir la búsqueda, con las opciones si las pudo leer. */
    public static String afterSearch(String searched, List<String> options) {
        if (options == null || options.isEmpty())
            return "Dime «dale play» y pongo «" + searched + "», o pídeme una lista, canción o artista concreto.";
        return "En la búsqueda de «" + searched + "» veo: " + String.join(", ", options)
                + ". ¿Cuál pongo? Si me dices «dale play», pongo «" + searched + "».";
    }
}
