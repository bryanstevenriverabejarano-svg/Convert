package salve.core;

import java.util.ArrayDeque;
import java.util.Locale;

/**
 * Velocidad real del modelo local, medida en el móvil: cuánto tarda la primera palabra (lectura del
 * prompt) y cuántas palabras por segundo escribe después (decodificación, lo que acelera MTP).
 * Así se comprueba con números si MTP y E4B ayudan de verdad, en vez de fiarse de benchmarks ajenos.
 */
public final class GenerationSpeed {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[{}\\[\\]\":,]");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile(".*\\p{L}.*|.*\\d.*");

    // Expresiones fijas compiladas una sola vez (antes se recompilaban en cada llamada).
    private static final java.util.regex.Pattern MESSAGE_PATTERN =
            java.util.regex.Pattern.compile("\"message\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)");

    /** Una respuesta medida. */
    public static final class Sample {
        public final long firstWordMs, writingMs;
        public final int words;
        public final String engine;
        /** Tokens que ocupó la conversación (lo leído + lo escrito); -1 si el motor no lo dice. */
        public final int tokens;
        private boolean measured() { return words > 0 && firstWordMs >= 0 && writingMs >= 0; }
        Sample(long firstWordMs, long writingMs, int words, String engine) { this(firstWordMs, writingMs, words, engine, -1); }
        Sample(long firstWordMs, long writingMs, int words, String engine, int tokens) {
            this.firstWordMs = firstWordMs; this.writingMs = writingMs; this.words = words; this.engine = engine; this.tokens = tokens;
        }
        /** La misma medida con el tamaño de la conversación en tokens. */
        public Sample withTokens(int count) { return new Sample(firstWordMs, writingMs, words, engine, count); }
        /** Palabras por segundo al escribir; 0 si fue demasiado corta para medirla bien. */
        public double wordsPerSecond() { return !measured() || words < 3 || writingMs < 200 ? 0 : words * 1000.0 / writingMs; }
        /** Para la cabecera del chat: «1ª palabra 1,4 s · 21 pal/s». */
        public String compact() {
            if (!measured()) return "Sin medida válida";
            String out = String.format(Locale.ROOT, "1ª palabra %.1f s", firstWordMs / 1000.0);
            if (wordsPerSecond() > 0) out += String.format(Locale.ROOT, " · %.0f pal/s", wordsPerSecond());
            return out.replace('.', ',');
        }
        public String describe() {
            if (!measured()) return "Sin medida válida";
            String speed = wordsPerSecond() > 0 ? String.format(Locale.ROOT, " · %.1f palabras/s", wordsPerSecond()).replace('.', ',') : "";
            return String.format(Locale.ROOT, "primera palabra en %.1f s", firstWordMs / 1000.0).replace('.', ',') + speed
                    + " · " + words + " palabras" + (tokens > 0 ? " · " + tokens + " tokens en total" : "") + " · " + engine;
        }
    }

    private static final int WINDOW = 10;
    private static final ArrayDeque<Sample> recent = new ArrayDeque<>();

    private GenerationSpeed() { }

    /** Mide una respuesta. {@code firstChunkAt} ≤ 0 si no llegó ningún fragmento. */
    public static Sample measure(long startedAt, long firstChunkAt, long endedAt, String text, String engine) {
        if (startedAt < 0 || endedAt < startedAt || firstChunkAt < 0
                || firstChunkAt > endedAt || (firstChunkAt > 0 && firstChunkAt < startedAt))
            return new Sample(-1, -1, 0, "?");
        long first = firstChunkAt > 0 ? Math.max(0, firstChunkAt - startedAt) : Math.max(0, endedAt - startedAt);
        long writing = firstChunkAt > 0 ? Math.max(0, endedAt - firstChunkAt) : 0;
        return new Sample(first, writing, firstChunkAt > 0 ? countWords(text) : 0,
                engine == null || engine.length()>160 || engine.codePoints().anyMatch(c->Character.isISOControl(c)||Character.getType(c)==Character.FORMAT) ? "?" : engine);
    }

    public static synchronized void record(Sample sample) {
        if (sample == null || !sample.measured()) return;
        recent.addLast(sample);
        while (recent.size() > WINDOW) recent.removeFirst();
    }

    public static synchronized Sample last() { return recent.peekLast(); }

    /** «Velocidad (media de 5): primera palabra 1,4 s · 21,3 palabras/s»; vacío si aún no hay medidas. */
    public static synchronized String summary() {
        if (recent.isEmpty()) return "";
        String engine = recent.peekLast().engine;
        double first = 0; double speed = 0; int speedSamples = 0, sameEngine = 0;
        for (Sample s : recent) {
            if (!engine.equals(s.engine)) continue;
            sameEngine++;
            first += s.firstWordMs;
            if (s.wordsPerSecond() > 0) { speed += s.wordsPerSecond(); speedSamples++; }
        }
        long tokens = 0; int tokenSamples = 0;
        for (Sample s : recent) if (engine.equals(s.engine) && s.tokens > 0) { tokens += s.tokens; tokenSamples++; }
        String out = String.format(Locale.ROOT, "Velocidad (media de %d): primera palabra %.1f s", sameEngine,
                first / 1000.0 / sameEngine);
        if (speedSamples > 0) out += String.format(Locale.ROOT, " · %.1f palabras/s", speed / speedSamples);
        if (tokenSamples > 0) out += " · " + (tokens / tokenSamples) + " tokens por mensaje";
        return out.replace('.', ',');
    }

    static synchronized void clear() { recent.clear(); }

    /** Palabras del texto público (el sobre JSON no cuenta: «"message":» no es una palabra dicha). */
    static int countWords(String text) {
        if (text == null) return 0;
        java.util.regex.Matcher message = MESSAGE_PATTERN.matcher(text);
        String plain = REGEX_1.matcher((message.find() ? message.group(1) : text)).replaceAll(" ");
        int count = 0;
        for (String w : plain.trim().split("\\s+")) if (REGEX_2.matcher(w).matches()) count++;
        return count;
    }
}
