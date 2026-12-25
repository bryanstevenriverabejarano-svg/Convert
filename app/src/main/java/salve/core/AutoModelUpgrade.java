package salve.core;

import android.app.ActivityManager;
import android.content.Context;
import android.content.SharedPreferences;

/** Mantiene las comprobaciones de voz y visión; el modelo grande solo se elige manualmente. */
public final class AutoModelUpgrade {
    static final long GIB = 1024L * 1024L * 1024L;
    /** Un móvil de 12 GB anuncia unos 10,8 GiB; uno de 8 GB, unos 7,3. */
    static final long MIN_TOTAL_RAM = 10L * GIB;
    static final String PREFS = "salve_prefs";
    static final String ATTEMPTED_KEY = "auto_e4b_attempted";
    static final String DECLINED_KEY = "auto_e4b_declined";
    /** Clave histórica de intentos; se conserva para no alterar preferencias antiguas. */
    static final String UNCENSORED_KEY = "auto_uncensored_attempted";
    static final String VISION_KEY = "auto_uncensored_vision_requested_at";
    static final String VOICE_KEY = "auto_neural_voice_requested_at";

    private AutoModelUpgrade() { }

    /** No promocionar el modelo grande de forma automática, incluso con RAM suficiente. */
    static boolean shouldGetUncensored(long totalRamBytes, String activeModelId, boolean attempted) {
        return false;
    }

    /** Llamar al arrancar y tras preparar el modelo por defecto. No hace nada si no procede. */
    public static void maybeUpgrade(Context context) {
        try {
            SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String active = LocalModelPolicy.idForPath(SalveLLM.getInstance(context).activeModelPath());
            if (!prefs.getBoolean(DECLINED_KEY, false) && ModelSelectionIntent.current(context).isEmpty()
                    && shouldGetUncensored(totalRam(context), active, prefs.getBoolean(UNCENSORED_KEY, false))) {
                salve.work.ModelDownloadWorker.enqueueOptionalAfterCurrent(context, LocalModelPolicy.UNCENSORED);
                prefs.edit().putBoolean(UNCENSORED_KEY, true).putBoolean(ATTEMPTED_KEY, true).apply();
            }
            // Voz neuronal (Bryan la pidió): se descarga sola si el APK trae el motor y no la ha desactivado.
            if (salve.core.voice.NeuralVoice.packaged(context) && salve.core.voice.NeuralVoice.enabled(context)
                    && !salve.core.voice.NeuralVoice.modelFile(context).isFile()
                    && System.currentTimeMillis() - prefs.getLong(VOICE_KEY, 0L) > 12L * 60 * 60 * 1000) {
                prefs.edit().putLong(VOICE_KEY, System.currentTimeMillis()).apply();
                salve.work.ModelDownloadWorker.enqueueOptionalAfterCurrent(context, salve.core.voice.NeuralVoice.ID);
            }
            // Ya no se descarga el Gemma 4 E4B normal: solo los dos sin censura.
            // Modelo sin censura activo pero sin ojos (instalado antes de la visión, o la descarga falló):
            // se pide su visión, como mucho una vez cada 12 horas.
            String vision = LocalModelPolicy.visionFor(active);
            if (vision != null && !new java.io.File(ModelStore.dir(context), LocalModelPolicy.visionFileFor(active)).isFile()
                    && System.currentTimeMillis() - prefs.getLong(VISION_KEY, 0L) > 12L * 60 * 60 * 1000) {
                prefs.edit().putLong(VISION_KEY, System.currentTimeMillis()).apply();
                salve.work.ModelDownloadWorker.enqueueOptionalAfterCurrent(context, vision);
            }
        } catch (RuntimeException unavailable) { /* se intentará en el próximo arranque */ }
    }

    /** Bryan eligió E2B a mano: no se le vuelve a cambiar el modelo por su cuenta. */
    public static void declined(Context context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(DECLINED_KEY, true).apply();
    }

    static long totalRam(Context context) {
        ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (manager == null) return 0;
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        manager.getMemoryInfo(info);
        return info.totalMem;
    }
}
