package salve.presentation.ui;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.PowerManager;
import androidx.appcompat.app.AlertDialog;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import salve.core.DeviceModelMemory;
import salve.core.ModelMemoryPolicy;
import salve.core.ModelResult;
import salve.core.SalveLLM;
import salve.core.voice.DirectAudioProbe;
import salve.core.voice.DirectAudioProbeJournal;
import salve.core.voice.DirectAudioReadiness;
import salve.core.trace.ExecutionTrace;
import salve.devices.EarCapture;

/** An explicitly started, foreground microphone test; only its textual interpretation and metrics are journaled. */
final class DirectAudioProbeDialog {
    private final Activity activity;
    private final ExecutorService inferenceChecks;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private AlertDialog dialog;
    private EarCapture capture;
    private DirectAudioProbeJournal currentJournal;
    private Future<?> preparation;
    private Runnable preparationTimeout;
    DirectAudioProbeDialog(Activity activity, ExecutorService inferenceChecks) {
        this.activity = activity;
        this.inferenceChecks = inferenceChecks;
    }
    void show() {
        dialog = new AlertDialog.Builder(activity).setTitle("Oido directo (prueba local)")
                .setMessage("Elige Escuchar (reconocimiento) o Modo llamada (ruta VOICE_COMMUNICATION). Primero se prepara el modelo local seleccionado (si hace falta). No hables hasta que el titulo diga HABLA AHORA. Habla con calma y pulsa Terminar y analizar cuando termines. Maximo 17 segundos. Gemma recibe el clip completo directamente y devuelve lo que oye literalmente, sin guardar la grabacion ni ejecutar herramientas. Su interpretacion textual no verificada y las metricas se guardan en el Registro de ejecucion local, que puedes borrar.")
                .setPositiveButton("Escuchar", null).setNeutralButton("Modo llamada", null).setNegativeButton("Cerrar", null).create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> { if (capture == null) start(EarCapture.Source.RECOGNITION); else stopAndAnalyze(); });
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> { if (capture == null) start(EarCapture.Source.COMMUNICATION); });
        });
        dialog.setOnDismissListener(d -> close());
        dialog.show();
    }
    /** A separate explicit synthetic test: no permission request, EarCapture, playback, or chat. */
    void showSynthetic() {
        String[] phrases = salve.core.voice.SyntheticAudioFixture.phrases();
        final int[] selected = {0};
        dialog = new AlertDialog.Builder(activity)
                .setTitle("Audio sintético local: elige una frase")
                .setSingleChoiceItems(phrases,0,(d,which)->selected[0]=which)
                .setPositiveButton("Probar sin micrófono",null)
                .setNeutralButton("Comparar Adreno/CPU",null).setNegativeButton("Cerrar",null).create();
        dialog.setOnDismissListener(d -> close());
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (preparation == null && !closed.get()) startSynthetic(phrases[selected[0]],false);
            });
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                if (preparation == null && !closed.get()) startSynthetic(phrases[selected[0]],true);
            });
        });
        dialog.show();
    }

    private boolean syntheticAllowed() {
        return !closed.get() && !LiveVoiceSession.isAnyShowing() && cool()
                && !ModelMemoryPolicy.underPressure(DeviceModelMemory.read(activity));
    }

    private void startSynthetic(String expected, boolean compareProjection) {
        if (!syntheticAllowed() || !salve.core.voice.NeuralVoice.diagnosticReady(activity)) {
            dialog.setTitle("Prueba sintética no disponible: requiere voz neuronal local ya inicializada y recursos suficientes.");
            return;
        }
        final SalveLLM engine = SalveLLM.getInstance(activity.getApplicationContext());
        final DirectAudioReadiness.Request request = engine.directAudioRequest();
        final DirectAudioProbeJournal record =
                new DirectAudioProbeJournal(ExecutionTrace.journal(activity), compareProjection ? "SYNTHETIC_TTS_PROJECTION_AB" : "SYNTHETIC_TTS");
        currentJournal = record;
        record.syntheticReference(expected);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(false);
        dialog.getListView().setEnabled(false);
        dialog.setTitle("Generando audio sintético en RAM; no se escucha ni graba.");
        final long deadline = SystemClock.elapsedRealtime() + 180_000L;
        java.util.function.BooleanSupplier stopped = () -> !syntheticAllowed()
                || Thread.currentThread().isInterrupted() || SystemClock.elapsedRealtime() >= deadline;
        try {
            preparation = inferenceChecks.submit(() -> {
                byte[] original = null, normalized = null;
                StringBuilder report = new StringBuilder("Referencia conocida: ").append(expected)
                        .append("\nVoz local sintetizada (no voz humana). No se activa micrófono ni altavoz.");
                boolean success = false;
                try {
                    if (stopped.getAsBoolean()) throw new java.util.concurrent.CancellationException();
                    // Synthesize first, release any newly loaded TTS engine before Gemma preflight.
                    original = salve.core.voice.NeuralVoice.diagnosticWav(activity.getApplicationContext(), expected);
                    if (stopped.getAsBoolean()) throw new java.util.concurrent.CancellationException();
                    DirectAudioProbe.Prepared audio = compareProjection ? null : DirectAudioProbe.prepare(original);
                    normalized = audio == null ? null : audio.wav;
                    ModelResult prep = engine.prepareDirectAudio(request, stopped);
                    record.preparation(prep);
                    if (!prep.isSuccess()) report.append("\nNo se preparó el modelo: ").append(prep.getError());
                    else if (compareProjection) {
                        report.append("\n\nComparación de proyector: mismo PCM original, modelo Hexagon, semilla y contexto. Sin normalización.");
                        DirectAudioProbe.Signal signal = DirectAudioProbe.inspect(original);
                        synchronized (engine) {
                            ModelResult a = engine.probeDirectAudioComparison(original, request, stopped, false);
                            String aStats = a.isSuccess() ? salve.core.GgufLlm.getLastStats() : "";
                            if (stopped.getAsBoolean()) throw new java.util.concurrent.CancellationException();
                            report.append("\n\n").append(syntheticTrial(record,"A: automático",signal,1.0,a,expected,aStats));
                            if (salve.core.voice.AudioProjectionComparison.canCompare(a,aStats)) {
                                ModelResult b = engine.probeDirectAudioComparison(original,request,stopped,true);
                                String bStats = b.isSuccess() ? salve.core.GgufLlm.getLastStats() : "";
                                if (stopped.getAsBoolean()) throw new java.util.concurrent.CancellationException();
                                report.append("\n\n").append(syntheticTrial(record,"B: CPU solicitado",signal,1.0,b,expected,bStats));
                                success = salve.core.voice.AudioProjectionComparison.matched(a,aStats,b,bStats);
                            }
                        }
                        String conclusion = success
                                ? "Par A/B confirmado por recibos. Compara los errores; una sola frase no demuestra una causa."
                                : "A/B no comparable: falta confirmar ambas rutas, tokens y condiciones; no se atribuye el fallo a ningún proyector.";
                        record.comparisonConclusion(conclusion);
                        report.append("\n\n").append(conclusion);
                    }
                    else {
                        ModelResult raw; String rawStats;
                        synchronized (engine) {
                            raw = engine.probeDirectAudio(original, request, stopped);
                            rawStats = raw.isSuccess() ? salve.core.GgufLlm.getLastStats() : "";
                        }
                        if (stopped.getAsBoolean()) throw new java.util.concurrent.CancellationException();
                        report.append("\n\n").append(syntheticTrial(record,"Original",audio.raw,1.0,raw,expected,rawStats));
                        success = raw.isSuccess();
                        if (raw.isSuccess() && !java.util.Arrays.equals(original,normalized) && !stopped.getAsBoolean()) {
                            ModelResult adjusted; String adjustedStats;
                            synchronized (engine) {
                                adjusted = engine.probeDirectAudio(normalized, request, stopped);
                                adjustedStats = adjusted.isSuccess() ? salve.core.GgufLlm.getLastStats() : "";
                            }
                            if (stopped.getAsBoolean()) throw new java.util.concurrent.CancellationException();
                            report.append("\n\n").append(syntheticTrial(record,"Normalizado",audio.processed,audio.gain,adjusted,expected,adjustedStats));
                            success &= adjusted.isSuccess();
                        } else {
                            report.append(raw.isSuccess() ? "\n\nNormalización: sin cambios de PCM; no se repite la inferencia." : "\n\nNormalización omitida por fallo de la primera inferencia.");
                        }
                    }
                    report.append("\n\nLa comparación mide esta voz sintética; no demuestra precisión con voces humanas.");
                    if (stopped.getAsBoolean()) throw new java.util.concurrent.CancellationException();
                    record.finishSynthetic(success);
                } catch (java.util.concurrent.CancellationException stoppedTest) {
                    record.cancel();
                    report.append("\nPrueba detenida por cancelación, tiempo o recursos.");
                } catch (RuntimeException | LinkageError | OutOfMemoryError failure) {
                    record.fail("No se pudo completar la síntesis o prueba local.");
                    report.append("\nNo se pudo completar la síntesis o prueba local.");
                } finally {
                    if (original != null) java.util.Arrays.fill(original,(byte)0);
                    if (normalized != null) java.util.Arrays.fill(normalized,(byte)0);
                }
                final String message=report.toString();
                activity.runOnUiThread(() -> {
                    preparation=null;
                    if (closed.get() || activity.isFinishing() || activity.isDestroyed() || currentJournal!=record) return;
                    currentJournal=null;
                    dialog.dismiss();
                    new AlertDialog.Builder(activity).setTitle("Resultado de audio sintético")
                            .setMessage(message).setPositiveButton("Cerrar",null).show();
                });
            });
        } catch (RejectedExecutionException stoppedTest) {
            record.cancel(); currentJournal=null; dialog.setTitle("No se pudo iniciar la prueba local.");
        }
    }

    private static String syntheticTrial(DirectAudioProbeJournal record, String label,
            DirectAudioProbe.Signal signal, double gain, ModelResult result, String expected, String nativeStats) {
        record.syntheticTrial(label,signal,gain,result,expected,nativeStats);
        return String.format(Locale.ROOT,"%s: %d ms, RMS %.0f, pico %d, ganancia %.2fx\n%s, %s, %d ms\n",
                label, signal.durationMs,signal.rms,signal.peak,gain,result.getStatus(),
                result.getProvider()==null?"motor no confirmado":result.getProvider(),result.getLatencyMillis())
                + (result.isSuccess() ? result.getText() + "\n"
                + salve.core.voice.SyntheticAudioFixture.score(expected,result.getText()) : result.getError())
                + (nativeStats.isEmpty() ? "" : "\n" + nativeStats);
    }
    private boolean cool() {
        if (DeviceModelMemory.severeHeat(activity)) return false;
        if (Build.VERSION.SDK_INT < 29) return true;
        PowerManager pm = (PowerManager) activity.getSystemService(Context.POWER_SERVICE);
        return pm != null && pm.getCurrentThermalStatus() < PowerManager.THERMAL_STATUS_MODERATE;
    }
    private void start(EarCapture.Source source) {
        if (closed.get() || capture != null || preparation != null) return;
        if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            dialog.setMessage("Permite el microfono desde los ajustes de Android para hacer esta prueba."); return;
        }
        if (LiveVoiceSession.isAnyShowing() || !cool() || ModelMemoryPolicy.underPressure(DeviceModelMemory.read(activity))) {
            dialog.setMessage("Termina la conversacion de voz y espera a que haya memoria y temperatura adecuadas."); return;
        }
        SalveLLM engine = SalveLLM.getInstance(activity.getApplicationContext());
        final DirectAudioReadiness.Request request = engine.directAudioRequest();
        final DirectAudioProbeJournal record = new DirectAudioProbeJournal(ExecutionTrace.journal(activity), source.name());
        currentJournal = record;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(false);
        dialog.setTitle("Preparando modelo local");
        dialog.setMessage("Espera. Todavia no hables. El microfono sigue apagado. Cerrar cancela la preparacion.");
        preparationTimeout = () -> {
            if (!closed.get() && preparation != null) dialog.setMessage(
                    "Limite de preparacion alcanzado. Deteniendo la carga; puedes cerrar. No se activo el microfono.");
        };
        main.postDelayed(preparationTimeout, DirectAudioReadiness.PREPARATION_LIMIT_MS);
        try {
            preparation = inferenceChecks.submit(() -> {
                ModelResult result = engine.prepareDirectAudio(request, closed::get);
                activity.runOnUiThread(() -> prepared(engine, request, source, record, result));
            });
        } catch (RejectedExecutionException stopped) {
            clearPreparationTimeout();
            record.cancel();
            currentJournal = null;
            resetUi("No se pudo iniciar la preparacion del modelo.");
        }
    }

    private void clearPreparationTimeout() {
        if (preparationTimeout != null) main.removeCallbacks(preparationTimeout);
        preparationTimeout = null;
    }

    private void prepared(SalveLLM engine, DirectAudioReadiness.Request request, EarCapture.Source source,
                          DirectAudioProbeJournal record, ModelResult result) {
        preparation = null;
        clearPreparationTimeout();
        if (closed.get() || currentJournal != record || activity.isFinishing() || activity.isDestroyed()) {
            record.cancel();
            return;
        }
        // A worker result may arrive late (even after a selection change). Never open the mic then.
        if (result.isSuccess() && request.expired(SystemClock.elapsedRealtime()))
            result = ModelResult.failure(ModelResult.Status.TIMEOUT, "Limite de preparacion alcanzado.", result.getLatencyMillis());
        if (result.isSuccess() && (!engine.directAudioCaptureAllowed(request) || LiveVoiceSession.isAnyShowing()
                || !cool() || activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED))
            result = ModelResult.failure(ModelResult.Status.UNAVAILABLE,
                    "Cambio el modelo, la conversacion de voz, los recursos o el permiso. Repite la prueba.", result.getLatencyMillis());
        record.preparation(result);
        if (!result.isSuccess()) {
            currentJournal = null;
            resetUi(result.getError() + " No se activo el microfono.");
            return;
        }
        startCapture(engine, request, source, record);
    }

    private void startCapture(SalveLLM engine, DirectAudioReadiness.Request request,
                              EarCapture.Source source, DirectAudioProbeJournal record) {
        dialog.setTitle("Preparando el microfono");
        dialog.setMessage("Modelo local cargado; archivo de oidos presente. Espera al aviso HABLA AHORA.");
        final EarCapture own = new EarCapture();
        capture = own;
        own.startManual(new EarCapture.Listener() {
            private String captureInfo = "Fuente y efectos no confirmados.";
            @Override public void onCaptureInfo(EarCapture.CaptureInfo info) { captureInfo = info.summary(); record.captureReady(captureInfo); }
            @Override public void onSpeechStarted() { }
            @Override public void onCaptureReady() { activity.runOnUiThread(() -> {
                if (!closed.get() && capture == own) { dialog.setTitle("HABLA AHORA"); dialog.setMessage("Grabando: el microfono ya recibe audio. Habla con calma y pulsa Terminar y analizar al acabar (maximo 17 segundos).\n" + captureInfo); dialog.getButton(AlertDialog.BUTTON_POSITIVE).setText("Terminar y analizar"); dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true); }
            }); }
            @Override public void onPhrase(byte[] wav) {
                if (closed.get()) return;
                activity.runOnUiThread(() -> { if (!closed.get() && capture == own) { dialog.setTitle("Analizando el audio"); dialog.setMessage("Interpretando literalmente el clip completo, sin dictado intermedio..."); dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false); } });
                final String message;
                try {
                    DirectAudioProbe.Prepared audio = DirectAudioProbe.prepare(wav);
                    String stats = String.format(Locale.getDefault(),
                            "Audio original: %d ms; RMS %.0f; pico %d.\nAudio preparado: %d ms; RMS %.0f; pico %d; ganancia %.2fx. Clip completo, sin recorte.",
                            audio.raw.durationMs, audio.raw.rms, audio.raw.peak,
                            audio.processed.durationMs, audio.processed.rms, audio.processed.peak, audio.gain);
                    record.signal(stats);
                    ModelResult result = engine.probeDirectAudio(audio.wav, request, closed::get);
                    if (closed.get()) { record.cancel(); return; }
                    record.complete(result);
                    message = captureInfo + "\n" + stats + "\n\n" + (result.isSuccess()
                            ? "Interpretacion literal no verificada (" + result.getProvider() + ", " + result.getLatencyMillis() + " ms):\n" + result.getText()
                            : "No se verifico la comprension: " + result.getError());
                } catch (RuntimeException failure) { record.fail("No se pudo validar el audio capturado."); finish(own,"No se pudo validar el audio capturado."); return; }
                finish(own,message);
            }
            @Override public void onNoSpeech() { record.fail("No se capturo suficiente audio."); finish(own,"No se capturo suficiente audio. Pulsa Escuchar otra vez si quieres repetir."); }
            @Override public void onError(String reason) { record.fail("Fallo de captura."); finish(own,"No pude capturar una frase."); }
        }, source);
    }
    private void stopAndAnalyze() {
        EarCapture own = capture;
        if (closed.get() || own == null || !dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled()) return;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        dialog.setTitle("Terminando la captura"); dialog.setMessage("Terminando la captura...");
        own.finishPhrase();
    }
    private void finish(EarCapture own, String message) { activity.runOnUiThread(() -> {
        if (closed.get() || capture != own || activity.isFinishing() || activity.isDestroyed()) return;
        capture=null; currentJournal=null; resetUi(message);
    }); }
    private void resetUi(String message) {
        if (closed.get()) return;
        dialog.setTitle("Oido directo (prueba local)");
        dialog.setMessage(message);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setText("Escuchar");
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(true);
    }
    void close() {
        if (!closed.compareAndSet(false,true)) return;
        clearPreparationTimeout();
        Future<?> pending = preparation; preparation=null;
        if(pending!=null) pending.cancel(true);
        EarCapture old=capture; capture=null; if(old!=null) old.cancel();
        DirectAudioProbeJournal record=currentJournal; currentJournal=null; if(record!=null) record.cancel();
        if(dialog!=null && dialog.isShowing()) dialog.dismiss();
    }
}
