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
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[a-zA-Z0-9_]+");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("[A-Z0-9_]+");

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(job -> {
        Thread worker = new Thread(job, "salve-playback-trace");
        worker.setDaemon(true);
        return worker;
    });
    /** Accessed exclusively by IO; one registered task per actual utterance/synthesis. */
    private static final Map<String, Task> TASKS = new HashMap<>();
    private static final class Task {
        final ExecutionJournal journal;
        final String id;
        final long started;
        final boolean neural;
        Task(ExecutionJournal journal, String id, long started, boolean neural) {
            this.journal = journal;
            this.id = id;
            this.started = started;
            this.neural = neural;
        }
    }

    private VoicePlaybackJournal() { }

    public static void begin(Context context, String key, String category, int textChars) {
        begin(context, key, category, textChars, false);
    }

    /** Called only by the isolated synthesis service. Main playback keeps its own journal. */
    public static void beginNeural(Context context, String key, String category, int textChars) {
        begin(context, key, category, textChars, true);
    }

    private static void begin(Context context, String key, String category, int textChars, boolean neural) {
        if (context == null || key == null || !safeKey(key) || category == null || textChars < 0) return;
        Context app = context.getApplicationContext();
        long start = SystemClock.elapsedRealtime();
        IO.execute(() -> {
            ExecutionJournal journal = neural ? ExecutionTrace.neuralJournal(app) : ExecutionTrace.journal(app);
            String id = journal.begin("Voz · " + category,
                    "Eventos reales del sintetizador; sin audio ni texto de la conversación.");
            if (id == null) return;
            Task previous = TASKS.put(key, new Task(journal, id, start, neural));
            if (previous != null) previous.journal.finish(previous.id, "SUSTITUIDA");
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
        if (!safeKey(key) || !safeEvent(state)) return;
        IO.execute(() -> {
            Task task = TASKS.remove(key);
            if (task != null) task.journal.finish(task.id, state);
        });
    }

    /**
     * Called solely from the isolated native watchdog thread before restarting
     * its process. Bounded journal flush; no speech text, no success receipt,
     * and a late success callback cannot overwrite a recorded timeout.
     */
    public static boolean finishNeuralTimeout(String key,long elapsedMs) {
        if(!safeKey(key)||elapsedMs<0)return false;
        try {
            return IO.submit(() -> {
                Task task=TASKS.get(key);
                if(task==null||!task.neural)return false;
                TASKS.remove(key);
                task.journal.append(task.id,"AUDIO","elapsed_ms="+Math.max(0,SystemClock.elapsedRealtime()-task.started)
                        +" event=PIECE_TIMEOUT code="+elapsedMs);
                task.journal.finish(task.id,"ERROR_TIEMPO_AGOTADO");
                return true;
            }).get(3,TimeUnit.SECONDS);
        } catch(InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        } catch(java.util.concurrent.ExecutionException|java.util.concurrent.TimeoutException unavailable) {
            return false;
        }
    }

    /** Called only for an accepted, owned typed reply after confirmed engine idle. */
    public static void finishTypedUnconfirmed(String key) {
        if(!safeKey(key)||!key.startsWith("salve_tts_"))return;
        IO.execute(() -> {
            Task task=TASKS.get(key);
            if(task==null||task.neural)return;
            TASKS.remove(key);
            task.journal.append(task.id,"AUDIO","elapsed_ms="+Math.max(0,SystemClock.elapsedRealtime()-task.started)
                    +" event=IDLE_WITHOUT_TERMINAL code=0");
            task.journal.finish(task.id,"SIN_CONFIRMACION_TERMINAL");
        });
    }

    private static boolean safeKey(String key) {
        return key != null && key.length() <= 100 && REGEX_1.matcher(key).matches();
    }
    private static boolean safeEvent(String event) {
        return event != null && event.length() <= 50 && REGEX_2.matcher(event).matches();
    }

    /** For unit tests only; never block Android audio or UI threads waiting for writes. */
    static boolean awaitIdleForTests() throws Exception {
        return IO.submit(() -> true).get(5, TimeUnit.SECONDS);
    }
}
