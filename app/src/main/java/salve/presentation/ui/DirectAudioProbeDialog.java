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
                .setMessage("Pulsa Modo llamada para la comunicación temporal con altavoz solo si no hay auriculares, Bluetooth o USB. En Otras rutas puedes elegir Reconocimiento o conservar la salida. No hay llamada telefónica. Primero se prepara el modelo local seleccionado (si hace falta). No hables hasta que el titulo diga HABLA AHORA. Habla con calma y pulsa Terminar y analizar cuando termines. Maximo 17 segundos. Gemma recibe el clip completo directamente y devuelve lo que oye literalmente, sin guardar la grabacion ni ejecutar herramientas. Su interpretacion textual no verificada y las metricas se guardan en el Registro de ejecucion local, que puedes borrar.")
                .setPositiveButton("Modo llamada", null).setNeutralButton("Otras rutas", null).setNegativeButton("Cerrar", null).create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> { if (capture == null) start(EarCapture.Source.COMMUNICATION,true); else stopAndAnalyze(); });
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> { if (capture == null) chooseCallRoute(); });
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
                .setNeutralButton("Comparaciones",null).setNegativeButton("Cerrar",null).create();
        dialog.setOnDismissListener(d -> close());
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (preparation == null && !closed.get()) startSynthetic(phrases[selected[0]],SyntheticMode.NORMAL);
            });
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                if (preparation == null && !closed.get()) showComparisons(phrases[selected[0]]);
            });
        });
        dialog.show();
    }

    private enum SyntheticMode { NORMAL, PROJECTOR_BACKEND, PROJECTOR_ARTIFACT, BF16_BACKEND, GROUNDING_SPEECH, GROUNDING_NOISE, GROUNDING_SILENCE, PRESENCE_SUITE, TONE_PILOT }

    private void showComparisons(String expected) {
        new AlertDialog.Builder(activity).setTitle("Comparaciones de audio sintético")
                .setItems(new String[]{"Adreno frente a CPU (F16 anterior)",
                        "F16 actual frente a BF16 oficial (ambos CPU)",
                        "BF16 oficial: CPU frente a Adreno (diagnóstico)",
                        "Descargar o verificar BF16 oficial (987 MB)",
                          "Oído anterior / aislado actual / literal (misma frase)",
                          "Oído anterior / aislado actual / literal (ruido sintético)",
                          "Silencio PCM exacto: comprobar abstención",
                          "Suite presencia de voz (9 frases, niveles, ruido y controles)",
                          "Piloto tonos mecánicos: VAD actual / confirmación doble (45 casos sintéticos)"}, (d,which) -> {
                    if (closed.get() || preparation != null) return;
                    if (which==0) startSynthetic(expected,SyntheticMode.PROJECTOR_BACKEND);
                    else if (which==1) startSynthetic(expected,SyntheticMode.PROJECTOR_ARTIFACT);
                    else if (which==2) startSynthetic(expected,SyntheticMode.BF16_BACKEND);
                    else if(which==3) confirmBf16Download();
                    else if(which==4) startSynthetic(expected,SyntheticMode.GROUNDING_SPEECH);
                    else if(which==5) startSynthetic("",SyntheticMode.GROUNDING_NOISE);
                    else if(which==6) startSynthetic("",SyntheticMode.GROUNDING_SILENCE);
                    else if(which==7) startSynthetic("",SyntheticMode.PRESENCE_SUITE);
                    else if(which==8) startSynthetic("",SyntheticMode.TONE_PILOT);
                }).setNegativeButton("Cerrar",null).show();
    }

    private void confirmBf16Download() {
        java.io.File parent=activity.getNoBackupFilesDir();
        java.io.File target=salve.core.voice.AudioProjectorArtifact.bf16File(parent);
        java.io.File part=new java.io.File(target.getAbsolutePath()+".part");
        if (!salve.core.voice.AudioProjectorArtifact.present(target)
                && !salve.core.voice.AudioProjectorArtifact.hasSpace(parent.getUsableSpace(),part.isFile()?part.length():0L)) {
            dialog.setTitle("Espacio insuficiente para el BF16 de diagnóstico.");
            return;
        }
        new AlertDialog.Builder(activity).setTitle("Descargar BF16 para comparar")
                .setMessage("Proyector Gemma 4 E2B de ggml-org, revisión fijada 2a8538c, 986.8 MB. "
                        + "Solo conexión sin medición (Wi-Fi). Se guarda aparte, se verifica SHA-256 y cabecera, "
                        + "no sustituye los ojos F16 ni activa otro modelo. Gemma E2B lo usa para audio; las comparaciones siguen siendo voluntarias.")
                .setPositiveButton("Descargar / verificar",(d,w)->{
                    if (closed.get()) return;
                    salve.work.ModelDownloadWorker.enqueueOptional(activity,salve.core.voice.AudioProjectorArtifact.ID);
                    dialog.setTitle("BF16 solicitado; revisa la notificación de descarga y verificación.");
                }).setNegativeButton("Cancelar",null).show();
    }
    private boolean syntheticAllowed() {
        return !closed.get() && !LiveVoiceSession.isAnyShowing() && cool()
                && !ModelMemoryPolicy.underPressure(DeviceModelMemory.read(activity));
    }

    private static boolean grounding(SyntheticMode mode){return mode==SyntheticMode.GROUNDING_SPEECH || mode==SyntheticMode.GROUNDING_NOISE || mode==SyntheticMode.GROUNDING_SILENCE;}
    private static boolean localDetectorOnly(SyntheticMode mode){return mode==SyntheticMode.PRESENCE_SUITE || mode==SyntheticMode.TONE_PILOT;}
    private void startSynthetic(String expected, SyntheticMode mode) {
        if (!syntheticAllowed() || (!(mode==SyntheticMode.GROUNDING_NOISE || mode==SyntheticMode.GROUNDING_SILENCE)
                && !salve.core.voice.NeuralVoice.diagnosticReady(activity))) {
            dialog.setTitle("Prueba sintética no disponible: requiere voz neuronal local ya inicializada y recursos suficientes.");
            return;
        }
        if ((mode == SyntheticMode.PROJECTOR_ARTIFACT || mode == SyntheticMode.BF16_BACKEND) &&
                !salve.core.voice.AudioProjectorArtifact.present(salve.core.voice.AudioProjectorArtifact.bf16File(activity.getNoBackupFilesDir()))) {
            dialog.setTitle("Primero descarga y verifica el BF16 desde Comparaciones; no se descarga automáticamente.");
            return;
        }
        final SalveLLM engine = localDetectorOnly(mode)?null:SalveLLM.getInstance(activity.getApplicationContext());
        final DirectAudioReadiness.Request request = engine==null?null:(mode==SyntheticMode.NORMAL || grounding(mode) ? engine.directAudioRequest() : engine.directAudioComparisonRequest());
        final DirectAudioProbeJournal record =
                new DirectAudioProbeJournal(ExecutionTrace.journal(activity), mode==SyntheticMode.TONE_PILOT?"SYNTHETIC_STATIONARY_TONE_PILOT":mode==SyntheticMode.PRESENCE_SUITE?"SYNTHETIC_SPEECH_PRESENCE_SUITE":grounding(mode) ? "SYNTHETIC_GROUNDING_"+mode.name() : mode == SyntheticMode.BF16_BACKEND ? "SYNTHETIC_TTS_BF16_BACKEND_AB" : mode == SyntheticMode.PROJECTOR_ARTIFACT ? "SYNTHETIC_TTS_F16_BF16_AB" : mode == SyntheticMode.PROJECTOR_BACKEND ? "SYNTHETIC_TTS_PROJECTION_AB" : "SYNTHETIC_TTS");
        currentJournal = record;
        record.syntheticReference(mode==SyntheticMode.TONE_PILOT?"Piloto de tonos, solo casos generados":mode==SyntheticMode.PRESENCE_SUITE?"Suite de frases conocidas y no habla":expected.isEmpty()?"Sin palabras: "+mode.name():expected);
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
                StringBuilder report = new StringBuilder("Referencia conocida: ").append(mode==SyntheticMode.TONE_PILOT?"piloto tonal experimental":mode==SyntheticMode.PRESENCE_SUITE?"suite voz y no habla":expected.isEmpty()?"sin habla ("+mode.name()+")":expected)
                        .append("\nAudio generado localmente (no grabación humana). No se activa micrófono ni altavoz.");
                boolean success = false;
                try {
                    if (stopped.getAsBoolean()) throw new java.util.concurrent.CancellationException();
                    if(mode==SyntheticMode.PRESENCE_SUITE){
                        success=runPresenceSuite(record,stopped,report);
                        record.finishSynthetic(success);
                    }else if(mode==SyntheticMode.TONE_PILOT){
                        success=runTonePilot(record,stopped,report);
                        record.finishSynthetic(success);
                    }else{
                    // Synthesize first, release any newly loaded TTS engine before Gemma preflight.
                    original = mode==SyntheticMode.GROUNDING_NOISE || mode==SyntheticMode.GROUNDING_SILENCE
                            ? salve.core.voice.SyntheticAudioFixture.noSpeechWav(mode==SyntheticMode.GROUNDING_NOISE)
                            : salve.core.voice.NeuralVoice.diagnosticWav(activity.getApplicationContext(), expected);
                    if (stopped.getAsBoolean()) throw new java.util.concurrent.CancellationException();
                    DirectAudioProbe.Prepared audio = mode != SyntheticMode.NORMAL ? null : DirectAudioProbe.prepare(original);
                    normalized = audio == null ? null : audio.wav;
                    if(mode==SyntheticMode.GROUNDING_SILENCE) {
                        DirectAudioProbe.Signal signal=DirectAudioProbe.inspect(original);
                        salve.core.voice.SpeechPresenceGate.Result vad=salve.core.voice.SileroSpeechPresence.assess(activity.getApplicationContext(),original,stopped);
                        success=vad.verdict==salve.core.voice.SpeechPresenceGate.Verdict.NO_SPEECH && !salve.core.voice.EarMode.hasAcousticSignal(original);
                        record.comparisonConclusion(vad.summary());report.append("\n\n").append(vad.summary());
                        String conclusion="Silencio exacto: "+signal.durationMs+" ms, pico "+signal.peak
                                +"; "+(success?"sin señal: la conversación rechaza antes del modelo; ninguna inferencia ni chat.":"fallo del control de señal.");
                        record.comparisonConclusion(conclusion);report.append("\n\n").append(conclusion);
                        record.finishSynthetic(success);
                    } else {
                    ModelResult prep = engine.prepareDirectAudio(request, stopped);
                    record.preparation(prep);
                    if (!prep.isSuccess()) report.append("\nNo se preparó el modelo: ").append(prep.getError());
                    else if (grounding(mode) && (!engine.requiresBf16Audio() || !salve.core.GgufLlm.usesNpu())) {
                        String conclusion="Comparación no disponible: requiere Gemma E2B con BF16 y texto Hexagon, sin cambiar modelo.";
                        record.comparisonConclusion(conclusion);report.append("\n\n").append(conclusion);
                    }
                    else if (grounding(mode)) {
                        DirectAudioProbe.Signal signal=DirectAudioProbe.inspect(original);
                        salve.core.voice.SpeechPresenceGate.Result vad=salve.core.voice.SileroSpeechPresence.assess(activity.getApplicationContext(),original,stopped);
                        if(stopped.getAsBoolean())throw new java.util.concurrent.CancellationException();
                        String gate="Control de presencia (antes era señal no cero): "+vad.summary()+"; "+(vad.allowsSpeech()?"permite evaluar palabras":"la conversación no enviaría palabras a Gemma ni al chat")+". A/B/C se ejecuta solo por diagnóstico, sin despacho.";
                        record.comparisonConclusion(gate);report.append("\n\n").append(gate);
                        report.append("\n\nMismo PCM BF16; A reproduce oído anterior, B oído aislado actual, C contrato literal. Se comparan rutas completas, no un solo factor.");
                        synchronized(engine) {
                            try {
                                salve.core.GgufLlm.trimCache();
                                ModelResult a=engine.probeLegacyConversationAudio(original,request,stopped);
                                String aStats=a.isSuccess()?salve.core.GgufLlm.getLastStats():"";
                                if(stopped.getAsBoolean())throw new java.util.concurrent.CancellationException();
                                report.append("\n\n").append(syntheticTrial(record,"A: oído anterior",signal,1.0,a,expected,aStats));
                                salve.core.GgufLlm.trimCache();
                                ModelResult b=engine.probeIsolatedConversationAudio(original,request,stopped);
                                String bStats=b.isSuccess()?salve.core.GgufLlm.getLastStats():"";
                                if(stopped.getAsBoolean())throw new java.util.concurrent.CancellationException();
                                report.append("\n\n").append(syntheticTrial(record,"B: oído aislado actual",signal,1.0,b,expected,bStats));
                                salve.core.GgufLlm.trimCache();
                                ModelResult c=engine.probeDirectAudio(original,request,stopped);
                                String cStats=c.isSuccess()?salve.core.GgufLlm.getLastStats():"";
                                if(stopped.getAsBoolean())throw new java.util.concurrent.CancellationException();
                                report.append("\n\n").append(syntheticTrial(record,"C: oído literal",signal,1.0,c,expected,cStats));
                                success=salve.core.voice.AudioGroundingComparison.sameConversationRoutes(a,aStats,b,bStats)
                                        && salve.core.voice.AudioGroundingComparison.matched(b,bStats,c,cStats);
                            } finally {salve.core.GgufLlm.trimCache();}
                        }
                        String conclusion=success?"Rutas comparables por BF16, texto Hexagon, mismo proyector y AUDIO completo. Prompts, orden, formato y muestreo pueden diferir. No se demuestra una causa única.":"Comparación inconclusa: falta confirmar las tres rutas, modelo, proyector o tokens. No atribuir el fallo a una sola causa.";
                        record.comparisonConclusion(conclusion);report.append("\n\n").append(conclusion);
                    }
                    else if (mode == SyntheticMode.BF16_BACKEND) {
                        String evidence="Mismo artefacto BF16 oficial, PCM original sin normalizar, texto Hexagon, semilla y contexto. "
                                + "OpenCL del runtime convierte pesos BF16 a F16 en el búfer GPU; no prueba aritmética BF16 nativa ni ejecución exclusiva de todos los operadores en GPU. "
                                + "No se cambia el proyector habitual.";
                        report.append("\n\n").append(evidence);
                        DirectAudioProbe.Signal signal=DirectAudioProbe.inspect(original);
                        synchronized (engine) {
                            salve.core.voice.AudioProjectorArtifact.VerifiedPair pair =
                                    engine.verifyAudioProjectorArtifacts(request,stopped);
                            String verified="SHA-256 y cabeceras verificadas. BF16 ggml-org 2a8538c ("
                                    + salve.core.voice.AudioProjectorArtifact.BF16_SHA + ").";
                            record.comparisonConclusion(evidence+" "+verified);
                            report.append("\n").append(verified);
                            ModelResult a=engine.probeBf16AudioBackendComparison(original,request,pair,true,stopped);
                            String aStats=a.isSuccess()?salve.core.GgufLlm.getLastStats():"";
                            if(stopped.getAsBoolean())throw new java.util.concurrent.CancellationException();
                            report.append("\n\n").append(syntheticTrial(record,"A: BF16 / CPU",signal,1.0,a,expected,aStats));
                            if(salve.core.voice.AudioProjectionComparison.canCompareBf16Backends(a,aStats)){
                                ModelResult b=engine.probeBf16AudioBackendComparison(original,request,pair,false,stopped);
                                String bStats=b.isSuccess()?salve.core.GgufLlm.getLastStats():"";
                                if(stopped.getAsBoolean())throw new java.util.concurrent.CancellationException();
                                report.append("\n\n").append(syntheticTrial(record,"B: BF16 / Adreno solicitado",signal,1.0,b,expected,bStats));
                                success=salve.core.voice.AudioProjectionComparison.matchedBf16Backends(a,aStats,b,bStats);
                            }
                        }
                        String conclusion=success ? "Par BF16 CPU/Adreno confirmado por recibos. Compara velocidad y errores; no cambiar el proyector habitual."
                                : "BF16 CPU/Adreno no comparable: faltan inferencias o recibos compatibles. Una caída a CPU no cuenta como Adreno.";
                        record.comparisonConclusion(conclusion);
                        report.append("\n\n").append(conclusion);
                    }
                    else if (mode == SyntheticMode.PROJECTOR_ARTIFACT) {
                        report.append("\n\nComparación de artefactos: mismo PCM, proyector CPU en ambos, texto Hexagon, semilla y contexto. Sin normalización.");
                        DirectAudioProbe.Signal signal=DirectAudioProbe.inspect(original);
                        synchronized (engine) {
                            salve.core.voice.AudioProjectorArtifact.VerifiedPair pair =
                                    engine.verifyAudioProjectorArtifacts(request,stopped);
                            String evidence="SHA-256 y cabeceras verificados. F16 HauhauCS da8593c ("
                                    + salve.core.voice.AudioProjectorArtifact.F16_SHA + "), 483 tensores, audio sin límites. "
                                    + "BF16 ggml-org 2a8538c (" + salve.core.voice.AudioProjectorArtifact.BF16_SHA
                                    + "), 1411 tensores, 480 límites de audio adicionales; formas compartidas coinciden. "
                                    + "Compatibilidad numérica con el modelo alterado aún por demostrar.";
                            record.comparisonConclusion(evidence);
                            report.append("\n").append(evidence);
                            ModelResult a=engine.probeDirectAudioArtifactComparison(original,request,pair,false,stopped);
                            String aStats=a.isSuccess()?salve.core.GgufLlm.getLastStats():"";
                            if(stopped.getAsBoolean())throw new java.util.concurrent.CancellationException();
                            report.append("\n\n").append(syntheticTrial(record,"A: F16 actual / CPU",signal,1.0,a,expected,aStats));
                            if(salve.core.voice.AudioProjectionComparison.canCompareArtifacts(a,aStats)){
                                ModelResult b=engine.probeDirectAudioArtifactComparison(original,request,pair,true,stopped);
                                String bStats=b.isSuccess()?salve.core.GgufLlm.getLastStats():"";
                                if(stopped.getAsBoolean())throw new java.util.concurrent.CancellationException();
                                report.append("\n\n").append(syntheticTrial(record,"B: BF16 oficial / CPU",signal,1.0,b,expected,bStats));
                                success=salve.core.voice.AudioProjectionComparison.matchedArtifacts(a,aStats,b,bStats);
                            }
                        }
                        String conclusion=success ? "Par F16/BF16 confirmado por recibos. Compara los errores; no demuestra causa única."
                                : "F16/BF16 no comparable: faltan inferencias o recibos compatibles. No sustituir el proyector.";
                        record.comparisonConclusion(conclusion);
                        report.append("\n\n").append(conclusion);
                    }
                    else if (mode == SyntheticMode.PROJECTOR_BACKEND) {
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
                    report.append("\n\nLa comparación mide solo este audio sintético; no demuestra precisión con voces humanas.");
                    if (stopped.getAsBoolean()) throw new java.util.concurrent.CancellationException();
                    record.finishSynthetic(success);
                    }
                    }
                } catch (java.util.concurrent.CancellationException stoppedTest) {
                    record.cancel();
                    report.append("\nPrueba detenida por cancelación, tiempo o recursos.");
                } catch (java.io.IOException verification) {
                    record.fail("No se pudieron verificar los dos proyectores fijados.");
                    report.append("\nNo se pudieron comprobar SHA-256, metadatos o compatibilidad de los dos proyectores. No se realizó la comparación.");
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

    /** Runs only the local acoustic detector, not Gemma, microphone or speaker. */
    private boolean runPresenceSuite(DirectAudioProbeJournal record,java.util.function.BooleanSupplier stopped,StringBuilder report){
        salve.core.voice.SpeechPresenceFixtures.Counts counts=new salve.core.voice.SpeechPresenceFixtures.Counts();
        String[] nonSpeech=salve.core.voice.SpeechPresenceFixtures.nonSpeechCases();
        String[] phrases=salve.core.voice.SyntheticAudioFixture.phrases();
        String[] variants=salve.core.voice.SpeechPresenceFixtures.variants();
        final int expected=nonSpeech.length+phrases.length*variants.length;
        int checked=0;
        report.append("\n\nVP=voz admitida, FP=sin voz admitido, VN=sin voz rechazado, FN=voz rechazada. El anterior solo comprobaba PCM no cero tras el detector de volumen, no la identidad ni palabras.");
        try{
            for(int i=0;i<nonSpeech.length;i++){
                if(stopped.getAsBoolean())throw new java.util.concurrent.CancellationException();
                byte[] sample=salve.core.voice.SpeechPresenceFixtures.nonSpeech(i);
                try{
                    if(!presenceCase(record,report,counts,sample,"Sin voz: "+nonSpeech[i],false,stopped))return false;
                    checked++;
                }finally{java.util.Arrays.fill(sample,(byte)0);}
            }
            for(int i=0;i<phrases.length;i++){
                if(stopped.getAsBoolean())throw new java.util.concurrent.CancellationException();
                byte[] voice=salve.core.voice.NeuralVoice.diagnosticWav(activity.getApplicationContext(),phrases[i]);
                try{
                    for(int j=0;j<variants.length;j++){
                        if(stopped.getAsBoolean())throw new java.util.concurrent.CancellationException();
                        byte[] sample=salve.core.voice.SpeechPresenceFixtures.speechVariant(voice,i,j);
                        try{
                            if(!presenceCase(record,report,counts,sample,"Voz sintética: "+phrases[i]+" / "+variants[j],true,stopped))return false;
                            checked++;
                        }finally{java.util.Arrays.fill(sample,(byte)0);}
                    }
                }finally{java.util.Arrays.fill(voice,(byte)0);}
            }
            return checked==expected;
        }finally{
            String summary="\n\nEvaluados "+checked+"/"+expected+". "+counts.summary()+" Solo audio sintético; no estima precisión universal ni confirma quién habló. Cada recibo en Registro de ejecución.";
            report.append(summary);record.comparisonConclusion(summary);
        }
    }
    private boolean presenceCase(DirectAudioProbeJournal record,StringBuilder report,salve.core.voice.SpeechPresenceFixtures.Counts counts,
            byte[] sample,String label,boolean expectedSpeech,java.util.function.BooleanSupplier stopped){
        boolean baseline=salve.core.voice.EarMode.hasAcousticSignal(sample);
        salve.core.voice.SpeechPresenceGate.Result vad=salve.core.voice.SileroSpeechPresence.assess(activity.getApplicationContext(),sample,stopped);
        counts.add(expectedSpeech,baseline,vad);
        String receipt=label+"; anterior "+(baseline?"admite":"rechaza")+"; "+vad.summary();
        record.comparisonConclusion(receipt);
        if(vad.allowsSpeech()!=expectedSpeech || vad.verdict==salve.core.voice.SpeechPresenceGate.Verdict.UNAVAILABLE || vad.verdict==salve.core.voice.SpeechPresenceGate.Verdict.CANCELLED)
            report.append("\n").append(receipt);
        if(stopped.getAsBoolean())throw new java.util.concurrent.CancellationException();
        return vad.verdict!=salve.core.voice.SpeechPresenceGate.Verdict.UNAVAILABLE && vad.verdict!=salve.core.voice.SpeechPresenceGate.Verdict.CANCELLED;
    }
    /** Opt-in synthetic diagnostic only. This candidate never reaches the actual voice gate or Gemma. */
    private boolean runTonePilot(DirectAudioProbeJournal record,java.util.function.BooleanSupplier stopped,StringBuilder report){
        salve.core.voice.StationaryToneFixtures.Counts counts=new salve.core.voice.StationaryToneFixtures.Counts();
        String[] nonSpeech=salve.core.voice.SpeechPresenceFixtures.nonSpeechCases();
        String[] phrases=salve.core.voice.StationaryToneFixtures.phrases();
        String[] variants=salve.core.voice.StationaryToneFixtures.variants();
        int checked=0;final int expected=salve.core.voice.StationaryToneFixtures.cases();
        report.append("\n\nComparación experimental de detectores sobre los mismos clips generados: original y confirmación de tonos estacionarios. ")
                .append("Solo se confirma si ambos admiten voz; nunca se crea una admisión nueva. No cambia la conversación, Gemma ni el WAV original. VP/FP/VN/FN son etiquetas sintéticas, no identidad ni precisión humana.");
        try{
            for(int i=0;i<nonSpeech.length;i++){
                if(stopped.getAsBoolean())throw new java.util.concurrent.CancellationException();
                byte[] sample=salve.core.voice.SpeechPresenceFixtures.nonSpeech(i);
                try{if(!toneCase(record,report,counts,sample,"Sin voz: "+nonSpeech[i],false,stopped))return false;checked++;}
                finally{java.util.Arrays.fill(sample,(byte)0);}
            }
            for(int i=0;i<salve.core.voice.StationaryToneFixtures.BUZZ_CONTROLS;i++){
                if(stopped.getAsBoolean())throw new java.util.concurrent.CancellationException();
                byte[] sample=salve.core.voice.StationaryToneFixtures.buzzControl(i);
                try{if(!toneCase(record,report,counts,sample,"Zumbido sintético "+i,false,stopped))return false;checked++;}
                finally{java.util.Arrays.fill(sample,(byte)0);}
            }
            for(int i=0;i<phrases.length;i++){
                if(stopped.getAsBoolean())throw new java.util.concurrent.CancellationException();
                byte[] voice=salve.core.voice.NeuralVoice.diagnosticWav(activity.getApplicationContext(),phrases[i]);
                try{
                    for(int j=0;j<variants.length;j++){
                        if(stopped.getAsBoolean())throw new java.util.concurrent.CancellationException();
                        byte[] sample=salve.core.voice.StationaryToneFixtures.speechVariant(voice,i,j);
                        try{if(!toneCase(record,report,counts,sample,"Voz sintética: "+phrases[i]+" / "+variants[j],true,stopped))return false;checked++;}
                        finally{java.util.Arrays.fill(sample,(byte)0);}
                    }
                }finally{java.util.Arrays.fill(voice,(byte)0);}
            }
            return checked==expected;
        }finally{
            String summary="\n\nEvaluados "+checked+"/"+expected+". "+counts.summary()
                    +" Solo voz y ruido generados; no modifica el detector habitual. Resultados no extrapolables a personas. Recibos en Registro de ejecución.";
            report.append(summary);record.comparisonConclusion(summary);
        }
    }
    private boolean toneCase(DirectAudioProbeJournal record,StringBuilder report,salve.core.voice.StationaryToneFixtures.Counts counts,
            byte[] sample,String label,boolean expectedSpeech,java.util.function.BooleanSupplier stopped){
        salve.core.voice.StationaryTonePilot.Comparison result=salve.core.voice.StationaryTonePilot.compareSynthetic(sample,
                (clip,cancelled)->salve.core.voice.SileroSpeechPresence.assess(activity.getApplicationContext(),clip,cancelled),stopped);
        counts.add(expectedSpeech,result);
        String receipt=label+"; VAD original: "+result.baseline.summary()+"; copia: "+result.filterState
                +" ("+result.tones+" tonos, "+result.filterMs+" ms); "+(result.filtered==null?"sin segundo VAD":result.filtered.summary())
                +"; confirmación doble: "+(!result.evaluated?"no evaluada":result.candidate?"admite":"rechaza")+"; total "+result.totalMs+" ms.";
        record.comparisonConclusion(receipt);
        if(!result.evaluated || result.candidate!=expectedSpeech || result.baseline.allowsSpeech()!=result.candidate)report.append("\n").append(receipt);
        if(stopped.getAsBoolean())throw new java.util.concurrent.CancellationException();
        return result.evaluated;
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
    private void chooseCallRoute() {
        if(closed.get() || capture!=null || preparation!=null)return;
        new AlertDialog.Builder(activity).setTitle("Otras rutas de escucha local")
                .setMessage("Conservar ruta pide comunicación Android sin cambiar la salida. Reconocimiento usa la fuente de micrófono anterior, sin pedir modo llamada. Ninguna opción hace una llamada telefónica. Samsung: durante la captura, abre Ajustes rápidos con dos dedos y elige Enfoque de voz si aparece Mic mode. Salve no puede confirmar ni cambiar esa opción; el máximo de captura sigue siendo 17 segundos.")
                .setPositiveButton("Conservar ruta",(d,w)->start(EarCapture.Source.COMMUNICATION,false))
                .setNeutralButton("Reconocimiento",(d,w)->start(EarCapture.Source.RECOGNITION,false))
                .setNegativeButton("Cancelar",null).show();
    }
    private void start(EarCapture.Source source,boolean explicitSpeaker) {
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
                activity.runOnUiThread(() -> prepared(engine, request, source, explicitSpeaker, record, result));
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

    private void prepared(SalveLLM engine, DirectAudioReadiness.Request request, EarCapture.Source source,boolean explicitSpeaker,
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
        startCapture(engine, request, source, explicitSpeaker, record);
    }

    private void startCapture(SalveLLM engine, DirectAudioReadiness.Request request,
                              EarCapture.Source source,boolean explicitSpeaker, DirectAudioProbeJournal record) {
        dialog.setTitle("Preparando el microfono");
        dialog.setMessage("Modelo local cargado; archivo de oidos presente. Espera al aviso HABLA AHORA.");
        final EarCapture own = new EarCapture();
        capture = own;
        own.startManual(new EarCapture.Listener() {
            private String captureInfo = "Fuente y efectos no confirmados.";
            private String cleanupInfo="";
            @Override public void onCaptureInfo(EarCapture.CaptureInfo info) { captureInfo = info.summary(); record.captureReady(captureInfo); }
            @Override public void onCaptureCleanup(String info) { cleanupInfo=info;record.captureCleanup(info); }
            @Override public void onSpeechStarted() { }
            @Override public void onCaptureReady() { activity.runOnUiThread(() -> {
                if (!closed.get() && capture == own) { dialog.setTitle("HABLA AHORA"); dialog.setMessage("Grabando: el microfono ya recibe audio. Habla con calma y pulsa Terminar y analizar al acabar (maximo 17 segundos).\n" + captureInfo + (source==EarCapture.Source.COMMUNICATION?"\nPanel rápido Samsung: elige Enfoque de voz solo si aparece.":"")); dialog.getButton(AlertDialog.BUTTON_POSITIVE).setText("Terminar y analizar"); dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true); }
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
                    ModelResult result; String nativeStats;
                    synchronized(engine) {
                        result = engine.probeDirectAudio(audio.wav, request, closed::get);
                        nativeStats = result.isSuccess()?salve.core.GgufLlm.getLastStats():"";
                    }
                    if (closed.get()) { record.cancel(); return; }
                    record.complete(result,nativeStats);
                    message = captureInfo + "\n" + cleanupInfo + "\n" + stats + "\n\n" + (result.isSuccess()
                            ? "Interpretacion literal no verificada (" + result.getProvider() + ", " + result.getLatencyMillis() + " ms):\n" + result.getText() + "\n" + nativeStats
                            : "No se verifico la comprension: " + result.getError());
                } catch (RuntimeException failure) { record.fail("No se pudo validar el audio capturado."); finish(own,"No se pudo validar el audio capturado."); return; }
                finish(own,message);
            }
            @Override public void onNoSpeech() { record.fail("No se capturo suficiente audio."); finish(own,"No se capturo suficiente audio. Pulsa Modo llamada u Otras rutas si quieres repetir."); }
            @Override public void onError(String reason) { record.fail("Fallo de captura: "+reason); finish(own,"No pude capturar una frase: "+reason); }
        }, source,activity,explicitSpeaker);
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
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setText("Modo llamada");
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
