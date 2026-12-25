package salve.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Keep the standard two-argument constructor: WorkManager instantiates workers via reflection.
class ModelDownloadWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        try {
            ensureNotificationChannel()
            setForeground(createForegroundInfo("Preparando la descarga…"))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            android.util.Log.e("ModelDownloadWorker", "Preparación fallida", error)
            return Result.failure(workDataOf(KEY_STATUS to "error", KEY_MESSAGE to (error.message ?: "No se pudo iniciar la descarga")))
        }
        val optionalId = inputData.getString(KEY_OPTIONAL_ID)
        val policy = salve.core.LocalModelPolicy
        val intent = inputData.getString(KEY_INTENT) ?: ""
        if (inputData.getBoolean(KEY_FALLBACK, false)) {
            val engine = salve.core.SalveLLM.getInstance(applicationContext)
            val pending = engine.pendingFallbackFrom
            val candidate = policy.downloadFallback(pending)
                ?: return Result.success(workDataOf(KEY_STATUS to "ready", KEY_MESSAGE to "Respaldo ya no necesario"))
            if (!salve.core.ModelSelectionIntent.matches(applicationContext, intent))
                return Result.success(workDataOf(KEY_STATUS to "ready", KEY_MESSAGE to "Respaldo sustituido por otra elección"))
            return prepareOptional(candidate, intent, pending)
        }
        if (optionalId != null) return prepareOptional(optionalId, intent)
        // Solo se descargan los dos Gemma sin censura (Bryan, 9/12/2026): el primer arranque, «descarga
        // el modelo» y cualquier respaldo bajan Gemma 4 E2B sin censura; nunca un modelo normal.
        val prepared = prepareOptional(salve.core.LocalModelPolicy.DEFAULT_DOWNLOAD, intent)
        if (prepared is Result.Success) salve.core.AutoModelUpgrade.maybeUpgrade(applicationContext)
        return prepared
    }

    /**
     * Modelo opcional (fuera de la escalera automática), p. ej. Gemma 4 E4B: descarga fijada por
     * SHA-256 y activación con una respuesta real. Si no carga (RAM) o no responde, SalveLLM
     * restaura el modelo anterior.
     */
    private suspend fun prepareOptional(id: String, intent: String, fallbackFrom: String? = null): Result {
        return try {
            if (isStopped || !salve.core.ModelSelectionIntent.matches(applicationContext, intent))
                return Result.failure(workDataOf(KEY_STATUS to "cancelled", KEY_MESSAGE to "Solicitud sustituida o cancelada; no inicié la descarga"))
            val jsonBytes = withContext(Dispatchers.IO) {
                applicationContext.assets.open("config/models_optional.json").use { it.readBytes() }
            }
            var completed: salve.core.ModelDownloader.DownloadEvent.Completed? = null
            salve.core.ModelDownloader().downloadSelected(applicationContext, jsonBytes.inputStream(), id).collect { event ->
                when (event) {
                    is salve.core.ModelDownloader.DownloadEvent.Started -> updateProgress(0, "Iniciando transferencia; aún no hay bytes confirmados.", PHASE_CONNECTING)
                    is salve.core.ModelDownloader.DownloadEvent.Progress -> updateProgress(
                        ((event.bytes * 100) / event.totalBytes).toInt().coerceIn(0, 98),
                        "${event.id}: ${event.bytes / 1_000_000} / ${event.totalBytes / 1_000_000} MB", PHASE_TRANSFER)
                    is salve.core.ModelDownloader.DownloadEvent.Verifying -> updateProgress(99, "Verificando el archivo completo; todavía no está activado.", PHASE_VERIFYING)
                    is salve.core.ModelDownloader.DownloadEvent.Completed -> completed = event
                    is salve.core.ModelDownloader.DownloadEvent.Error -> throw event.error
                    else -> Unit
                }
            }
            val file = completed ?: throw java.io.IOException("No se confirmó el archivo de $id")
            if (isStopped || !salve.core.ModelSelectionIntent.matches(applicationContext, intent))
                return Result.failure(workDataOf(KEY_STATUS to "cancelled", KEY_MESSAGE to "Solicitud sustituida o cancelada; no activé el archivo descargado"))
            // La visión (mmproj) no se activa: queda junto a su modelo y se carga cuando llegue una foto.
            // La voz neuronal tampoco se activa como modelo: Salve cambia de motor de voz ella sola.
            if (id == salve.core.voice.NeuralVoice.ID) {
                salve.core.voice.NeuralVoice.notifyChanged()
                return Result.success(workDataOf(KEY_OPTIONAL_ID to id, KEY_STATUS to "ready",
                    KEY_MESSAGE to "Voz neuronal lista: Salve ya habla con ella."))
            }
            if (salve.core.LocalModelPolicy.isVisionCompanion(id))
                return Result.success(workDataOf(KEY_OPTIONAL_ID to id, KEY_STATUS to "ready", KEY_MESSAGE to "$id lista: ya puedo ver fotos con este modelo."))
            if (!salve.core.ModelSelectionIntent.matches(applicationContext, intent)) {
                return Result.success(workDataOf(KEY_OPTIONAL_ID to id, KEY_STATUS to "downloaded",
                    KEY_MESSAGE to "$id verificado; no se activó porque elegiste otro modelo."))
            }
            updateProgress(99, "Archivo verificado; comprobando activación local. No está descargando de Internet.", PHASE_ACTIVATING)
            val result = withContext(Dispatchers.IO) {
                val llm = salve.core.SalveLLM.getInstance(applicationContext)
                // El modelo sin censura se carga «sí o sí»: si falta memoria, espera a que Android la libere y reintenta.
                val stopped = java.util.function.BooleanSupplier {
                    isStopped || !salve.core.ModelSelectionIntent.matches(applicationContext, intent)
                }
                val activate = java.util.function.Supplier {
                    if (fallbackFrom != null && llm.pendingFallbackFrom != fallbackFrom)
                        salve.core.ModelResult.failure(salve.core.ModelResult.Status.CANCELLED, "Respaldo sustituido", 0)
                    else llm.activateDownloadedModel(file.file.absolutePath, file.supportsVision, stopped, intent)
                }
                if (salve.core.LocalModelPolicy.isUncensored(id))
                    salve.core.ModelActivationRetry.run(activate, stopped)
                else activate.get()
            }
            if (result.isSuccess && (isStopped || !salve.core.ModelSelectionIntent.matches(applicationContext, intent)))
                return Result.failure(workDataOf(KEY_STATUS to "cancelled", KEY_MESSAGE to "La elección cambió; no confirmo que el modelo siga activo"))
            if (result.isSuccess) {
                // Activo: ahora sus ojos (~1 GB, también solo con Wi-Fi), si aún no están.
                salve.core.LocalModelPolicy.visionFor(id)?.let { vision ->
                    val visionFile = java.io.File(salve.core.ModelStore.dir(applicationContext), salve.core.LocalModelPolicy.visionFileFor(id)!!)
                    if (!visionFile.isFile) enqueueOptionalAfterCurrent(applicationContext, vision)
                }
                Result.success(workDataOf(KEY_OPTIONAL_ID to id, KEY_STATUS to "ready",
                    KEY_MESSAGE to "$id activo. " + salve.core.SalveLLM.getInstance(applicationContext).statusDescription))
            }
            else Result.failure(workDataOf(KEY_OPTIONAL_ID to id, KEY_STATUS to "error",
                KEY_MESSAGE to "$id descargado pero no se pudo activar; se conserva el modelo anterior. ${result.error ?: ""}"))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            android.util.Log.e("ModelDownloadWorker", "Modelo opcional fallido", error)
            Result.failure(workDataOf(KEY_OPTIONAL_ID to id, KEY_STATUS to "error", KEY_MESSAGE to (error.message ?: "No se pudo preparar $id")))
        }
    }

    private suspend fun updateProgress(percent: Int, message: String, phase: String) {
        setProgress(workDataOf(KEY_PROGRESS to percent, KEY_MESSAGE to message, KEY_STATUS to "running", KEY_PHASE to phase,
            KEY_OPTIONAL_ID to inputData.getString(KEY_OPTIONAL_ID)))
        try {
            val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(NOTIFICATION_ID, buildNotification(message, percent))
        } catch (error: SecurityException) {
            android.util.Log.w("ModelDownloadWorker", "Notificación de progreso no permitida")
        }
    }

    private fun createForegroundInfo(message: String): ForegroundInfo {
        val notification = buildNotification(message, 0)
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else ForegroundInfo(NOTIFICATION_ID, notification)
    }

    private fun buildNotification(message: String, progress: Int): Notification =
        NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setContentTitle("Modelo local de Salve").setContentText(message)
            .setSmallIcon(android.R.drawable.stat_sys_download).setOnlyAlertOnce(true)
            .setProgress(100, progress, progress == 0 || progress == 99)
            .addAction(android.R.drawable.ic_media_pause, "Pausar",
                WorkManager.getInstance(applicationContext).createCancelPendingIntent(id))
            .build()

    private fun ensureNotificationChannel() {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Descarga del modelo local", NotificationManager.IMPORTANCE_LOW))
    }

    companion object {
        const val UNIQUE_WORK_NAME = "model_download_work"
        const val KEY_PROGRESS = "progress"
        const val KEY_MESSAGE = "message"
        const val KEY_STATUS = "status"
        const val KEY_PHASE = "phase"
        const val PHASE_CONNECTING = "connecting"
        const val PHASE_TRANSFER = "transfer"
        const val PHASE_VERIFYING = "verifying"
        const val PHASE_ACTIVATING = "activating"
        private const val KEY_FALLBACK = "fallback_only"
        private const val FALLBACK_WORK = "model_fallback_work"
        private const val KEY_INTENT = "selection_intent"
        /** También va en el progreso y el resultado: la pantalla sabe qué modelo reintentar. */
        const val KEY_OPTIONAL_ID = "optional_model_id"
        const val MODEL_TAG = "salve.model:"
        const val ORDER_TAG = "salve.order:"
        private val requestOrder = java.util.concurrent.atomic.AtomicLong(0)
        private fun nextOrder(): Long = requestOrder.updateAndGet { maxOf(it + 1, System.currentTimeMillis()) }

        /**
         * Como [enqueueOptional], pero detrás de la descarga en curso si la hay (con KEEP se
         * descartaría en silencio mientras se prepara el modelo por defecto).
         */
        @JvmStatic fun enqueueOptionalAfterCurrent(context: Context, id: String) {
            val work = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                .addTag(MODEL_TAG + id).addTag(ORDER_TAG + nextOrder())
                .setInputData(workDataOf(KEY_OPTIONAL_ID to id,
                    KEY_INTENT to salve.core.ModelSelectionIntent.current(context)))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED)
                    .setRequiresStorageNotLow(true).build()).build()
            WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, work)
        }

        /** Descarga y activa un modelo de config/models_optional.json (solo Wi-Fi). */
        @JvmStatic @JvmOverloads fun enqueueOptional(context: Context, id: String, allowMetered: Boolean = false) {
            val intent = if (salve.core.LocalModelPolicy.isUncensored(id))
                salve.core.ModelSelectionIntent.reserve(context) else salve.core.ModelSelectionIntent.current(context)
            val work = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                .addTag(MODEL_TAG + id).addTag(ORDER_TAG + nextOrder())
                .setInputData(workDataOf(KEY_OPTIONAL_ID to id, KEY_INTENT to intent))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(if (allowMetered) NetworkType.CONNECTED else NetworkType.UNMETERED)
                    .setRequiresStorageNotLow(true).build()).build()
            // Detrás de lo que esté descargando (antes, KEEP descartaba en silencio el modelo pedido).
            WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, work)
        }
        private const val CHANNEL_ID = "model_download_channel"
        private const val NOTIFICATION_ID = 2001

        /** One verified E2B fallback job per active selection and failed model. */
        @JvmStatic fun enqueueFallback(context: Context) {
            val prefs = context.getSharedPreferences("salve_prefs", Context.MODE_PRIVATE)
            val pending = prefs.getString(salve.core.LocalModelPolicy.PENDING_KEY, null)
                ?: if (!prefs.getString(salve.core.LocalModelPolicy.FAILURE_KEY, null).isNullOrBlank()) salve.core.LocalModelPolicy.LIGHT else return
            if (salve.core.LocalModelPolicy.downloadFallback(pending) == null ||
                !salve.core.ModelSelectionIntent.reserveFallbackJob(context, pending)) return
            // Cached recovery is performed synchronously by SalveLLM with no socket access.
            // A corrupt cache may require a new transfer, so background work still requires Wi-Fi.
            val work = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                .setInputData(workDataOf(KEY_FALLBACK to true,
                    KEY_INTENT to salve.core.ModelSelectionIntent.current(context)))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED)
                    .setRequiresStorageNotLow(true).build()).build()
            try { WorkManager.getInstance(context).enqueueUniqueWork(FALLBACK_WORK, ExistingWorkPolicy.KEEP, work) }
            catch (failure: RuntimeException) { salve.core.ModelSelectionIntent.clearFallbackJob(context); throw failure }
        }

        /** «¿Cómo va la descarga?»: lo que está bajando, lo que espera y cómo acabó la última, en palabras. */
        @JvmStatic fun describe(context: Context): String {
            val infos = try {
                val manager = WorkManager.getInstance(context)
                manager.getWorkInfosForUniqueWork(UNIQUE_WORK_NAME).get(3, java.util.concurrent.TimeUnit.SECONDS) +
                        manager.getWorkInfosForUniqueWork(FALLBACK_WORK).get(3, java.util.concurrent.TimeUnit.SECONDS)
            } catch (error: Exception) { return "No pude consultar las descargas." }
            if (infos.isEmpty()) return "No hay ninguna descarga de modelos en marcha ni pendiente."
            val lines = infos.map { info ->
                val message = if (info.state.isFinished) info.outputData.getString(KEY_MESSAGE) else info.progress.getString(KEY_MESSAGE)
                when (info.state) {
                    androidx.work.WorkInfo.State.RUNNING -> "Preparando: " + (message ?: "empezando…") +
                        (info.progress.getInt(KEY_PROGRESS, -1).takeIf { it >= 0 }?.let { " ($it %)" } ?: "")
                    androidx.work.WorkInfo.State.ENQUEUED, androidx.work.WorkInfo.State.BLOCKED ->
                        "En cola: espera Wi-Fi, espacio libre o a que termine la descarga anterior."
                    androidx.work.WorkInfo.State.SUCCEEDED -> "Terminada: " + (message ?: "bien.")
                    androidx.work.WorkInfo.State.FAILED -> "Falló: " + (message ?: "sin motivo registrado.")
                    androidx.work.WorkInfo.State.CANCELLED -> "Cancelada."
                }
            }
            return lines.takeLast(3).joinToString("\n")
        }

        @JvmStatic @JvmOverloads
        fun enqueue(context: Context, allowMetered: Boolean = false) {
            val builder = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                .addTag(MODEL_TAG + salve.core.LocalModelPolicy.DEFAULT_DOWNLOAD).addTag(ORDER_TAG + nextOrder())
                .setInputData(workDataOf(KEY_INTENT to salve.core.ModelSelectionIntent.current(context))).setConstraints(
                Constraints.Builder().setRequiredNetworkType(if (allowMetered) NetworkType.CONNECTED else NetworkType.UNMETERED)
                    .setRequiresStorageNotLow(true).build())
            val manager = WorkManager.getInstance(context)
            if (!allowMetered) {
                manager.enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.KEEP, builder.build())
                return
            }
            // Update the queued Wi-Fi request rather than having KEEP ignore the user's network choice.
            val pending = manager.getWorkInfosForUniqueWork(UNIQUE_WORK_NAME)
            pending.addListener({
                try {
                    val existing = pending.get().firstOrNull { !it.state.isFinished }
                    if (existing == null) manager.enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.KEEP, builder.build())
                    // The existing work might be another model or a companion. Never replace its input
                    // with a default request merely to change connectivity; it can finish on Wi-Fi.
                } catch (error: Exception) {
                    android.util.Log.e("ModelDownloadWorker", "No se pudo cambiar la red de descarga", error)
                }
            }, androidx.core.content.ContextCompat.getMainExecutor(context))
        }
    }
}
