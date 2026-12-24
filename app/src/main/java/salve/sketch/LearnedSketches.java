package salve.sketch;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import salve.core.text.FastText;

/**
 * Lo que Salve ha aprendido a dibujar: de una foto ("esto es un mueble"), de un dibujo hecho con el
 * dedo, o compuesto por ella misma. Se guarda en files/sketch/learned.json y se suma a su repertorio.
 * Sin rutas ni código: sólo nombres y líneas en el lienzo 0..1000.
 */
public final class LearnedSketches {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[.,;:!?¡¿\"«»]+");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("^(un|una|unos|unas|el|la|los|las|mi|mis|tu|tus|este|esta|ese|esa)\\s+");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("[^a-z0-9]");

    public static final int MAX_MOTIFS = 80, MAX_POINTS = 2600;
    private final File file;
    private final java.util.function.BooleanSupplier access;
    private List<SketchLibrary.Motif> cache;
    private boolean readOnly;
    private static final long MAX_BYTES = 8_000_000L;

    public LearnedSketches(File directory) { this(directory, () -> true); }

    public LearnedSketches(File directory, java.util.function.BooleanSupplier access) {
        this.file = new File(directory, "learned.json"); this.access = access;
    }

    private boolean allowed() { try { return access != null && access.getAsBoolean(); } catch (RuntimeException revoked) { return false; } }

    public synchronized List<SketchLibrary.Motif> all() {
        if (!allowed()) { cache = null; readOnly = true; return Collections.emptyList(); }
        if (cache != null) return cache;
        List<SketchLibrary.Motif> out = new ArrayList<>();
        readOnly = false;
        if (file.exists() && !file.isFile()) readOnly = true;
        if (file.isFile()) {
            try {
                if (Files.size(file.toPath()) > MAX_BYTES) throw new IOException("Repertorio excede límite");
                JsonObject root = JsonParser.parseString(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)).getAsJsonObject();
                if (!root.has("version") || !"1".equals(root.get("version").getAsString())) throw new IOException("Versión no reconocida");
                JsonArray list = root.getAsJsonArray("motifs");
                if (list == null || list.size() > MAX_MOTIFS) throw new IOException("Repertorio inválido");
                java.util.Set<String> ids = new java.util.HashSet<>();
                for (JsonElement e : list) {
                    try {
                        SketchLibrary.Motif motif = SketchLibrary.parseMotif(e.getAsJsonObject(), "photo");
                        if (motif.self || "salve".equals(motif.id) || !ids.add(motif.id)) throw new IllegalArgumentException("Motivo reservado o duplicado");
                        out.add(motif);
                    } catch (RuntimeException skip) { readOnly = true; /* conservar el archivo original */ }
                }
            } catch (IOException | RuntimeException damaged) { readOnly = true; }
        }
        return cache = Collections.unmodifiableList(out);
    }

    /**
     * Aprende (o vuelve a aprender) un motivo. Las líneas vienen normalizadas a 0..1000.
     * @param spokenName como lo dijo Bryan ("un mueble", "mi taza")
     * @param source "photo", "hand" o "model"
     */
    public synchronized SketchLibrary.Motif learn(String spokenName, List<float[]> strokes, float aspect, String source)
            throws IOException {
        return learn(spokenName, strokes, aspect, source, null);
    }

    /** @param parts partes con sentido sobre los índices de {@code strokes} (o null) */
    public synchronized SketchLibrary.Motif learn(String spokenName, List<float[]> strokes, float aspect, String source,
                                                  List<SketchLibrary.Part> parts) throws IOException {
        return learn(spokenName, strokes, aspect, source, parts, () -> true);
    }

    /** Caller binds the permission to this operation's owner generation. */
    public synchronized SketchLibrary.Motif learn(String spokenName, List<float[]> strokes, float aspect, String source,
                                                  List<SketchLibrary.Part> parts, java.util.function.BooleanSupplier valid) throws IOException {
        return learn(spokenName, strokes, aspect, source, parts, valid, this);
    }

    /** Acquire the caller's revocation lock at the last atomic publication, never before the store lock. */
    public synchronized SketchLibrary.Motif learn(String spokenName, List<float[]> strokes, float aspect, String source,
                                                  List<SketchLibrary.Part> parts, java.util.function.BooleanSupplier valid,
                                                  Object commitLock) throws IOException {
        if (commitLock == null) throw new IOException("Autorización no vigente");
        verify(valid);
        if (strokes == null || strokes.isEmpty() || strokes.size() > 400) throw new IllegalArgumentException("Trazos inválidos");
        int inputPoints = 0;
        for (float[] st : strokes) {
            if (st == null || st.length < 4) continue;
            if (st.length % 2 != 0 || st.length > 8_192) throw new IllegalArgumentException("Trazo inválido");
            inputPoints += st.length / 2;
            if (inputPoints > 150_000) throw new IllegalArgumentException("Presupuesto de puntos excedido");
            for (float v : st) if (!Float.isFinite(v) || v < -1f || v > 1001f) throw new IllegalArgumentException("Coordenada inválida");
        }
        if (parts != null && !parts.isEmpty()) {
            // Quita trazos vacíos sin descolocar las partes.
            List<float[]> clean = new ArrayList<>();
            int[] newIndex = new int[strokes.size() + 1];
            for (int i = 0; i < strokes.size(); i++) {
                newIndex[i] = clean.size();
                float[] st = strokes.get(i);
                if (st != null && st.length >= 4) clean.add(st);
            }
            newIndex[strokes.size()] = clean.size();
            List<SketchLibrary.Part> moved = new ArrayList<>();
            for (SketchLibrary.Part p : parts) {
                if (p == null || p.from < 0 || p.to > strokes.size() || p.to <= p.from) continue;
                int from = newIndex[p.from], to = newIndex[p.to];
                if (to > from) moved.add(new SketchLibrary.Part(p.name, p.description, from, to));
            }
            strokes = clean;
            parts = moved;
        }
        String name = displayName(spokenName);
        String key = SketchLibrary.normalize(stripArticle(name));
        if (key.length() < 2 || key.length() > 40) throw new IllegalArgumentException("Nombre de dibujo no válido");
        if (strokes.isEmpty()) throw new IllegalArgumentException("No hay líneas que aprender");
        List<float[]> kept = budget(strokes);
        if (kept.isEmpty()) throw new IllegalArgumentException("No hay líneas que aprender");
        String id = slug(key);
        List<SketchLibrary.Motif> current = writableSnapshot();
        if ("salve".equals(id)) throw new IOException("Identidad reservada");
        for (SketchLibrary.Motif m : current) if (m.id.equals(id) && !SketchLibrary.normalize(stripArticle(m.name)).equals(key)) throw new IOException("Nombre de dibujo en conflicto");
        current.removeIf(m -> m.id.equals(id));
        if (current.size() >= MAX_MOTIFS) throw new IOException("Repertorio lleno: elige qué dibujo olvidar");
        JsonObject json = new JsonObject();
        json.addProperty("id", id);
        json.addProperty("name", name);
        json.addProperty("place", "any");
        json.addProperty("aspect", Float.isFinite(aspect) && aspect > 0 ? Math.max(.2f, Math.min(5f, aspect)) : 1f);
        json.addProperty("source", "hand".equals(source) || "model".equals(source) || "web".equals(source)
                || "icon".equals(source) || "photo".equals(source) ? source : "desconocido");
        json.addProperty("learnedAt", System.currentTimeMillis());
        JsonArray words = new JsonArray();
        words.add(key);
        // «sillón rojo» también responde a «sillón».
        if (key.contains(" ") && key.indexOf(' ') > 2) words.add(key.substring(0, key.indexOf(' ')));
        json.add("words", words);
        JsonArray lines = new JsonArray();
        for (float[] s : kept) {
            JsonArray a = new JsonArray();
            for (float v : s) a.add(Math.round(Math.max(0, Math.min(1000, v)) * 10f) / 10f);
            lines.add(a);
        }
        json.add("strokes", lines);
        if (parts != null && !parts.isEmpty() && kept.size() == strokes.size()) json.add("parts", partsJson(parts));
        SketchLibrary.Motif motif = SketchLibrary.parseMotif(json, "photo");
        current.add(0, motif);
        write(current, json, valid, commitLock);
        cache = Collections.unmodifiableList(current);
        return motif;
    }

    public synchronized boolean forget(String spokenName) throws IOException { return forget(spokenName, () -> true); }

    public synchronized boolean forget(String spokenName, java.util.function.BooleanSupplier valid) throws IOException {
        verify(valid);
        String id = slug(SketchLibrary.normalize(stripArticle(displayName(spokenName))));
        List<SketchLibrary.Motif> current = writableSnapshot();
        String key = SketchLibrary.normalize(stripArticle(displayName(spokenName)));
        if (!current.removeIf(m -> m.id.equals(id) && SketchLibrary.normalize(stripArticle(m.name)).equals(key))) return false;
        write(current, null, valid, this);
        cache = Collections.unmodifiableList(current);
        return true;
    }

    private List<SketchLibrary.Motif> writableSnapshot() throws IOException {
        cache = null;
        List<SketchLibrary.Motif> current = new ArrayList<>(all());
        if (readOnly) throw new IOException("Repertorio no modificable: conserva el archivo original");
        return current;
    }

    private void verify(java.util.function.BooleanSupplier valid) throws IOException {
        if (!allowed()) { cache = null; throw new IOException("Acceso privado no vigente"); }
        try { if (valid != null && valid.getAsBoolean()) return; } catch (RuntimeException revoked) { }
        throw new IOException("Autorización no vigente");
    }

    private void write(List<SketchLibrary.Motif> motifs, JsonObject fresh, java.util.function.BooleanSupplier valid, Object commitLock) throws IOException {
        verify(valid);
        JsonArray list = new JsonArray();
        for (SketchLibrary.Motif m : motifs) {
            if (fresh != null && m.id.equals(fresh.get("id").getAsString())) { list.add(fresh); continue; }
            list.add(toJson(m));
        }
        JsonObject root = new JsonObject();
        root.addProperty("version", 1);
        root.add("motifs", list);
        File dir = file.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) throw new IOException("No se pudo crear " + dir);
        File tmp = new File(dir, file.getName() + ".tmp");
        byte[] bytes = root.toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) throw new IOException("Repertorio excede límite");
        try {
            verify(valid);
            Files.write(tmp.toPath(), bytes);
            synchronized (commitLock) {
                verify(valid);
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            }
        } finally { Files.deleteIfExists(tmp.toPath()); }
    }

    private static JsonObject toJson(SketchLibrary.Motif m) {
        JsonObject json = new JsonObject();
        json.addProperty("id", m.id);
        json.addProperty("name", m.name);
        json.addProperty("place", m.place == SketchLibrary.Place.SKY ? "sky" : m.place == SketchLibrary.Place.GROUND ? "ground" : "any");
        json.addProperty("aspect", m.aspect);
        json.addProperty("source", m.source);
        JsonArray words = new JsonArray();
        for (String w : m.words) words.add(w);
        json.add("words", words);
        JsonArray lines = new JsonArray();
        for (float[] s : m.strokes) { JsonArray a = new JsonArray(); for (float v : s) a.add(v); lines.add(a); }
        json.add("strokes", lines);
        if (!m.parts.isEmpty()) json.add("parts", partsJson(m.parts));
        return json;
    }

    static JsonArray partsJson(List<SketchLibrary.Part> parts) {
        JsonArray out = new JsonArray();
        for (SketchLibrary.Part p : parts) {
            JsonObject o = new JsonObject();
            o.addProperty("name", p.name);
            o.addProperty("description", p.description);
            o.addProperty("from", p.from);
            o.addProperty("to", p.to);
            out.add(o);
        }
        return out;
    }

    /** Recorta puntos (quitando los trazos más cortos primero) para que la DFT siga siendo ligera. */
    static List<float[]> budget(List<float[]> strokes) {
        List<float[]> out = new ArrayList<>();
        long total = 0;
        for (float[] s : strokes) if (s != null && s.length >= 4 && s.length % 2 == 0) { out.add(s.clone()); total += s.length / 2; }
        if (out.size() > 400) throw new IllegalArgumentException("Demasiados trazos");
        if (total <= MAX_POINTS) return out;
        int remaining = MAX_POINTS - 2 * out.size();
        long extras = total - 2L * out.size();
        List<float[]> thinned = new ArrayList<>();
        for (float[] s : out) {
            int n = s.length / 2, m = 2 + (int) ((n-2L) * remaining / extras);
            float[] r = new float[2 * m];
            for (int i = 0; i < m; i++) {
                int k = Math.min(n - 1, Math.round(i * (n - 1) / (float) (m - 1)));
                r[2 * i] = s[2 * k]; r[2 * i + 1] = s[2 * k + 1];
            }
            thinned.add(r);
        }
        return thinned;
    }

    static String displayName(String spoken) {
        String n = spoken == null ? "" : FastText.collapseSpaces(REGEX_1.matcher(spoken.trim()).replaceAll(" ")).trim();
        if (n.length() > 48) n = n.substring(0, 48).trim();
        return n.toLowerCase(Locale.ROOT);
    }

    static String stripArticle(String name) {
        return REGEX_2.matcher(name).replaceFirst("");
    }

    static String slug(String key) {
        String s = REGEX_3.matcher(key).replaceAll("");
        if (s.length() < 2) s = "dibujo" + Math.abs(key.hashCode() % 1000);
        return s.length() > 32 ? s.substring(0, 32) : s;
    }
}
