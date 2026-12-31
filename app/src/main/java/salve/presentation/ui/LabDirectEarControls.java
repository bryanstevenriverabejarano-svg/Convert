package salve.presentation.ui;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.Arrays;
import java.util.function.BooleanSupplier;
import salve.core.MapDirectEarBridge;
import salve.core.scene.LabEarCommandAdmission;
import salve.core.scene.ObjectLab;
import salve.core.memory.MapEarFlight;
import salve.core.voice.EarMode;
import salve.core.voice.VoiceCaptureIndicator;
import salve.devices.EarCapture;

/** Foreground single-utterance direct ears for the live object laboratory. Never submits to chat, speaks,
 * changes audio settings permanently, falls back to Android, or automatically executes speech. */
final class LabDirectEarControls implements AutoCloseable {
    interface View {
        void status(String button, String message);
        void propose(LabEarCommandAdmission.Proposal proposal);
    }
    private final Activity host;
    private final long ownerStamp;
    private final BooleanSupplier foreground;
    private final View view;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile Run current;
    private volatile boolean closed;

    private static final class Run {
        final MapDirectEarBridge lease;
        final ObjectLab.Snapshot captured;
        final String lastTouched;
        final MapEarFlight flight = new MapEarFlight();
        volatile Thread preparation;
        volatile EarCapture capture;
        volatile long decodingAt;
        volatile boolean discarded;
        volatile LabEarCommandAdmission.Proposal proposal;
        volatile String detail = "No pude reconocer una orden de este laboratorio. No he cambiado nada.";
        Run(MapDirectEarBridge lease,ObjectLab.Snapshot captured,String lastTouched) { this.lease=lease;this.captured=captured;this.lastTouched=lastTouched; }
    }

    LabDirectEarControls(Activity host,long ownerStamp,BooleanSupplier foreground,View view) {
        this.host = host; this.ownerStamp = ownerStamp; this.foreground = foreground; this.view = view;
    }
    boolean busy() { return current != null; }
    private boolean inScene(){return !closed&&!host.isFinishing()&&!host.isDestroyed()&&foreground.getAsBoolean();}
    private boolean visible() {return inScene()&&host.hasWindowFocus();}

    /** Reject existing audio instead of pausing somebody else's call, wake word or conversation. */
    private boolean audioQuiet(boolean beforeCapture) {
        try {
            AudioManager audio = (AudioManager)host.getSystemService(Context.AUDIO_SERVICE);
            if (audio == null || audio.isMusicActive() || LiveVoiceSession.isAnyShowing()
                    || salve.services.VoiceForegroundService.isRunning()
                    || salve.services.WakeWordService.isEnabled(host)
                    || host.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                return false;
            return !beforeCapture || (audio.getMode() == AudioManager.MODE_NORMAL
                    && audio.getActiveRecordingConfigurations().isEmpty()
                    && !VoiceCaptureIndicator.current().isActive());
        } catch (RuntimeException unavailable) { return false; }
    }

    private boolean stopped(Run run) {
        return closed || current != run || run.discarded || run.flight.stopped() || !foreground.getAsBoolean()
                || host.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED || !run.lease.allowed();
    }

    private final Runnable watchdog = new Runnable() {
        @Override public void run() {
            Run run = current;
            if (run == null || closed) return;
            MapEarFlight.Phase p = run.flight.phase();
            if (p == MapEarFlight.Phase.CANCELLED || p == MapEarFlight.Phase.TERMINATED) return;
            if (!visible() || stopped(run) || !audioQuiet(p == MapEarFlight.Phase.PREPARING)
                    || (p == MapEarFlight.Phase.PREPARING && run.lease.preparationExpired())
                    || ((p == MapEarFlight.Phase.CAPTURING || p == MapEarFlight.Phase.READY) && !run.lease.ready())
                    || (p == MapEarFlight.Phase.DECODING && SystemClock.elapsedRealtime() - run.decodingAt > 120000L)) {
                cancel();
                return;
            }
            main.postDelayed(this, 200);
        }
    };

    /** Only the explicit button calls this method; no auto-start or rearming. */
    void click(ObjectLab.Snapshot captured,String lastTouched) {
        if (!visible()) return;
        Run run = current;
        if (run != null) {
            if (run.flight.requestFinish()) {
                EarCapture capture = run.capture;
                if (capture != null) capture.finishPhrase();
                view.status("Cancelar oídos", "Terminando la captura; espera la interpretación local.");
            } else cancel();
            return;
        }
        if(captured==null){view.status("Oídos de Salve", "El laboratorio ya no está disponible. No se abrió el micrófono.");return;}
        if(host.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            view.status("Oídos de Salve", "Activa el permiso de micrófono y vuelve a abrir el laboratorio. No se abrió el micrófono.");return;
        }
        if (!audioQuiet(true)) {
            view.status("Oídos de Salve", "Termina la voz, música, palabra de activación u otra escucha. Comprueba el permiso de micrófono.");
            return;
        }
        MapDirectEarBridge lease;
        try { lease = MapDirectEarBridge.open(host, ownerStamp); }
        catch (RuntimeException unavailable) { lease = null; }
        if (lease == null) {
            view.status("Oídos de Salve", "Necesito la sesión de propietario y los oídos BF16 del Gemma local ya seleccionado. No se usará dictado automáticamente.");
            return;
        }
        final Run started = new Run(lease,captured,lastTouched);
        current = started;
        view.status("Cancelar oídos", "Preparando los oídos locales. Espera: el micrófono sigue apagado.");
        try {
            Thread worker = new Thread(() -> {
                boolean ready = false;
                try { ready = started.lease.prepare(() -> stopped(started) || Thread.currentThread().isInterrupted()); }
                catch (RuntimeException | LinkageError | OutOfMemoryError unavailable) { /* closed below */ }
                final boolean prepared = ready;
                main.post(() -> afterPreparation(started, prepared));
            }, "salve-laboratorio-oidos-preparar");
            started.preparation = worker;
            worker.start();
            main.post(watchdog);
        } catch (RuntimeException | LinkageError | OutOfMemoryError unavailable) {
            started.detail = "No pude preparar los oídos. El micrófono no se abrió.";
            finish(started);
        }
    }

    private void afterPreparation(Run run, boolean prepared) {
        run.preparation = null;
        if (!prepared || stopped(run) || !visible() || !audioQuiet(true)
                || run.lease.preparationExpired() || !run.lease.ready() || !run.flight.startCapture()) {
            run.detail = "No se confirmó Gemma local, BF16 y Hexagon, o cambió el permiso/estado. El micrófono no se abrió.";
            finish(run); return;
        }
        view.status("Cancelar oídos", "Preparando el micrófono. Espera al aviso HABLA AHORA.");
        try {
            final EarCapture capture = new EarCapture();
            run.capture = capture;
            capture.startManual(new EarCapture.Listener() {
                @Override public void onCaptureReady() {
                    if (stopped(run) || !run.flight.captureReady()) { capture.cancel(); return; }
                    main.post(() -> {
                        if (current == run && visible() && !stopped(run)
                                && run.flight.phase() == MapEarFlight.Phase.READY)
                            view.status("Terminar y analizar", "HABLA AHORA · oídos de Salve (máximo 17 segundos).");
                    });
                }
                @Override public void onSpeechStarted() {}
                @Override public void onPhrase(byte[] wav) {
                    try {
                        if (stopped(run) || !run.flight.startDecode()) return;
                        run.decodingAt = SystemClock.elapsedRealtime();
                        main.post(() -> {
                            if (current == run && visible() && !stopped(run))
                                view.status("Cancelar oídos", "Interpretando audio directamente con el motor local…");
                        });
                        EarMode.Heard heard = run.lease.decode(wav, () -> stopped(run));
                        if (!stopped(run) && run.flight.allowsResult())
                            run.proposal = LabEarCommandAdmission.propose(heard,run.captured,run.lastTouched);
                        if (run.proposal == null)
                            run.detail = "No se confirmó una orden del laboratorio con voz y recibo local válidos. No he cambiado nada.";
                    } catch (RuntimeException | LinkageError | OutOfMemoryError unavailable) {
                        run.detail = "No pude interpretar el audio local. No se ha aplicado una orden ni usado dictado.";
                    } finally { if (wav != null) Arrays.fill(wav, (byte)0); }
                }
                @Override public void onNoSpeech() { run.detail = "No llegó una frase suficiente. No he cambiado nada."; }
                @Override public void onError(String reason) { run.detail = "No pude capturar una frase segura. No se ha aplicado una orden."; }
                @Override public void onCaptureTerminated() { finish(run); }
            }, EarCapture.Source.COMMUNICATION, host.getApplicationContext(), false);
        } catch (RuntimeException | LinkageError | OutOfMemoryError unavailable) {
            if (run.capture != null) run.capture.cancel();
            run.detail = "No pude abrir los oídos del laboratorio."; finish(run);
        }
    }

    /** Called only after preparation stopped or EarCapture's terminal cleanup, never by cancel().
     * Keep the lease until native work actually exits so a second click cannot overlap it. */
    private void finish(Run run) {
        MapEarFlight.Terminal terminal = run.flight.finish();
        if (terminal == MapEarFlight.Terminal.ALREADY) return;
        final boolean cancelled = terminal == MapEarFlight.Terminal.CANCELLED || run.discarded;
        final LabEarCommandAdmission.Proposal proposal = terminal == MapEarFlight.Terminal.RESULT
                && !closed && !cancelled && run.lease.allowed() ? run.proposal : null;
        run.proposal = null;
        run.lease.close();
        main.post(() -> {
            if (current != run) return;
            current = null;
            main.removeCallbacks(watchdog);
            if(!inScene()){if(proposal!=null)proposal.discard();return;}
            if(!visible()){
                if(proposal!=null)proposal.discard();
                // Reset the button even when a temporary loss of window focus leaves the card visible later.
                view.status("Oídos de Salve", "Escucha cancelada al perder el primer plano; no he aplicado ninguna orden.");return;
            }
            view.status("Oídos de Salve", cancelled || run.discarded ? "Escucha cancelada; no he aplicado ninguna orden." : run.detail);
            if (proposal != null && !run.discarded) view.propose(proposal); // explicit UI confirmation, never dispatch here
        });
    }

    void cancel() {
        Run run = current;
        if (run == null) return;
        run.discarded = true; // also reject a completed worker result whose UI callback has not run yet
        if (run.flight.stopped()) return;
        run.flight.cancel();
        main.removeCallbacks(watchdog);
        EarCapture capture = run.capture;
        if (capture != null) capture.cancel();
        Thread preparation = run.preparation;
        if (preparation != null) preparation.interrupt();
        if (visible()) view.status("Cancelando…", "Escucha cancelada; esperando que termine la limpieza del modelo o del micrófono.");
    }

    @Override public void close() {
        closed = true;
        cancel();
    }
}
