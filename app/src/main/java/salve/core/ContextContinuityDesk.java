package salve.core;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;
import java.util.Objects;
import salve.core.evaluation.ContextContinuityExperiment;

/** Explicit foreground-only synthetic exam; never receives live history or real memory. */
final class ContextContinuityDesk {
    private ContextContinuityDesk() {}

    static String run(MotorConversacional motor) { return run(motor, false); }

    static String run(MotorConversacional motor, boolean associative) {
        SalveLLM llm = motor.llm;
        if (llm == null || llm.isLoading() || !llm.isLocalOnly() || llm.isDistributedEnabled()
                || llm.activeModelPath() == null)
            return "Necesito el modelo local activo, sin cambiarlo ni usar la nube, para hacer el experimento.";
        final String modelPath = llm.activeModelPath();
        if (!foreground(motor)) return "Abre mi chat para ejecutar el experimento en primer plano.";
        if (!resourcesReady(motor.context))
            return "No inicio el experimento ahora: necesito batería suficiente, RAM disponible y buena temperatura.";
        final long started = SystemClock.elapsedRealtime();
        final java.util.function.BooleanSupplier stop = () ->
                motor.closed || !motor.isVoiceContextCurrent() || !foreground(motor) || llm.isLoading()
                || !llm.isLocalOnly() || llm.isDistributedEnabled()
                || !Objects.equals(modelPath, llm.activeModelPath())
                || SystemClock.elapsedRealtime() - started > 240_000L
                || !resourcesReady(motor.context);
        motor.estado(associative ? "Experimento asociativo: seis casos sintéticos; sin tocar recuerdos."
                : "Experimento de contexto: cuatro casos sintéticos, dos estrategias; sin tocar recuerdos.");
        ContextContinuityExperiment.Model generator = prompt -> {
                    if (stop.getAsBoolean())
                        return ModelResult.failure(ModelResult.Status.CANCELLED, "Pausa experimental", 0L);
                    if (prompt.length() > llm.getConversationPromptBudgetChars())
                        return ModelResult.failure(ModelResult.Status.UNAVAILABLE, "Presupuesto insuficiente", 0L);
                    return llm.generateResult(prompt, SalveLLM.Role.SISTEMA);
                };
        if (associative)
            return salve.core.evaluation.AssociativeContextReplay.run(
                    salve.core.evaluation.AssociativeContextReplay.fixtures(), generator, stop).summary();
        return ContextContinuityExperiment.run(ContextContinuityExperiment.fixtures(), generator, stop).summary();
    }

    static String runHybrid(MotorConversacional motor) {
        SalveLLM llm=motor.llm;
        if(llm==null||llm.isLoading()||!llm.isLocalOnly()||llm.isDistributedEnabled()
                ||llm.activeModelPath()==null||!foreground(motor)||!resourcesReady(motor.context))
            return "Necesito el modelo local activo, chat en primer plano y recursos suficientes para el ensayo semántico.";
        MindRuntime mind=motor.existingMindForReplay();
        salve.core.evaluation.HybridContextReplay.Embedder embedder=mind==null?null:mind.experimentalContextEmbedder();
        if(embedder==null)return "El modelo semántico E5 no está calibrado y disponible; no inicio una descarga ni uso recuerdos reales.";
        final String path=llm.activeModelPath();
        final long started=SystemClock.elapsedRealtime();
        final java.util.function.BooleanSupplier stop=()->motor.closed||!motor.isVoiceContextCurrent()||!foreground(motor)
                ||llm.isLoading()||!llm.isLocalOnly()||llm.isDistributedEnabled()||!Objects.equals(path,llm.activeModelPath())
                ||SystemClock.elapsedRealtime()-started>240_000L||!resourcesReady(motor.context);
        motor.estado("Experimento semántico E5: seis casos sintéticos; sin tocar recuerdos.");
        return salve.core.evaluation.HybridContextReplay.run(salve.core.evaluation.HybridContextReplay.fixtures(),embedder,prompt->{
            if(stop.getAsBoolean())return ModelResult.failure(ModelResult.Status.CANCELLED,"Pausa experimental",0);
            if(prompt.length()>llm.getConversationPromptBudgetChars())
                return ModelResult.failure(ModelResult.Status.UNAVAILABLE,"Presupuesto insuficiente",0);
            return llm.generateResult(prompt,SalveLLM.Role.CONTEXT_REPLAY);
        },stop).summary();
    }

    static String runEmbeddingCompare(MotorConversacional motor) {return runEmbeddingCompare(motor,false);}
    static String runEmbeddingCompare(MotorConversacional motor,boolean npu) {return runEmbeddingCompare(motor,npu?1:0);}
    static String runGgufCompare(MotorConversacional motor,boolean profile) {return runEmbeddingCompare(motor,profile?3:2);}
    static String runMultimodalCompare(MotorConversacional motor,boolean mixed){return runEmbeddingCompare(motor,mixed?5:4);}
    static String runGgufAudioCompare(MotorConversacional motor){return runEmbeddingCompare(motor,6);}
    static String runGgufMultimodalCompare(MotorConversacional motor){return runEmbeddingCompare(motor,7);}
    static String runGgufHoldoutCompare(MotorConversacional motor){return runEmbeddingCompare(motor,8);}
    static String runGgufCompactCompare(MotorConversacional motor){return runEmbeddingCompare(motor,9);}
    private static String runEmbeddingCompare(MotorConversacional motor,int mode) {
        final boolean npu=mode!=0;
        SalveLLM llm=motor.llm;
        if(llm==null||llm.isLoading()||!llm.isLocalOnly()||llm.isDistributedEnabled()
                ||llm.activeModelPath()==null||!foreground(motor)||!resourcesReady(motor.context))
            return "Necesito el modelo local activo, chat en primer plano y recursos suficientes para comparar embeddings.";
        MindRuntime mind=mode>=4?null:motor.existingMindForReplay();
        salve.core.evaluation.HybridContextReplay.Embedder e5=mind==null?null:mind.experimentalContextEmbedder();
        if(mode<4&&e5==null)return "E5 no esta calibrado y disponible; no inicio una descarga ni uso recuerdos reales.";
        final String path=llm.activeModelPath();
        final long started=SystemClock.elapsedRealtime();
        final java.util.function.BooleanSupplier stop=()->motor.closed||!motor.isVoiceContextCurrent()||!foreground(motor)
                ||llm.isLoading()||!llm.isLocalOnly()||llm.isDistributedEnabled()||!Objects.equals(path,llm.activeModelPath())
                ||SystemClock.elapsedRealtime()-started>180_000L||!resourcesReady(motor.context)
                ||(npu&&GgufLlm.isInitialized()&&GgufLlm.usesNpu());
        if(npu&&GgufLlm.isInitialized()&&GgufLlm.usesNpu())return "Para evitar dos motores NPU simultaneos necesito la conversacion sin modelo NPU cargado.";
        if(mode==9){motor.estado("Ensayo de indice compacto GGUF: solo corpus sintetico.");return EmbeddingProbeClient.runGgufCompact(motor.context,stop);}
        if(mode==8){motor.estado("Ensayo multimodal independiente: solo corpus sintetico.");return EmbeddingProbeClient.runGgufHoldout(motor.context,stop);}
        if(mode==7){motor.estado("Ensayo multimodal GGUF conjunto en Hexagon.");return EmbeddingProbeClient.runGgufMultimodal(motor.context,stop);}
        if(mode==6){motor.estado("Ensayo de proyeccion audio GGUF en Hexagon.");return EmbeddingProbeClient.runGgufAudio(motor.context,stop);}
        if(mode>=4){motor.estado("Ensayo multimodal 740M: solo imagenes y sonidos sinteticos.");return EmbeddingProbeClient.runMultimodal(motor.context,stop,mode==5);}
        motor.estado("Comparando E5 y EmbeddingGemma 2: corpus sintetico, sin tocar recuerdos.");
        try {
            salve.core.evaluation.EmbeddingRetrievalBenchmark.Report baseline=salve.core.evaluation.EmbeddingRetrievalBenchmark.run(
                new salve.core.evaluation.EmbeddingRetrievalBenchmark.Encoder(){
                    public float[] query(String text)throws Exception{return e5.query(text);}
                    public float[] passage(String text)throws Exception{return e5.passage(text);}
                },stop);
            if(stop.getAsBoolean())return "Comparacion detenida; no se completaron ambos ensayos.";
            String candidate=mode>=2?EmbeddingProbeClient.runGguf(motor.context,stop,mode==3):EmbeddingProbeClient.run(motor.context,stop,npu);
            return "Comparacion sintetica 16 consultas (12 positivas, 4 negativas; 6 distintas de calibracion).\nE5: "
                +baseline.summary()+"\n"+String.join("\n",baseline.rows)+"\n\n"+candidate
                +"\nNo se han sustituido los embeddings ni se ha consultado ningun recuerdo real. No prueba rendimiento general; el backend NPU requiere evidencia nativa.";
        } catch(InterruptedException stopped){Thread.currentThread().interrupt();return "Comparacion detenida por recursos o cancelacion.";}
        catch(Exception unavailable){return "E5 no completo la prueba, no comparo resultados incompletos.";}
    }

    private static boolean foreground(MotorConversacional motor) {
        synchronized (motor) { return !motor.closed && motor.conversationForeground; }
    }

    static boolean resourcesReady(Context context) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                PowerManager power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
                if (power == null || power.getCurrentThermalStatus() >= PowerManager.THERMAL_STATUS_MODERATE)
                    return false;
            }
            ModelMemoryPolicy.Snapshot ram = DeviceModelMemory.read(context);
            if (!ram.known() || ram.low || ram.available < 1024L * 1024L * 1024L) return false;
            Intent battery = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (battery == null) return false;
            int level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            int temperature = battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
            return level >= 0 && scale > 0 && (long) level * 100 >= (long) scale * 20
                    && temperature >= 0 && temperature <= 420;
        } catch (RuntimeException unavailable) { return false; }
    }
}
