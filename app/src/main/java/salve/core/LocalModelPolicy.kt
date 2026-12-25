package salve.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Ordered, bounded attempts. Cancellation and superseded work never move down the ladder. */
object LocalModelPolicy {
    const val PRIMARY = "Dolphin 3.0 Llama 3.1 8B"
    const val LIGHT = "Dolphin 3.0 Llama 3.2 3B"
    const val FALLBACK = "Gemma 4 E2B"
    /** Opcional, fuera de la escalera automática: mejor razonamiento y visión, más RAM (3,66 GB). */
    const val GEMMA_E4B = "Gemma 4 E4B"
    /**
     * Opcional (Bryan): Gemma 4 E4B sin censura en GGUF Q4_K_M (5,34 GB), motor llama.cpp (gráfica si
     * puede). Sustituye a los Qwen 3.5. Gran parte del archivo son embeddings por capa que solo se leen
     * a trozos, así que en RAM ocupa bastante menos que el archivo.
     */
    const val UNCENSORED = "Gemma 4 E4B sin censura"
    const val UNCENSORED_FILE = "Gemma-4-E4B-Uncensored-HauhauCS-Aggressive-Q4_K_M-45b6a33.gguf"
    /** El pequeño sin censura: Gemma 4 E2B (GGUF Q4_K_P, 3,45 GB). Los dos únicos modelos que se descargan. */
    const val UNCENSORED_E2B = "Gemma 4 E2B sin censura"
    const val UNCENSORED_E2B_FILE = "Gemma-4-E2B-Uncensored-HauhauCS-Aggressive-Q4_K_P-da8593c.gguf"
    @JvmStatic fun isUncensored(id: String?): Boolean = id == UNCENSORED || id == UNCENSORED_E2B
    @JvmStatic fun uncensoredFile(id: String): String = when (id) {
        UNCENSORED_E2B -> UNCENSORED_E2B_FILE; UNCENSORED -> UNCENSORED_FILE
        else -> throw IllegalArgumentException("Modelo no identificado")
    }
    /** Visión (y audio) de cada uno: el «mmproj» que se descarga aparte (~1 GB) y se carga al llegar una foto. */
    const val UNCENSORED_VISION = "Gemma 4 E4B sin censura · visión"
    const val UNCENSORED_E2B_VISION = "Gemma 4 E2B sin censura · visión"
    const val UNCENSORED_VISION_FILE = "mmproj-Gemma-4-E4B-Uncensored-HauhauCS-Aggressive-f16-45b6a33.gguf"
    const val UNCENSORED_E2B_VISION_FILE = "mmproj-Gemma-4-E2B-Uncensored-HauhauCS-Aggressive-f16-da8593c.gguf"
    /** Id de la visión de un modelo sin censura, o null si el modelo no la tiene. */
    @JvmStatic fun visionFor(id: String?): String? = when (id) {
        UNCENSORED -> UNCENSORED_VISION; UNCENSORED_E2B -> UNCENSORED_E2B_VISION; else -> null }
    @JvmStatic fun visionFileFor(id: String?): String? = when (id) {
        UNCENSORED -> UNCENSORED_VISION_FILE; UNCENSORED_E2B -> UNCENSORED_E2B_VISION_FILE; else -> null }
    /** Una descarga de visión no es un modelo que activar: solo se descarga y se verifica. */
    @JvmStatic fun isVisionCompanion(id: String?): Boolean = id == UNCENSORED_VISION || id == UNCENSORED_E2B_VISION
    const val FAILURE_KEY = "dolphin_failure" // preserved for upgrades from the 3B-only app
    const val LARGE_FAILURE_KEY = "dolphin_8b_failure"
    const val GEMMA_FAILURE_KEY = "gemma_e4b_failure"
    const val PENDING_KEY = "local_fallback_from"
    const val REASON_KEY = "local_model_selection_reason"
    /** Historical initial request marker only; it is never evidence of a complete download. */
    const val DOWNLOAD_VERSION_KEY = "dolphin_8b_download_requested"
    /** Startup must not replace a prior explicit selection or repeat a historical request. */
    @JvmStatic fun shouldRequestInitialPreparation(requested: Boolean, selectedPath: String?): Boolean =
        !requested && selectedPath == null
    class SupersededFallbackException : IllegalStateException("El respaldo pendiente ya no es necesario.")

    @JvmStatic fun idForPath(path: String?): String? {
        val name = path?.let { java.io.File(it).name } ?: return null
        return when (name) {
            "Dolphin3.0-Llama3.1-8B-Q4_K_M-fd2736a.gguf" -> PRIMARY
            "Dolphin3.0-Llama3.2-3B-Q4_K_M-ac6b1ee.gguf" -> LIGHT
            "gemma-4-E2B-it-6e5c4f1.litertlm" -> FALLBACK
            "gemma-4-E4B-it-2eee7ac.litertlm" -> GEMMA_E4B
            UNCENSORED_FILE -> UNCENSORED
            UNCENSORED_E2B_FILE -> UNCENSORED_E2B
            else -> null
        }
    }
    @JvmStatic fun isDolphin(path: String?): Boolean = idForPath(path) in listOf(PRIMARY, LIGHT)
    /** Los Qwen 3.5 que se descargaban antes: sustituidos por Gemma 4 E4B sin censura, se borran. */
    /** El Gemma 4 E4B normal (LiteRT, 3,66 GB): sustituido por el sin censura, se borra si no está en uso. */
    @JvmStatic fun isRetiredNormalE4b(name: String?): Boolean = name == "gemma-4-E4B-it-2eee7ac.litertlm" || name == "gemma-4-E4B-it-2eee7ac.litertlm.part"
    /**
     * El Gemma 4 E2B normal (LiteRT, 2,6 GB) ya no se descarga (Bryan, 9/12/2026): solo los dos sin
     * censura. Se borra cuando ya funciona uno sin censura; mientras sea el único que tiene, se conserva.
     */
    @JvmStatic fun isRetiredNormalE2b(name: String?): Boolean = name == "gemma-4-E2B-it-6e5c4f1.litertlm" || name == "gemma-4-E2B-it-6e5c4f1.litertlm.part"
    /** Lo que baja Salve cuando no se pide un modelo concreto (primer arranque, «descarga el modelo»…). */
    const val DEFAULT_DOWNLOAD = UNCENSORED_E2B
    @JvmStatic fun isRetiredQwen(name: String?): Boolean =
        name != null && name.removeSuffix(".part") in setOf("Qwen3.5-9B-Uncensored-HauhauCS-Aggressive-Q4_K_M-0a41c68.gguf",
            "Qwen3.5-4B-Uncensored-HauhauCS-Aggressive-Q4_K_M-c09cdbc.gguf")
    @JvmStatic fun isLarge(path: String?): Boolean = idForPath(path) == PRIMARY
    @JvmStatic fun failureKey(id: String): String = when (id) { PRIMARY -> LARGE_FAILURE_KEY; UNCENSORED -> GEMMA_FAILURE_KEY; else -> FAILURE_KEY }
    @JvmStatic fun next(id: String?): String? = when (id) { UNCENSORED -> UNCENSORED_E2B; PRIMARY -> LIGHT; LIGHT -> FALLBACK; else -> null }
    /** The worker never downloads retired models; legacy pending migrations use the supported E2B. */
    @JvmStatic fun downloadFallback(id: String?): String? = when (id) {
        UNCENSORED, PRIMARY, LIGHT -> UNCENSORED_E2B; else -> null
    }
    @JvmStatic fun fallbackAllowed(candidate: String?, pending: String?): Boolean =
        candidate != null && pending != null && (next(pending) == candidate || downloadFallback(pending) == candidate)

    @JvmStatic fun confirmRecovery(probe: java.util.function.Supplier<ModelResult>, onRecovered: Runnable): ModelResult {
        if (Thread.currentThread().isInterrupted) return ModelResult.failure(ModelResult.Status.CANCELLED, "Comprobación cancelada", 0)
        val result = probe.get() ?: return ModelResult.failure(ModelResult.Status.ERROR, "Comprobación sin resultado", 0)
        if (Thread.currentThread().isInterrupted) return ModelResult.failure(ModelResult.Status.CANCELLED, "Comprobación cancelada", result.latencyMillis)
        if (!result.isSuccess) return result
        if (result.text.isNullOrBlank()) return ModelResult.failure(ModelResult.Status.ERROR,
            "El modelo recargado no devolvió texto", result.latencyMillis)
        onRecovered.run()
        return result
    }

    suspend fun <T> prepare(startId: String = PRIMARY, attempt: suspend (String) -> T,
                            onFailure: suspend (String, Exception) -> Unit): T {
        val ladder = listOf(PRIMARY, LIGHT, FALLBACK)
        require(startId in ladder)
        for (id in ladder.dropWhile { it != startId }) {
            currentCoroutineContext().ensureActive()
            try {
                val result = attempt(id)
                currentCoroutineContext().ensureActive()
                return result
            }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (stale: SupersededFallbackException) { throw stale }
            catch (failure: Exception) {
                currentCoroutineContext().ensureActive()
                onFailure(id, failure)
                if (id == FALLBACK) throw failure
            }
        }
        error("No hay candidato local")
    }
}
