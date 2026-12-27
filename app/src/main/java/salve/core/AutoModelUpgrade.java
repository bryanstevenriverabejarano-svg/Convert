package salve.core;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Complements the selected model with its own vision/audio and optional speech voice.
 * E2B uncensored is the default download. E4B remains available ONLY by a deliberate
 * model selection; a large RAM estimate must not silently switch Bryan's model.
 */
public final class AutoModelUpgrade {
    static final String PREFS = "salve_prefs";
    static final String VISION_KEY = "auto_uncensored_vision_requested_at";
    static final String AUDIO_KEY = "auto_e2b_bf16_requested_at";
    static final String VOICE_KEY = "auto_neural_voice_requested_at";

    private AutoModelUpgrade() { }

    /** Request missing companions after activation; never choose another text model. */
    public static void maybeUpgrade(Context context) {
        try {
            SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String active = LocalModelPolicy.idForPath(SalveLLM.getInstance(context).activeModelPath());
            // Same verified file used by the prior diagnostic; do not download another copy.
            if (salve.core.voice.AudioProjectorPolicy.needsAutomaticDownload(active,context.getNoBackupFilesDir())
                    && System.currentTimeMillis()-prefs.getLong(AUDIO_KEY,0L)>12L*60*60*1000) {
                prefs.edit().putLong(AUDIO_KEY,System.currentTimeMillis()).apply();
                salve.work.ModelDownloadWorker.enqueueAutomaticAudio(context);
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
            if (vision != null && visionMissing(context, active, vision)
                    && System.currentTimeMillis() - prefs.getLong(VISION_KEY, 0L) > 12L * 60 * 60 * 1000) {
                prefs.edit().putLong(VISION_KEY, System.currentTimeMillis()).apply();
                salve.work.ModelDownloadWorker.enqueueOptionalAfterCurrent(context, vision);
            }
        } catch (RuntimeException unavailable) { /* se intentará en el próximo arranque */ }
    }

    private static boolean visionMissing(Context context, String active, String visionId) {
        try (java.io.InputStream stream = context.getAssets().open("config/models_optional.json")) {
            ModelCatalog.Entry entry = ModelCatalog.read(stream).findById(visionId);
            if (entry == null) return false; // an invalid catalog is not permission to fetch anything
            java.io.File file = new java.io.File(ModelStore.dir(context), LocalModelPolicy.visionFileFor(active));
            return !file.isFile() || file.length() != entry.sizeBytes;
        } catch (java.io.IOException | RuntimeException unavailable) {
            return false;
        }
    }
}
