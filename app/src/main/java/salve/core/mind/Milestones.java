package salve.core.mind;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.function.LongSupplier;
import salve.core.text.FastText;

/**
 * Sus hitos: momentos que Bryan marca como importantes («guarda este dibujo, es el mejor que has
 * hecho») y que recuerda siempre, con la fecha y lo que él dijo. Un dibujo guardado conserva su
 * clave, así que puede volver a enseñarlo tal cual. Se le recuerdan en su modelo de sí misma.
 */
public final class Milestones {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile(".*\\b(primer|primero|primera)\\b.*");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile(".*\\bescena\\b.*");
    // A real archive operation requires a direct command, not the occurrence of a verb
    // and a deictic word somewhere in an unrelated (possibly hypothetical) sentence.
    private static final String REQUEST_PREFIX = "^(?:(?:salve|por favor|porfa) )*";
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile(REQUEST_PREFIX
            + "(?:(?:puedes|podrias) (?:guardar|conservar)|guarda|guardame|conserva|recuerda|no olvides) "
            + "(?:siempre )?(?:(?:(?:este|ese|el|mi|tu|ultimo|un) (?:ultimo )?)?dibujo|esto|este|eso|lo)\\b.*");
    private static final java.util.regex.Pattern POLITE_REQUEST = java.util.regex.Pattern.compile(REQUEST_PREFIX
            + "(?:puedes|podrias) (?:guardar|conservar)\\b.*");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile(".*\\b(foto|recuerdo de|mi nombre)\\b.*");
    private static final java.util.regex.Pattern REGEX_5 = java.util.regex.Pattern.compile(REQUEST_PREFIX + "(?:este|ese) dibujo es (muy )?(importante|especial)\\b.*");
    private static final java.util.regex.Pattern REGEX_6 = java.util.regex.Pattern.compile(REQUEST_PREFIX + "(?:guardalo|guardala|recuerdalo)\\b.*\\b(importante|especial|hito)\\b.*");
    private static final java.util.regex.Pattern REGEX_7 = java.util.regex.Pattern.compile(".*\\b(cuales son|que) (tus hitos|dibujos has guardado)\\b.*");
    private static final java.util.regex.Pattern REGEX_8 = java.util.regex.Pattern.compile("[a-z0-9]{2,32}( \\d{1,2}){4}");
    private static final java.util.regex.Pattern REGEX_9 = java.util.regex.Pattern.compile("[¿?¡!.,;:«»\"]+");

    public static final class Milestone {
        public long at;
        public String kind;       // "dibujo"
        public String title;      // «reloj, tijeras, cinta y un libro»
        public String note;       // «mi primer dibujo de una escena real»
        public String said;       // lo que dijo Bryan al guardarlo
        public String sceneKey;   // clave histórica del tema/plano; mutable en el repertorio
        public String archiveKey; // copia inmutable; null para hitos antiguos sin versión acreditada
    }

    private static final Gson GSON = new Gson();
    private static final int MAX = 200;
    private static final String[] MONTHS = {"enero", "febrero", "marzo", "abril", "mayo", "junio", "julio",
            "agosto", "septiembre", "octubre", "noviembre", "diciembre"};
    private final SelfModelJournal.Store store;
    private final LongSupplier clock;
    private List<Milestone> list;
    private boolean readFailed;

    public Milestones(SelfModelJournal.Store store, LongSupplier clock) {
        this.store = store; this.clock = clock;
        try {
            String raw = store.read();
            list = raw == null ? null : GSON.fromJson(raw, new TypeToken<ArrayList<Milestone>>() { }.getType());
            if (raw != null && (list == null || list.stream().anyMatch(java.util.Objects::isNull))) readFailed = true;
        } catch (Exception damaged) { list = null; readFailed = true; }
        if (list == null || readFailed) list = new ArrayList<>();
    }

    /** ¿Ya hay algún dibujo guardado de este tipo (con plano de escena, o normal)? */
    public synchronized boolean hasDrawing(boolean scene) {
        for (Milestone m : list) if ("dibujo".equals(m.kind) && isSceneKey(m.sceneKey) == scene) return true;
        return false;
    }

    /** Guarda un dibujo como hito. Si ya estaba guardado (misma clave), no lo repite. @return el hito */
    public synchronized Milestone saveDrawing(String title, String sceneKey, String said) {
        for (Milestone m : list) if ("dibujo".equals(m.kind) && sceneKey != null && sceneKey.equals(m.sceneKey)) return m;
        boolean scene = isSceneKey(sceneKey);
        Milestone m = new Milestone();
        m.at = clock.getAsLong(); m.kind = "dibujo"; m.title = title == null ? "" : title.trim();
        m.sceneKey = sceneKey; m.said = said == null ? "" : clip(said.trim(), 200);
        m.note = !hasDrawing(scene) ? (scene ? "mi primer dibujo de una escena real, hecho a partir de una foto" : "mi primer dibujo guardado")
                : (scene ? "un dibujo de una escena real" : "un dibujo que Bryan quiso guardar");
        list.add(m);
        while (list.size() > MAX) list.remove(0);
        save();
        return m;
    }

    public static final class ArchivedDrawing {
        public final Milestone milestone;
        public final boolean created;
        ArchivedDrawing(Milestone milestone, boolean created) { this.milestone = milestone; this.created = created; }
    }

    /** Save only a verified archive reference. A different drawing of the same subject gets its own hito. */
    public synchronized ArchivedDrawing saveArchivedDrawing(String title, String sceneKey, String archiveKey, String said) {
        return saveArchivedDrawing(title,sceneKey,archiveKey,said,false);
    }
    public synchronized ArchivedDrawing saveArchivedColoredDrawing(String title, String sceneKey, String archiveKey, String said) {
        return saveArchivedDrawing(title,sceneKey,archiveKey,said,true);
    }
    private ArchivedDrawing saveArchivedDrawing(String title, String sceneKey, String archiveKey, String said, boolean colored) {
        if (readFailed || !salve.sketch.SavedSketchScenes.isKey(archiveKey)) return null;
        for (Milestone existing : list)
            if ("dibujo".equals(existing.kind) && archiveKey.equals(existing.archiveKey))
                return new ArchivedDrawing(existing, false);
        if (list.size() >= MAX) return null; // never evict a saved drawing to make room
        boolean scene = isSceneKey(sceneKey);
        Milestone m = new Milestone();
        m.at = clock.getAsLong(); m.kind = "dibujo"; m.title = title == null ? "" : title.trim();
        m.sceneKey = sceneKey; m.archiveKey = archiveKey; m.said = said == null ? "" : clip(said.trim(), 200);
        m.note = colored ? "una versión coloreada de contorno verificado que Bryan autorizó conservar"
                : !hasDrawing(scene) ? (scene ? "mi primer dibujo de una escena real, hecho a partir de una foto" : "mi primer dibujo guardado")
                : (scene ? "un dibujo de una escena real" : "un dibujo que Bryan quiso guardar");
        List<Milestone> next = new ArrayList<>(list);
        next.add(m);
        try {
            store.write(GSON.toJson(next));
            if (colored) {
                // Check the persisted milestone itself before announcing it, not only the archive.
                List<Milestone> persisted = GSON.fromJson(store.read(), new TypeToken<ArrayList<Milestone>>() { }.getType());
                if (persisted == null || persisted.stream().noneMatch(entry -> entry != null
                        && archiveKey.equals(entry.archiveKey) && m.title.equals(entry.title)
                        && m.note.equals(entry.note) && m.at == entry.at)) return null;
            }
        } catch (Exception failed) { return null; }
        list = next;
        return new ArchivedDrawing(m, true);
    }

    public synchronized List<Milestone> all() { return Collections.unmodifiableList(new ArrayList<>(list)); }

    /** El dibujo guardado que encaja con la petición: el primero de escena, el primero, o el último. */
    public synchronized Milestone findDrawing(String request) {
        String t = normalize(request);
        List<Milestone> drawings = new ArrayList<>();
        for (Milestone m : list) if ("dibujo".equals(m.kind)) drawings.add(m);
        boolean colored = t.matches(".*\\b(?:dibujo de color|dibujo coloreado|dibujo pintado|dibujo a color)\\b.*");
        if (colored) drawings.removeIf(m -> m.note == null || !m.note.startsWith("una versión coloreada de contorno verificado"));
        if (drawings.isEmpty()) return null;
        boolean first = REGEX_1.matcher(t).matches();
        boolean scene = REGEX_2.matcher(t).matches();
        if (scene) for (Milestone m : drawings) if (isSceneKey(m.sceneKey)) { if (first) return m; }
        if (scene) for (int i = drawings.size() - 1; i >= 0; i--) if (isSceneKey(drawings.get(i).sceneKey)) return drawings.get(i);
        // Por nombre: «tu dibujo del reloj». Si pide la primera versión, buscar desde la más antigua.
        for (int offset = 0; offset < drawings.size(); offset++) {
            Milestone m = drawings.get(first ? offset : drawings.size() - 1 - offset);
            for (String w : normalize(m.title).split("[^a-z0-9ñ]+")) if (w.length() >= 4 && t.contains(w)) return m;
        }
        return first ? drawings.get(0) : drawings.get(drawings.size() - 1);
    }

    /** Para su modelo de sí misma (lo tiene presente en la conversación). Vacío si no hay hitos. */
    public synchronized String forPrompt(int max) {
        if (list.isEmpty()) return "";
        StringBuilder b = new StringBuilder("MIS_HITOS (momentos que Bryan marcó como importantes; recuérdalos como tuyos): ");
        int from = Math.max(0, list.size() - max);
        for (int i = from; i < list.size(); i++) {
            Milestone m = list.get(i);
            b.append(i == from ? "" : "; ").append(date(m.at)).append(": ").append(m.note).append(" («").append(clip(m.title, 50)).append("»)")
                    .append(m.said.isEmpty() ? "" : ", Bryan dijo: «" + clip(m.said, 80) + "»")
                    .append(m.archiveKey == null ? " (sin versión exacta acreditada)" : " (referencia a copia local; comprobar disponibilidad)");
        }
        return b.append('.').toString();
    }

    /** Lo que dice al guardarlo, en primera persona. */
    public static String confirmation(Milestone m) {
        return "Guardado como uno de mis hitos: " + m.note + " («" + m.title + "»), el " + date(m.at)
                + (m.archiveKey != null ? ". Conservé una copia exacta local de este dibujo. Para verla, pídeme «enséñame "
                        : ". Conservo el registro del hito; su clave histórica no acredita una versión exacta. Pídeme «enséñame ")
                + (m.note.startsWith("mi primer dibujo de una escena") ? "mi primer dibujo de una escena" : "ese dibujo") + "».";
    }

    // ── Frases ───────────────────────────────────────────────────────────────

    /** «Guarda este dibujo», «guárdalo, es importante», «este dibujo es importante», «recuerda este dibujo»… */
    public static boolean asksToSaveDrawing(String input) {
        if (input == null || input.trim().matches("(?s)^[«\\\"“‘'].*")) return false;
        String t = normalize(input);
        // Keep polite explicit save requests; ordinary questions and quoted requests cannot write.
        if (input.contains("?") && !POLITE_REQUEST.matcher(t).matches()
                && !FastText.foldWords(input).matches(".*\\b(?:vale|de acuerdo)\\?\\s*$")) return false;
        return t.length() < 220 && (REGEX_3.matcher(t).matches()
                && !REGEX_4.matcher(t).matches()
                || REGEX_5.matcher(t).matches()
                || REGEX_6.matcher(t).matches());
    }

    /** A later direct command is required to preserve a verified painted temporary
     * creation. Praise, relative questions, and "no guardes" are never authorization. */
    public static boolean explicitPaintedSave(String input) {
        if(!asksToSaveDrawing(input))return false;
        String t=normalize(input);
        if(t.matches(".*\\b(?:no (?:lo |la )?guardes|sin guardar|no (?:lo |la )?almacenes|no lo recuerdes)\\b.*"))return false;
        String target="(?:(?:este|ese|el|mi|tu|ultimo) (?:ultimo )?)?dibujo(?: coloreado| pintado| de color| a color)?";
        String suffix="(?: como hito| en (?:tus |los )?recuerdos| como hito en (?:tus |los )?recuerdos)?";
        return t.matches(REQUEST_PREFIX+"(?:guarda|guardame|conserva|(?:puedes|podrias) (?:guardar|conservar)) "+target+suffix+"(?: por favor)?")
                || t.matches(REQUEST_PREFIX+"(?:guardalo|guardala) como hito(?: por favor)?");
    }

    /** «Enséñame tu primer dibujo de escena», «muéstrame tus dibujos guardados», «tus hitos»… */
    public static boolean asksToShowDrawing(String input) {
        String t = normalize(input);
        return t.matches(".*\\b(ensename|muestrame|enseñame|vuelve a ensenar|ensenarme|ver)\\b.*\\b(primer dibujo|dibujos? guardados?|dibujo importante|ese dibujo|version guardada|"
                + "tus hitos|tu hito|dibujo de (la|una) escena|dibujo de color|dibujo coloreado|dibujo pintado|dibujo a color|mejor dibujo)\\b.*")
                || REGEX_7.matcher(t).matches();
    }

    /** Una clave de dibujo con plano («taza 62 50 72 66+…»): un dibujo de una escena real. */
    static boolean isSceneKey(String key) {
        return key != null && REGEX_8.matcher(key.split("\\+")[0].trim()).matches();
    }

    static String date(long ms) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("Europe/Madrid"));
        c.setTimeInMillis(ms);
        return c.get(Calendar.DAY_OF_MONTH) + " de " + MONTHS[c.get(Calendar.MONTH)] + " de " + c.get(Calendar.YEAR);
    }

    private static String clip(String s, int max) {
        String t = s == null ? "" : FastText.collapseSpaces(s).trim();
        return t.length() <= max ? t : t.substring(0, max - 1) + "…";
    }

    static String normalize(String s) {
        return FastText.foldWords(s, REGEX_9);
    }

    private void save() {
        try { store.write(GSON.toJson(list)); } catch (Exception ignored) { /* best effort */ }
    }
}
