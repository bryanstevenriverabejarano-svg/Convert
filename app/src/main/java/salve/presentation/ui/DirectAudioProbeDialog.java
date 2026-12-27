package salve.presentation.ui;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.PowerManager;
import androidx.appcompat.app.AlertDialog;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import salve.core.DeviceModelMemory;
import salve.core.ModelMemoryPolicy;
import salve.core.ModelResult;
import salve.core.SalveLLM;
import salve.core.voice.DirectAudioProbe;
import salve.core.voice.DirectAudioProbeJournal;
import salve.core.trace.ExecutionTrace;
import salve.devices.EarCapture;

/** An explicitly started, foreground microphone test; only its textual interpretation and metrics are journaled. */
final class DirectAudioProbeDialog {
    private final Activity activity;
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private AlertDialog dialog;
    private EarCapture capture;
    private DirectAudioProbeJournal currentJournal;
    DirectAudioProbeDialog(Activity activity) { this.activity = activity; }
    void show() {
        dialog = new AlertDialog.Builder(activity).setTitle("Oido directo (prueba local)")
                .setMessage("Elige Escuchar (reconocimiento) o Modo llamada (ruta VOICE_COMMUNICATION). Espera a que el titulo diga HABLA AHORA. Habla con calma y pulsa Terminar y analizar cuando termines. Maximo 17 segundos. Gemma recibe el audio directamente, sin guardar la grabacion ni ejecutar herramientas. Su interpretacion textual no verificada y las metricas se guardan en el Registro de ejecucion local, que puedes borrar.")
                .setPositiveButton("Escuchar", null).setNeutralButton("Modo llamada", null).setNegativeButton("Cerrar", null).create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> { if (capture == null) start(EarCapture.Source.RECOGNITION); else stopAndAnalyze(); });
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> { if (capture == null) start(EarCapture.Source.COMMUNICATION); });
        });
        dialog.setOnDismissListener(d -> close());
        dialog.show();
    }
    private boolean cool() {
        if (DeviceModelMemory.severeHeat(activity)) return false;
        if (Build.VERSION.SDK_INT < 29) return true;
        PowerManager pm = (PowerManager) activity.getSystemService(Context.POWER_SERVICE);
        return pm != null && pm.getCurrentThermalStatus() < PowerManager.THERMAL_STATUS_MODERATE;
    }
    private void start(EarCapture.Source source) {
        if (closed.get() || capture != null) return;
        if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            dialog.setMessage("Permite el microfono desde los ajustes de Android para hacer esta prueba."); return;
        }
        if (LiveVoiceSession.isAnyShowing() || !cool() || ModelMemoryPolicy.underPressure(DeviceModelMemory.read(activity))) {
            dialog.setMessage("Termina la conversacion de voz y espera a que haya memoria y temperatura adecuadas."); return;
        }
        SalveLLM engine = SalveLLM.getInstance(activity.getApplicationContext());
        if (!engine.supportsAudio() || engine.isLoading()) {
            dialog.setMessage("Primero activa y comprueba el modelo local con sus oidos."); return;
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(false);
        dialog.setTitle("Preparando el microfono"); dialog.setMessage("Espera. Todavia no hables. Puedes cerrar para cancelar.");
        final EarCapture own = new EarCapture(); capture = own;
        final DirectAudioProbeJournal record = new DirectAudioProbeJournal(ExecutionTrace.journal(activity), source.name());
        currentJournal = record;
        own.startManual(new EarCapture.Listener() {
            private String captureInfo = "Fuente y efectos no confirmados.";
            @Override public void onCaptureInfo(EarCapture.CaptureInfo info) { captureInfo = info.summary(); record.captureReady(captureInfo); }
            @Override public void onSpeechStarted() { }
            @Override public void onCaptureReady() { activity.runOnUiThread(() -> {
                if (!closed.get() && capture == own) { dialog.setTitle("HABLA AHORA"); dialog.setMessage("Grabando: el microfono ya recibe audio. Habla con calma y pulsa Terminar y analizar al acabar (maximo 17 segundos).\n" + captureInfo); dialog.getButton(AlertDialog.BUTTON_POSITIVE).setText("Terminar y analizar"); dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true); }
            }); }
            @Override public void onPhrase(byte[] wav) {
                if (closed.get()) return;
                activity.runOnUiThread(() -> { if (!closed.get() && capture == own) { dialog.setTitle("Analizando el audio"); dialog.setMessage("Comprendiendo el audio sin dictado..."); dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false); } });
                final String message;
                try {
                    DirectAudioProbe.Prepared audio = DirectAudioProbe.prepare(wav);
                    String stats = String.format(Locale.getDefault(),
                            "Audio original: %d ms; RMS %.0f; pico %d.\nAudio preparado: %d ms; RMS %.0f; pico %d; ganancia %.2fx.",
                            audio.raw.durationMs, audio.raw.rms, audio.raw.peak,
                            audio.processed.durationMs, audio.processed.rms, audio.processed.peak, audio.gain);
                    record.signal(stats);
                    ModelResult result = engine.probeDirectAudio(audio.wav, closed::get);
                    if (closed.get()) { record.cancel(); return; }
                    record.complete(result);
                    message = captureInfo + "\n" + stats + "\n\n" + (result.isSuccess()
                            ? "Respuesta directa (" + result.getProvider() + ", " + result.getLatencyMillis() + " ms):\n" + result.getText()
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
        capture=null; currentJournal=null; dialog.setTitle("Oido directo (prueba local)"); dialog.setMessage(message); dialog.getButton(AlertDialog.BUTTON_POSITIVE).setText("Escuchar"); dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true); dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(true);
    }); }
    void close() {
        if (!closed.compareAndSet(false,true)) return;
        EarCapture old=capture; capture=null; if(old!=null) old.cancel();
        DirectAudioProbeJournal record=currentJournal; currentJournal=null; if(record!=null) record.cancel();
        if(dialog!=null && dialog.isShowing()) dialog.dismiss();
    }
}
