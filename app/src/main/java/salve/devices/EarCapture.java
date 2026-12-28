package salve.devices;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.NoiseSuppressor;

import salve.core.voice.SpeechEndpointer;
import salve.core.voice.VoiceCaptureIndicator;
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
        default void onCaptureCleanup(String info) { }
        /** Last callback: recorder and its route have exited, including cancellation before PCM. */
        default void onCaptureTerminated() { }
        void onSpeechStarted();
        void onPhrase(byte[] wav);
        void onNoSpeech();
        void onError(String reason);
    }

    /** Capture source: conversation can borrow its explicit communication lease. */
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
        private final String routing;
        /** Device type only, never its ID, address or name. */
        public final int inputType;
        CaptureInfo(Source source, EffectState echo, EffectState noise) {
            this(source,echo,noise,"",-1);
        }
        CaptureInfo(Source source,EffectState echo,EffectState noise,String routing) {
            this(source,echo,noise,routing,-1);
        }
        CaptureInfo(Source source,EffectState echo,EffectState noise,String routing,int inputType) {
            this.source = source; this.echo = echo; this.noise = noise; this.routing=routing; this.inputType=inputType;
        }
        public String summary() {
            return "Fuente: " + source.label + "; eco: " + echo.label + "; ruido: " + noise.label + "."
                    + (routing.isEmpty()?"":" "+routing);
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
    private final VoiceCaptureIndicator.Lease captureVisual = VoiceCaptureIndicator.current().open();
    private Thread thread;
    private volatile AudioRecord activeRecorder;

    public void start(Listener listener) { start(listener, false, Source.RECOGNITION,null,false,null); }
    public void start(Listener listener,android.content.Context context) {
        start(listener,false,Source.RECOGNITION,context==null?null:context.getApplicationContext(),false,null);
    }

    /** A foreground conversation owns the communication lease; capture borrows it without changing
     * another app's mode or closing the conversation's route at the end of one phrase. */
    public void startConversation(Listener listener,android.content.Context context,
                                  salve.core.voice.CommunicationAudioSession session) {
        start(listener,false,Source.COMMUNICATION,context==null?null:context.getApplicationContext(),false,
                java.util.Objects.requireNonNull(session));
    }
    /** Explicit foreground recording: no silence endpoint; the user finishes or the 17 s cap does. */
    public void startManual(Listener listener) { startManual(listener, Source.RECOGNITION); }
    public void startManual(Listener listener, Source source) { startManual(listener,source,null,false); }
    /** User-triggered test; speaker selection is separately explicit and temporary. */
    public void startManual(Listener listener,Source source,android.content.Context context,boolean explicitSpeaker) {
        start(listener,true,java.util.Objects.requireNonNull(source),context==null?null:context.getApplicationContext(),explicitSpeaker,null);
    }

    private void start(Listener listener, boolean manual, Source source,android.content.Context context,boolean explicitSpeaker,salve.core.voice.CommunicationAudioSession borrowed) {
        thread = new Thread(() -> run(listener, manual, source,context,explicitSpeaker,borrowed), "salve-oidos-frase");
        thread.start();
    }

    /** Stop gracefully at the next PCM frame; unlike cancel(), deliver the completed phrase. */
    public void finishPhrase() { finishRequested = true; captureVisual.close(); }

    public void cancel() {
        cancelled = true;
        captureVisual.close();
        AudioRecord recorder=activeRecorder;
        if(recorder!=null)try{recorder.stop();}catch(RuntimeException ignored){}
        if (thread != null) thread.interrupt();
    }

    private void run(Listener listener, boolean manual, Source source,android.content.Context context,boolean explicitSpeaker,salve.core.voice.CommunicationAudioSession borrowed) {
        captureAndDeliver(() -> captureScoped(listener,manual,source,context,explicitSpeaker,borrowed), () -> cancelled, listener, captureVisual);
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
        captureAndDeliver(capture, cancelled, listener, null);
    }

    static void captureAndDeliver(Supplier<Outcome> capture, BooleanSupplier cancelled, Listener listener,
                                  VoiceCaptureIndicator.Lease visual) {
        try {
            Outcome outcome;
            try { outcome = capture.get(); }
            finally { if (visual != null) visual.close(); }
            if (outcome == null) return;
            if (cancelled.getAsBoolean()) {
                if (outcome.wav != null) java.util.Arrays.fill(outcome.wav, (byte) 0);
                return;
            }
            if (outcome.wav != null) listener.onPhrase(outcome.wav);
            else if (outcome.error != null) listener.onError(outcome.error);
            else listener.onNoSpeech();
        } finally { listener.onCaptureTerminated(); }
    }

    static final class Outcome {
        final byte[] wav;
        final String error;
        private Outcome(byte[] wav, String error) { this.wav = wav; this.error = error; }
        static Outcome phrase(byte[] wav) { return new Outcome(wav, null); }
        static Outcome error(String reason) { return new Outcome(null, reason); }
        static Outcome noSpeech() { return new Outcome(null, null); }
    }

    private Outcome captureScoped(Listener listener,boolean manual,Source source,android.content.Context context,boolean explicitSpeaker,salve.core.voice.CommunicationAudioSession borrowed) {
        if(cancelled)return null;
        salve.core.voice.CommunicationAudioSession.Port port=null;
        if(context!=null)try { port=AndroidCommunicationAudio.port(context); } catch(RuntimeException ignored){}
        if(borrowed!=null) {
            final salve.core.voice.CommunicationAudioSession.Port selectedPort=port;
            return borrowedCommunicationCapture(borrowed,()->cancelled,
                    session->capture(listener,manual,source,selectedPort,session));
        }
        if(!manual || source!=Source.COMMUNICATION)return capture(listener,manual,source,port,null);
        final salve.core.voice.CommunicationAudioSession.Port selectedPort=port;
        return communicationCapture(selectedPort,explicitSpeaker,()->cancelled,
                session->capture(listener,manual,source,selectedPort,session),listener);
    }

    /** Do not close a caller-owned lease. Cancel or discard a phrase if that owner exits or loses
     * its mode while recording. A rejected/expired lease never becomes recognition silently. */
    static Outcome borrowedCommunicationCapture(salve.core.voice.CommunicationAudioSession session,
            BooleanSupplier cancelled,java.util.function.Function<salve.core.voice.CommunicationAudioSession,Outcome> capture) {
        if(cancelled.getAsBoolean())return null;
        if(!session.requested() || !session.captureModeSafe())
            return Outcome.error("El modo llamada ya no está disponible; micrófono no iniciado.");
        session.recheckOutput();
        Outcome result=capture.apply(session);
        if(cancelled.getAsBoolean())return null;
        if(!session.requested() || !session.captureModeSafe())
            return Outcome.error("Cambió el modo de comunicación; audio descartado.");
        return result;
    }
    /** Testable foreground session boundary: release before the outer delivery callback/inference. */
    static Outcome communicationCapture(salve.core.voice.CommunicationAudioSession.Port port,boolean explicitSpeaker,
            BooleanSupplier cancelled,java.util.function.Function<salve.core.voice.CommunicationAudioSession,Outcome> capture,Listener listener) {
        if(cancelled.getAsBoolean())return null;
        // Only this explicit foreground test may request the mode. Do not join someone else's call.
        salve.core.voice.CommunicationAudioSession session=salve.core.voice.CommunicationAudioSession.enter(port,explicitSpeaker);
        try {
            if(!session.requested())return Outcome.error("No se pudo adquirir modo comunicación. "+session.summary(-1));
            if(cancelled.getAsBoolean())return null;
            if(!session.captureModeSafe())return Outcome.error("Otra comunicación activa; micrófono no iniciado.");
            Outcome result=capture.apply(session);
            if(!session.captureModeSafe())return Outcome.error("Cambió el modo de comunicación; audio descartado.");
            return result;
        } finally {
            // Terminal inference runs only AFTER AudioRecord/effects are released and our mode is cleared.
            session.close();
            listener.onCaptureCleanup(session.cleanupSummary());
        }
    }

    private static int routedInput(AudioRecord recorder) {
        try {
            android.media.AudioDeviceInfo device=recorder.getRoutedDevice();
            return device==null?-1:device.getType();
        } catch(RuntimeException unknown){return -1;}
    }
    private static String routing(AudioRecord recorder,salve.core.voice.CommunicationAudioSession.Port port,
            salve.core.voice.CommunicationAudioSession session) {
        int input=routedInput(recorder);
        if(session!=null)return session.summary(input)+" Samsung Enfoque de voz: no confirmado (se elige en el panel del sistema si aparece).";
        if(port==null)return "";
        return "Modo efectivo: "+salve.core.voice.CommunicationAudioSession.modeName(salve.core.voice.CommunicationAudioSession.readMode(port))
                +"; entrada real: "+salve.core.voice.CommunicationAudioSession.deviceTypeName(input)
                +"; salida de comunicación: "+salve.core.voice.CommunicationAudioSession.deviceTypeName(salve.core.voice.CommunicationAudioSession.communicationType(port))+".";
    }

    private Outcome capture(Listener listener, boolean manual, Source source,
            salve.core.voice.CommunicationAudioSession.Port port,salve.core.voice.CommunicationAudioSession session) {
        AudioRecord recorder;
        try {
            int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            if (min <= 0) return Outcome.error("formato de micrófono no disponible");
            recorder = new AudioRecord(source.value, RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, RATE));
        } catch (RuntimeException e) {
            return Outcome.error("sin acceso al micrófono");
        }
        activeRecorder=recorder;
        AcousticEchoCanceler echo = null;
        NoiseSuppressor noise = null;
        try {
            if(cancelled)return null;
            if (recorder.getState() != AudioRecord.STATE_INITIALIZED) { return Outcome.error("micrófono ocupado"); }
            int audioSessionId = recorder.getAudioSessionId();
            try { if (AcousticEchoCanceler.isAvailable()) { echo = AcousticEchoCanceler.create(audioSessionId); if (echo != null) echo.setEnabled(true); } }
            catch (RuntimeException ignored) { }
            try { if (NoiseSuppressor.isAvailable()) { noise = NoiseSuppressor.create(audioSessionId); if (noise != null) noise.setEnabled(true); } }
            catch (RuntimeException ignored) { }
            if(cancelled)return null;
            if(session!=null && (!session.requested()||!session.captureModeSafe()))return Outcome.error("Otra comunicación activa; micrófono no iniciado.");
            recorder.startRecording();
            if(cancelled)return null;
            if (recorder.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) { return Outcome.error("micrófono ocupado"); }
            if (manual) {
                final AcousticEchoCanceler sessionEcho = echo;
                final NoiseSuppressor sessionNoise = noise;
                final int[] frames={0};
                return manualCapture(frame -> {
                            if(session!=null && frames[0]++%50==0) {
                                session.recheckOutput();
                                if(!session.requested()||!session.captureModeSafe())return -1;
                            }
                            return recorder.read(frame, 0, frame.length);
                        },
                        () -> cancelled, () -> finishRequested, () -> {
                            captureVisual.ready();
                            listener.onCaptureInfo(new CaptureInfo(source, effectState(sessionEcho), effectState(sessionNoise),routing(recorder,port,session),routedInput(recorder)));
                            listener.onCaptureReady();
                        });
            }
            SpeechEndpointer endpointer = new SpeechEndpointer();
            // Se guarda un poco de antes de empezar a hablar para no cortar la primera sílaba.
            short[] all = new short[RATE * 17];
            int filled = 0, startAt = -1;
            short[] frame = new short[FRAME];
            boolean ready = false;
            int routeFrames=0;
            while (!cancelled) {
                if(session!=null && routeFrames++%50==0){
                    session.recheckOutput();
                    if(!session.requested()||!session.captureModeSafe())return Outcome.error("Cambió el modo de comunicación; audio descartado.");
                }
                int read = recorder.read(frame, 0, FRAME);
                if (read <= 0) { return Outcome.error("el micrófono dejó de enviar audio"); }
                if (!ready && !cancelled) {
                    ready=true;
                    captureVisual.ready();
                    if(port!=null)listener.onCaptureInfo(new CaptureInfo(source,effectState(echo),effectState(noise),routing(recorder,port,session),routedInput(recorder)));
                    listener.onCaptureReady();
                }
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
            captureVisual.close();
            activeRecorder=null;
            try { recorder.stop(); } catch (RuntimeException ignored) { }
            try { if (echo != null) echo.release(); } catch (RuntimeException ignored) { }
            try { if (noise != null) noise.release(); } catch (RuntimeException ignored) { }
            try { recorder.release(); } catch(RuntimeException ignored) { }
        }
    }
}
