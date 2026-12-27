package salve.core.voice;

import salve.core.ModelResult;
import salve.core.trace.ExecutionJournal;

/** Only an explicitly started diagnostic. No microphone bytes, prompts, or conversation history. */
public final class DirectAudioProbeJournal {
    private final ExecutionJournal journal;
    private final String id;
    private boolean finished;

    public DirectAudioProbeJournal(ExecutionJournal journal, String source) {
        this.journal = journal;
        id = journal.begin("Oído directo · diagnóstico",
                "Prueba local voluntaria. Fuente: " + source
                + ". Guarda únicamente métricas técnicas e interpretación textual no verificada; no guarda audio.");
    }

    private void note(String kind, String text) {
        if (!finished && id != null) journal.append(id, kind, text);
    }

    /** Readiness is distinct from inference and does not establish that audio was understood. */
    public synchronized void preparation(ModelResult result) {
        note("PREPARACIÓN DEL MODELO", result.getStatus().name() + "; motor: "
                + (result.getProvider() == null ? "no confirmado" : result.getProvider())
                + "; tiempo: " + result.getLatencyMillis() + " ms");
        if (!result.isSuccess()) finish(result.getStatus() == ModelResult.Status.CANCELLED
                ? "CANCELADA" : "PRUEBA_FALLIDA");
    }

    public synchronized void captureReady(String info) {
        note("MICRÓFONO LISTO", info);
    }

    public synchronized void signal(String metrics) {
        note("MÉTRICAS DE AUDIO", metrics);
    }

    public synchronized void complete(ModelResult result) {
        if (finished) return;
        note("MODELO", result.getStatus().name() + "; motor: "
                + (result.getProvider() == null ? "no confirmado" : result.getProvider())
                + "; tiempo: " + result.getLatencyMillis() + " ms");
        if (result.isSuccess()) {
            note("INTERPRETACIÓN NO VERIFICADA", result.getText());
            finish("PRUEBA_TERMINADA");
        } else {
            if (DirectAudioProbe.FORMAT_ERROR.equals(result.getError()))
                note("FORMATO", DirectAudioProbe.FORMAT_ERROR);
            finish(result.getStatus() == ModelResult.Status.CANCELLED ? "CANCELADA" : "PRUEBA_FALLIDA");
        }
    }

    public synchronized void fail(String reason) {
        note("RESULTADO", reason);
        finish("PRUEBA_FALLIDA");
    }

    public synchronized void cancel() {
        finish("CANCELADA");
    }

    private void finish(String status) {
        if (finished) return;
        finished = true;
        if (id != null) journal.finish(id, status);
    }
}
