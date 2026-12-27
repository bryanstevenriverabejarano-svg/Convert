package salve.devices;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.NoiseSuppressor;

import salve.core.voice.SpeechEndpointer;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Micrófono del «modo oídos»: escucha hasta que Bryan termina una frase (SpeechEndpointer) y entrega
 * esa frase como WAV en memoria (16 kHz mono, lo que oye Gemma 4). Corre en su propio hilo.
 */
public final class EarCapture {
    public interface Listener {
        /** First valid PCM frame has arrived; distinct from detecting speech. */
        default void onCaptureReady() { }
        default void onCaptureInfo(CaptureInfo info) { }
        void onSpeechStarted();
        void onPhrase(byte[] wav);
        void onNoSpeech();
        void onError(String reason);
    }

    /** Explicit diagnostic choice; ordinary conversation keeps its original source. */
    public enum Source {
        RECOGNITION(MediaRecorder.AudioSource.VOICE_RECOGNITION, "Reconocimiento"),
        COMMUNICATION(MediaRecorder.AudioSource.VOICE_COMMUNICATION, "Comunicacion");
        final int value;
        final String label;
        Source(int value, String label) { this.value = value; this.label = label; }
    }

    /** Effect state reported by Android, not a certificate of acoustic quality. */
    public enum EffectState {
        ACTIVE("activo"), INACTIVE("inactivo"), UNKNOWN("no confirmado");
        final String label;
        EffectState(String label) { this.label = label; }
    }

    public static final class CaptureInfo {
        public final Source source;
        public final EffectState echo, noise;
        CaptureInfo(Source source, EffectState echo, EffectState noise) {
            this.source = source; this.echo = echo; this.noise = noise;
        }
        public String summary() {
            return "Fuente: " + source.label + "; eco: " + echo.label + "; ruido: " + noise.label + ".";
        }
    }

    private static EffectState effectState(android.media.audiofx.AudioEffect effect) {
        try {
            if (effect == null) return EffectState.UNKNOWN;
            return effect.getEnabled() ? EffectState.ACTIVE : EffectState.INACTIVE;
        } catch (RuntimeException unavailable) { return EffectState.UNKNOWN; }
    }

    private static final int RATE = AudioClipRecorder.SAMPLE_RATE, FRAME = RATE / 50; // 20 ms
    private volatile boolean cancelled, finishRequested;
    private Thread thread;

    public void start(Listener listener) { start(listener, false, Source.RECOGNITION); }

    /** Explicit foreground recording: no silence endpoint; the user finishes or the 17 s cap does. */
    public void startManual(Listener listener) { startManual(listener, Source.RECOGNITION); }
    public void startManual(Listener listener, Source source) { start(listener, true, java.util.Objects.requireNonNull(source)); }

    private void start(Listener listener, boolean manual, Source source) {
        thread = new Thread(() -> run(listener, manual, source), "salve-oidos-frase");
        thread.start();
    }

    /** Stop gracefully at the next PCM frame; unlike cancel(), deliver the completed phrase. */
    public void finishPhrase() { finishRequested = true; }

    public void cancel() {
        cancelled = true;
        if (thread != null) thread.interrupt();
    }

    private void run(Listener listener, boolean manual, Source source) {
        captureAndDeliver(() -> capture(listener, manual, source), () -> cancelled, listener);
    }

    interface PcmReader { int read(short[] frame); }

    /** Pure bounded PCM collection: preserve every frame, including pauses. Cancel discards all audio. */
    static Outcome manualCapture(PcmReader reader, BooleanSupplier cancelled, BooleanSupplier finished) {
        return manualCapture(reader, cancelled, finished, () -> { });
    }

    static Outcome manualCapture(PcmReader reader, BooleanSupplier cancelled, BooleanSupplier finished, Runnable ready) {
        short[] all = new short[RATE * 17], frame = new short[FRAME];
        int filled = 0;
        while (!cancelled.getAsBoolean() && !finished.getAsBoolean() && filled < all.length) {
            int read = reader.read(frame);
            if (read <= 0 || read > frame.length) return Outcome.error("el microfono dejo de enviar audio");
            int count = Math.min(read, all.length - filled);
            System.arraycopy(frame, 0, all, filled, count);
            boolean first = filled == 0;
            filled += count;
            if (first && !cancelled.getAsBoolean() && !finished.getAsBoolean()) ready.run();
        }
        if (cancelled.getAsBoolean()) return null;
        if (filled < RATE / 10) return Outcome.noSpeech();
        return Outcome.phrase(AudioClipRecorder.wav(all, filled, RATE));
    }

    /** Terminal callbacks may synchronously run inference: they must occur only after capture returns. */
    static void captureAndDeliver(Supplier<Outcome> capture, BooleanSupplier cancelled, Listener listener) {
        Outcome outcome = capture.get();
        if (cancelled.getAsBoolean() || outcome == null) return;
        if (outcome.wav != null) listener.onPhrase(outcome.wav);
        else if (outcome.error != null) listener.onError(outcome.error);
        else listener.onNoSpeech();
    }

    static final class Outcome {
        final byte[] wav;
        final String error;
        private Outcome(byte[] wav, String error) { this.wav = wav; this.error = error; }
        static Outcome phrase(byte[] wav) { return new Outcome(wav, null); }
        static Outcome error(String reason) { return new Outcome(null, reason); }
        static Outcome noSpeech() { return new Outcome(null, null); }
    }

    private Outcome capture(Listener listener, boolean manual, Source source) {
        AudioRecord recorder;
        try {
            int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            if (min <= 0) return Outcome.error("formato de micrófono no disponible");
            recorder = new AudioRecord(source.value, RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, RATE));
        } catch (RuntimeException e) {
            return Outcome.error("sin acceso al micrófono");
        }
        AcousticEchoCanceler echo = null;
        NoiseSuppressor noise = null;
        try {
            if (recorder.getState() != AudioRecord.STATE_INITIALIZED) { return Outcome.error("micrófono ocupado"); }
            int session = recorder.getAudioSessionId();
            try { if (AcousticEchoCanceler.isAvailable()) { echo = AcousticEchoCanceler.create(session); if (echo != null) echo.setEnabled(true); } }
            catch (RuntimeException ignored) { }
            try { if (NoiseSuppressor.isAvailable()) { noise = NoiseSuppressor.create(session); if (noise != null) noise.setEnabled(true); } }
            catch (RuntimeException ignored) { }
            recorder.startRecording();
            if (recorder.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) { return Outcome.error("micrófono ocupado"); }
            if (manual) {
                final AcousticEchoCanceler sessionEcho = echo;
                final NoiseSuppressor sessionNoise = noise;
                return manualCapture(frame -> recorder.read(frame, 0, frame.length),
                        () -> cancelled, () -> finishRequested, () -> {
                            listener.onCaptureInfo(new CaptureInfo(source, effectState(sessionEcho), effectState(sessionNoise)));
                            listener.onCaptureReady();
                        });
            }
            SpeechEndpointer endpointer = new SpeechEndpointer();
            // Se guarda un poco de antes de empezar a hablar para no cortar la primera sílaba.
            short[] all = new short[RATE * 17];
            int filled = 0, startAt = -1;
            short[] frame = new short[FRAME];
            boolean ready = false;
            while (!cancelled) {
                int read = recorder.read(frame, 0, FRAME);
                if (read <= 0) { return Outcome.error("el micrófono dejó de enviar audio"); }
                if (!ready && !cancelled) { ready = true; listener.onCaptureReady(); }
                if (startAt < 0 && filled > RATE) { // sin hablar todavía: solo se guarda el último medio segundo
                    int keep = RATE / 2;
                    System.arraycopy(all, filled - keep, all, 0, keep);
                    filled = keep;
                }
                if (filled + read > all.length) read = all.length - filled; // nunca pasa: TOO_LONG corta antes
                System.arraycopy(frame, 0, all, filled, read);
                filled += read;
                SpeechEndpointer.Event event = endpointer.feed(SpeechEndpointer.rms(frame, read), read * 1000 / RATE);
                switch (event) {
                    case SPEECH_STARTED:
                        startAt = Math.max(0, filled - RATE * 4 / 10); // 0,4 s antes: la primera sílaba
                        listener.onSpeechStarted();
                        break;
                    case SPEECH_ENDED:
                    case TOO_LONG: {
                        int from = Math.max(0, startAt);
                        short[] phrase = new short[filled - from];
                        System.arraycopy(all, from, phrase, 0, phrase.length);
                        return Outcome.phrase(AudioClipRecorder.wav(phrase, phrase.length, RATE));
                    }
                    case NO_SPEECH:
                        return Outcome.noSpeech();
                    default:
                        break;
                }
            }
            return null;
        } catch (RuntimeException failure) {
            return Outcome.error("fallo del micrófono");
        } finally {
            try { recorder.stop(); } catch (RuntimeException ignored) { }
            try { if (echo != null) echo.release(); } catch (RuntimeException ignored) { }
            try { if (noise != null) noise.release(); } catch (RuntimeException ignored) { }
            recorder.release();
        }
    }
}
