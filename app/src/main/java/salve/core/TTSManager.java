package salve.core;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import java.util.Locale;
import java.util.UUID;

/** Legacy speech adapter. Requests do not imply a rendered utterance. */
public class TTSManager implements TextToSpeech.OnInitListener {
    public enum State { INITIALIZING, READY, ERROR, CLOSED }
    private final Context app;
    private TextToSpeech tts;
    private State state = State.INITIALIZING;
    private Integer pending;
    private int generation;
    private boolean retried;

    public TTSManager(Context ctx) {
        app = ctx.getApplicationContext();
        initialize();
    }

    private synchronized void initialize() {
        state = State.INITIALIZING;
        pending = null;
        final int request = ++generation;
        try {
            tts = new TextToSpeech(app, status -> initialized(request, status));
            if (pending != null) {
                int status = pending;
                pending = null;
                initialized(request, status);
            }
        } catch (RuntimeException failure) {
            state = State.ERROR;
            tts = null;
        }
    }

    @Override public synchronized void onInit(int status) { initialized(generation, status); }

    private synchronized void initialized(int request, int status) {
        if (request != generation || state != State.INITIALIZING) return;
        if (tts == null) { pending = status; return; }
        if (status != TextToSpeech.SUCCESS) { state = State.ERROR; return; }
        try {
            int res = tts.setLanguage(new Locale("es", "ES"));
            state = res == TextToSpeech.LANG_NOT_SUPPORTED || res == TextToSpeech.LANG_MISSING_DATA
                    ? State.ERROR : State.READY;
        } catch (RuntimeException failure) { state = State.ERROR; }
    }

    public synchronized State state() { return state; }

    /** At most one explicit retry after an initialization failure, not after shutdown. */
    public synchronized boolean retry() {
        if (state != State.ERROR || retried) return false;
        retried = true;
        release();
        initialize();
        return true;
    }

    /** Compatibility entry point; no claim that Android has actually spoken the text. */
    public void speak(String text) { requestSpeak(text); }

    public synchronized boolean requestSpeak(String text) {
        if (state != State.READY || tts == null || text == null || text.trim().isEmpty()) return false;
        try { return tts.speak(text, TextToSpeech.QUEUE_ADD, null, UUID.randomUUID().toString()) == TextToSpeech.SUCCESS; }
        catch (RuntimeException failure) { state = State.ERROR; return false; }
    }

    public synchronized void shutdown() {
        if (state == State.CLOSED) return;
        state = State.CLOSED;
        generation++;
        pending = null;
        release();
    }

    private void release() {
        TextToSpeech engine = tts;
        tts = null;
        if (engine != null) {
            try { engine.stop(); } catch (RuntimeException ignored) { }
            try { engine.shutdown(); } catch (RuntimeException ignored) { }
        }
    }
}
