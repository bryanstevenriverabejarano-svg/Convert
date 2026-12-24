package salve.core.voice;

import android.content.Context;
import android.os.SystemClock;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import salve.core.trace.ExecutionJournal;
import salve.core.trace.ExecutionTrace;

/**
 * Records real playback and neural synthesis separately from model-inference timing.
 *
 * Receives ONLY a generated utterance id, controlled event names and numeric values.
 * No prompts, transcripts, speech samples, artist names or TTS text are persisted.
 * I/O never runs on the synthesis, binder or UI thread.
 */
public final class VoicePlaybackJournal {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("(?:salve_tts_|salve_stream_|neural_)[1-9][0-9]{0,18}");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("[A-Z0-9_]+");

    private static final ExecutorService IO = new java.util.concurrent.ThreadPoolExecutor(1,1,0L,TimeUnit.MILLISECONDS,
            new java.util.concurrent.ArrayBlockingQueue<>(512), job -> {
        Thread worker = new Thread(job, "salve-playback-trace");
        worker.setDaemon(true);
        return worker;
    }, new java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy());
    /** Accessed exclusively by IO; one registered task per actual utterance/synthesis. */
    private static final Map<String, Task> TASKS = new HashMap<>();
    private static final class Task {
        final ExecutionJournal journal;
        final String id;
        final long started;
        Task(ExecutionJournal journal, String id, long started) {
            this.journal = journal;
            this.id = id;
            this.started = started;
        }
    }

    private VoicePlaybackJournal() { }

    public static void begin(Context context, String key, String category, int textChars) {
        if (context == null || key == null || !safeKey(key) || !safeCategory(category) || textChars < 0 || textChars > 100_000) return;
        Context app = context.getApplicationContext();
        long start = SystemClock.elapsedRealtime();
        IO.execute(() -> {
            Task collision = TASKS.remove(key);
            if (collision != null) {
                // Both callbacks have the same key: do not attribute either to a new task.
                collision.journal.finish(collision.id, "SUSTITUIDA");
                return;
            }
            ExecutionJournal journal = ExecutionTrace.journal(app);
            String id = journal.begin("Voz · " + category,
                    "Eventos reales del sintetizador; sin audio ni texto de la conversación.");
            if (id == null) return;
            if (TASKS.size() >= 128 && !TASKS.containsKey(key)) {
                String first = TASKS.keySet().iterator().next();
                Task expired = TASKS.remove(first); expired.journal.finish(expired.id,"SUSTITUIDA");
            }
            TASKS.put(key, new Task(journal, id, start));
            journal.append(id, "INICIO", "chars=" + textChars);
        });
    }

    public static void event(String key, String event, long numericCode) {
        if (!safeKey(key) || !safeEvent(event)) return;
        long moment = SystemClock.elapsedRealtime();
        IO.execute(() -> {
            Task task = TASKS.get(key);
            if (task == null) return;
            task.journal.append(task.id, "AUDIO",
                    "elapsed_ms=" + Math.max(0, moment - task.started)
                            + " event=" + event + " code=" + numericCode);
        });
    }

    public static void finish(String key, String state) {
        if (!safeKey(key) || !("COMPLETADA".equals(state) || "ERROR".equals(state) || "INTERRUMPIDA".equals(state))) return;
        IO.execute(() -> {
            Task task = TASKS.remove(key);
            if (task != null) task.journal.finish(task.id, state);
        });
    }

    private static boolean safeCategory(String category) {
        return "respuesta del chat".equals(category) || "fragmento de flujo".equals(category)
                || "síntesis neuronal".equals(category) || "respuesta de voz".equals(category);
    }
    private static boolean safeKey(String key) {
        return key != null && key.length() <= 100 && REGEX_1.matcher(key).matches();
    }
    private static boolean safeEvent(String event) {
        return event != null && java.util.Set.of("APP_LISTEN_STOP","APP_NEW_TURN_STOP","CALLBACK_DONE","CALLBACK_STARTED",
                "CALLBACK_START_REJECTED","COMPLETADA","ENGINE_LINK_ERROR","ENGINE_START_ERROR","ENGINE_STOP_REQUESTED",
                "ENQUEUE_ACCEPTED","ENQUEUE_FAILED","ERROR","INTERRUMPIDA","OUTPUT_BUFFER_REJECTED","PIECE_STARTED",
                "PIECE_WRITTEN","SYNTH_EXCEPTION","SYNTH_INTERRUPTED","TTS_DONE","TTS_ERROR","TTS_ERROR_CODE","TTS_STARTED","TTS_STOPPED").contains(event);
    }

    /** For unit tests only; never block Android audio or UI threads waiting for writes. */
    static boolean awaitIdleForTests() throws Exception {
        return IO.submit(() -> true).get(5, TimeUnit.SECONDS);
    }
}
