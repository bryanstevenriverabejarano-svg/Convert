package salve.sketch;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import salve.core.text.FastText;

/**
 * Repertorio de motivos que Salve sabe trazar (assets/sketch/library.json, generado por
 * scripts/build_sketch_library.py). Cada motivo son líneas en un lienzo de 0..1000.
 */
public final class SketchLibrary {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[\\p{Cntrl}]+");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("[a-z0-9]{2,32}");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("[^a-z0-9ñ ]+");

    public enum Place { SKY, GROUND, ANY }

    public static final class Motif {
        public final String id, name;
        public final Place place;
        public final float aspect;
        public final boolean self;
        /** De dónde salió: "builtin", "photo" (foto), "hand" (dibujado por Bryan) o "model" (lo compuso ella). */
        public final String source;
        final List<String> words;
        final float[][] strokes;
        Motif(String id, String name, Place place, float aspect, boolean self, List<String> words, float[][] strokes) {
            this(id, name, place, aspect, self, words, strokes, "builtin");
        }
        Motif(String id, String name, Place place, float aspect, boolean self, List<String> words, float[][] strokes,
              String source) {
            this.id = id; this.name = name; this.place = place; this.aspect = aspect; this.self = self;
            this.words = words; this.strokes = strokes; this.source = source == null ? "builtin" : source;
        }
        /** Partes con sentido («cabeza», «brazos»…): trazos [from, to). Vacío = una sola parte. */
        public List<Part> parts = Collections.emptyList();
        public int strokeCount() { return strokes.length; }
        public float[] stroke(int i) { return strokes[i].clone(); }
        public List<String> words() { return words; }
        public boolean learned() { return !"builtin".equals(source); }
    }

    /** Una parte con sentido de un dibujo: nombre, qué hace al trazarla y sus trazos [from, to). */
    public static final class Part {
        public final String name, description;
        public final int from, to;
        public Part(String name, String description, int from, int to) {
            this.name = clip(name, 40); this.description = clip(description, 140); this.from = from; this.to = to;
        }
        private static String clip(String s, int max) {
            String t = s == null ? "" : FastText.collapseSpaces(REGEX_1.matcher(s).replaceAll(" ")).trim();
            return t.length() <= max ? t : t.substring(0, max - 1).trim() + "…";
        }
    }

    private final Map<String, Motif> byId = new LinkedHashMap<>();
    private final Map<String, Motif> byWord = new LinkedHashMap<>();
    private int longestWord = 1;

    private SketchLibrary(List<Motif> motifs) {
        if (motifs.isEmpty()) throw new IllegalArgumentException("Biblioteca de trazos vacía");
        for (Motif motif : motifs) {
            if (byId.containsKey(motif.id)) continue;
            byId.put(motif.id, motif);
            byWord.putIfAbsent(motif.id, motif);
            for (String w : motif.words) {
                byWord.putIfAbsent(w, motif);
                longestWord = Math.max(longestWord, w.split(" ").length);
            }
        }
    }

    public static SketchLibrary parse(String json) {
        if (json == null || json.length() > 8_000_000) throw new IllegalArgumentException("Biblioteca demasiado grande");
        JsonArray motifs = JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("motifs");
        if (motifs == null || motifs.size() == 0 || motifs.size() > 512) throw new IllegalArgumentException("Biblioteca de trazos vacía");
        List<Motif> list = new ArrayList<>();
        for (JsonElement element : motifs) list.add(parseMotif(element.getAsJsonObject(), "builtin"));
        return new SketchLibrary(list);
    }

    /** Lo aprendido va delante: si Bryan le enseña «casa», su casa sustituye a la de serie. */
    public SketchLibrary withLearned(List<Motif> learned) {
        if (learned == null || learned.isEmpty()) return this;
        List<Motif> all = new ArrayList<>(learned);
        for (Motif m : byId.values()) if (!m.learned()) all.add(m);
        return new SketchLibrary(all);
    }

    private static String strictText(JsonElement e, int max) {
        if(e==null||!e.isJsonPrimitive()||!e.getAsJsonPrimitive().isString())throw new IllegalArgumentException("Texto inválido");
        String text=e.getAsString();
        if(text.length()>max || text.codePoints().anyMatch(c -> Character.isISOControl(c)
                || Character.getType(c)==Character.FORMAT))throw new IllegalArgumentException("Texto fuera de límites");
        return text;
    }
    private static float strictNumber(JsonElement e) {
        if(e==null||!e.isJsonPrimitive()||!e.getAsJsonPrimitive().isNumber())throw new IllegalArgumentException("Número inválido");
        return e.getAsFloat();
    }
    static Motif parseMotif(JsonObject m, String defaultSource) {
        String id = strictText(m.get("id"),32);
        if (!REGEX_2.matcher(id).matches()) throw new IllegalArgumentException("Identificador de motivo inválido");
        List<String> words = new ArrayList<>();
        JsonArray aliases = m.getAsJsonArray("words");
        if (aliases == null || aliases.size() > 128) throw new IllegalArgumentException("Alias inválidos");
        for (JsonElement w : aliases) {
            String n = normalize(strictText(w,160));
            if (!n.isEmpty()) words.add(n);
        }
        JsonArray raw = m.getAsJsonArray("strokes");
        if (raw == null || raw.size() == 0 || raw.size() > 400) throw new IllegalArgumentException("Motivo sin trazos: " + id);
        float[][] strokes = new float[raw.size()][];
        int totalCoordinates = 0;
        for (int i = 0; i < raw.size(); i++) {
            JsonArray s = raw.get(i).getAsJsonArray();
            if (s.size() < 4 || s.size() % 2 != 0 || s.size() > 4000) throw new IllegalArgumentException("Trazo inválido en " + id);
            totalCoordinates += s.size();
            if (totalCoordinates > 100_000) throw new IllegalArgumentException("Motivo demasiado grande");
            strokes[i] = new float[s.size()];
            for (int k = 0; k < s.size(); k++) {
                float v = strictNumber(s.get(k));
                if (!Float.isFinite(v) || v < -1 || v > 1001) throw new IllegalArgumentException("Coordenada fuera del lienzo en " + id);
                strokes[i][k] = v;
            }
        }
        String place = m.has("place") ? strictText(m.get("place"),16) : "any";
        if(!java.util.Arrays.asList("sky","ground","any").contains(place))throw new IllegalArgumentException("Lugar inválido");
        float aspect = m.has("aspect") ? strictNumber(m.get("aspect")) : 1f;
        if(m.has("self") && (!m.get("self").isJsonPrimitive() || !m.get("self").getAsJsonPrimitive().isBoolean()))
            throw new IllegalArgumentException("Identidad de motivo inválida");
        if (!Float.isFinite(aspect) || aspect < .01f || aspect > 100f) throw new IllegalArgumentException("Aspecto inválido");
        Motif motif = new Motif(id, strictText(m.get("name"),160),
                "sky".equals(place) ? Place.SKY : "ground".equals(place) ? Place.GROUND : Place.ANY,
                aspect,
                m.has("self") && m.get("self").getAsBoolean(), Collections.unmodifiableList(words), strokes,
                "builtin".equals(defaultSource) ? "builtin" : learnedSource(m.has("source") ? strictText(m.get("source"),32) : defaultSource));
        motif.parts = parseParts(m.getAsJsonArray("parts"), strokes.length);
        return motif;
    }

    private static String learnedSource(String source) {
        return java.util.Arrays.asList("photo", "hand", "model", "web", "icon").contains(source) ? source : "desconocido";
    }

    static List<Part> parseParts(JsonArray raw, int strokeCount) {
        if (raw == null || raw.size() == 0) return Collections.emptyList();
        List<Part> parts = new ArrayList<>();
        int last = 0;
        for (JsonElement e : raw) {
            try {
                JsonObject p = e.getAsJsonObject();
                if(!p.get("from").isJsonPrimitive()||!p.get("from").getAsJsonPrimitive().isNumber()
                        ||!p.get("to").isJsonPrimitive()||!p.get("to").getAsJsonPrimitive().isNumber())continue;
                int from = p.get("from").getAsBigDecimal().intValueExact(), to = p.get("to").getAsBigDecimal().intValueExact();
                if (from < last || to <= from || to > strokeCount || parts.size() >= 24) continue;
                parts.add(new Part(p.has("name") ? p.get("name").getAsString() : "parte",
                        p.has("description") ? p.get("description").getAsString() : "", from, to));
                last = to;
            } catch (RuntimeException skip) { /* una parte mal escrita no invalida el dibujo */ }
        }
        return Collections.unmodifiableList(parts);
    }

    public Motif byId(String id) { return id == null ? null : byId.get(id); }
    public List<Motif> motifs() { return new ArrayList<>(byId.values()); }

    /** Busca una palabra o expresión ("arbol", "árboles", "arco iris"); null si no la conoce. */
    public Motif find(String words) {
        String key = normalize(words);
        if (key.isEmpty()) return null;
        Motif m = byWord.get(key);
        if (m == null && key.endsWith("es")) m = byWord.get(key.substring(0, key.length() - 2));
        if (m == null && key.endsWith("s")) m = byWord.get(key.substring(0, key.length() - 1));
        return m;
    }

    /**
     * Motivos mencionados en un texto, en orden de aparición y sin repetir.
     * @param storyWords si es true ignora las palabras demasiado comunes para ilustrar un relato.
     */
    public List<Mention> mentions(String text, boolean storyWords) {
        List<Mention> found = new ArrayList<>();
        if (text == null) return found;
        String[] tokens = normalize(text).split(" ");
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 0; i < tokens.length; i++) {
            for (int size = Math.min(longestWord, tokens.length - i); size >= 1; size--) {
                StringBuilder phrase = new StringBuilder(tokens[i]);
                for (int k = 1; k < size; k++) phrase.append(' ').append(tokens[i + k]);
                String p = phrase.toString();
                if (p.length() < 3) continue;
                Motif m = find(p);
                if (m == null || (storyWords && (m.self || STORY_STOP.contains(p)))) continue;
                if (seen.add(m.id)) found.add(new Mention(m, i, p));
                i += size - 1;
                break;
            }
        }
        return found;
    }

    public static final class Mention {
        public final Motif motif;
        public final int token;
        public final String word;
        Mention(Motif motif, int token, String word) { this.motif = motif; this.token = token; this.word = word; }
    }

    /** Palabras que en un cuento casi nunca significan "dibuja esto". */
    private static final java.util.Set<String> STORY_STOP = new java.util.HashSet<>(java.util.Arrays.asList(
            "tu", "ti", "mundo", "tierra", "agua", "luz", "historia", "cuento", "viaje", "aventura", "gente",
            "persona", "amigo", "amiga", "amor", "carino", "magia", "espacio", "costa", "planta", "entrada",
            "llama", "fruta", "nave", "libros", "otono", "ave", "llover", "oceano"));

    public static String normalize(String value) {
        if (value == null) return "";
        String n = FastText.stripMarks(Normalizer.normalize(value, Normalizer.Form.NFD));
        return FastText.collapseSpaces(REGEX_3.matcher(n.toLowerCase(Locale.ROOT)).replaceAll(" ")).trim();
    }
}
