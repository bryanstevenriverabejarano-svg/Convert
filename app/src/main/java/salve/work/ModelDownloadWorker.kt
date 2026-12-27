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
            if (!isStopped && salve.core.ModelPreparationPolicy.retryForegroundDenial(error, runAttemptCount)) {
                android.util.Log.w("ModelDownloadWorker", "Android aplazó la preparación en segundo plano; reintento acotado")
                return Result.retry()
            }
            android.util.Log.e("ModelDownloadWorker", "Preparación fallida", error)
            return Result.failure(workDataOf(KEY_STATUS to "error", KEY_MESSAGE to (error.message ?: "No se pudo iniciar la descarga")))
        }
        // APPEND may merge a parent's output into this request. The immutable request tag
        // identifies the actual model; the legacy output key is not authoritative.
        val id = try {
            salve.core.ModelPreparationPolicy.targetForWork(tags, inputData.getString(KEY_REQUEST_ID),
                inputData.getString(KEY_OPTIONAL_ID), salve.core.LocalModelPolicy.DEFAULT_DOWNLOAD)
        } catch (invalid: IllegalArgumentException) {
            return Result.failure(workDataOf(KEY_STATUS to "error", KEY_MESSAGE to "Destino de descarga incoherente."))
        }
        currentTarget = id
        val prepared = prepareOptional(id)
        if (prepared is Result.Success && id == salve.core.LocalModelPolicy.DEFAULT_DOWNLOAD)
            salve.core.AutoModelUpgrade.maybeUpgrade(applicationContext)
        return prepared
    }

    /**
     * Modelo opcional (fuera de la escalera automática), p. ej. Gemma 4 E4B: descarga fijada por
     * SHA-256 y activación con una respuesta real. Si no carga (RAM) o no responde, SalveLLM
     * restaura el modelo anterior.
     */
    private fun selectedE2b(): Boolean = salve.core.voice.AudioProjectorPolicy.requiresBf16(
        salve.core.LocalModelPolicy.idForPath(salve.core.SalveLLM.getInstance(applicationContext).activeModelPath()))

    private fun unmeteredWifi(): android.net.Network? {
        val manager=applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
            ?: return null
        val network=manager.activeNetwork ?: return null
        val caps=manager.getNetworkCapabilities(network) ?: return null
        return network.takeIf { caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)
                && caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED) }
    }

    private suspend fun prepareOptional(id: String): Result {
        val diagnostic=id==salve.core.voice.AudioProjectorArtifact.ID
        val automaticAudio=diagnostic && tags.contains(AUTOMATIC_AUDIO_TAG)
        if(automaticAudio && !selectedE2b())
            return Result.success(workDataOf(KEY_OPTIONAL_ID to id,KEY_STATUS to "ready",KEY_MESSAGE to "BF16 aplazado: Gemma E2B no seleccionado."))
        val wifi=if(diagnostic) unmeteredWifi() else null
        if(diagnostic && wifi==null)return Result.retry()
        return try {

            val jsonBytes = withContext(Dispatchers.IO) {
                applicationContext.assets.open(if (diagnostic) salve.core.voice.AudioProjectorArtifact.CATALOG else "config/models_optional.json").use { it.readBytes() }
            }
            val catalog = salve.core.ModelCatalog.read(jsonBytes.inputStream())
            val expected = catalog.findById(id) ?: throw java.io.IOException("Modelo solicitado ausente del catálogo")
            var completed: salve.core.ModelDownloader.DownloadEvent.Completed? = null
            if(diagnostic) {
                val target=salve.core.voice.AudioProjectorArtifact.bf16File(applicationContext.noBackupFilesDir)
                val part=java.io.File(target.absolutePath+".part")
                if(!salve.core.voice.AudioProjectorArtifact.present(target)
                    && !salve.core.voice.AudioProjectorArtifact.hasSpace(applicationContext.noBackupFilesDir.usableSpace,
                        if(part.isFile)part.length() else 0L))
                    throw java.io.IOException("Espacio insuficiente para el BF16 de audio.")
            }
            // Bind downloads to the verified Wi-Fi network; never migrate a BF16 transfer to SIM.
            val downloader=if(wifi!=null) salve.core.ModelDownloader(okhttp3.OkHttpClient.Builder()
                .connectTimeout(25,java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(25,java.util.concurrent.TimeUnit.SECONDS)
                .socketFactory(wifi.socketFactory)
                .dns { host -> wifi.getAllByName(host).toList() }.build()) else salve.core.ModelDownloader()
            val download = if (diagnostic) downloader.downloadDiagnosticProjector(applicationContext, jsonBytes.inputStream()) {
                unmeteredWifi()==wifi && (!automaticAudio || selectedE2b())
            }
                    else downloader.downloadSelected(applicationContext, jsonBytes.inputStream(), id)
            download.collect { event ->
                when (event) {
                    is salve.core.ModelDownloader.DownloadEvent.Progress -> updateProgress(
                        ((event.bytes * 100) / event.totalBytes).toInt().coerceIn(0, 98),
                        "${event.id}: ${event.bytes / 1_000_000} / ${event.totalBytes / 1_000_000} MB")
                    is salve.core.ModelDownloader.DownloadEvent.Verifying -> updateProgress(99, "Verificando ${event.id}…")
                    is salve.core.ModelDownloader.DownloadEvent.Completed -> completed = event
                    is salve.core.ModelDownloader.DownloadEvent.Error -> throw event.error
                    else -> Unit
                }
            }
            val file = completed ?: throw java.io.IOException("No se confirmó el archivo de $id")
            if (!salve.core.ModelPreparationPolicy.matchesCompletedArtifact(id, file.id, expected.filename,
                    expected.sizeBytes, file.file))
                throw java.io.IOException("La descarga no confirmó exactamente el artefacto solicitado")
            if (diagnostic) {
                if (!salve.core.voice.AudioProjectorArtifact.catalogMatches(expected))
                    throw java.io.IOException("Catálogo BF16 no coincide")
                withContext(Dispatchers.IO) { salve.core.voice.AudioProjectorArtifact.verifyDownloadedHeader(file.file) }
                return Result.success(workDataOf(KEY_OPTIONAL_ID to id, KEY_STATUS to "ready",
                    KEY_MESSAGE to "BF16 de audio descargado y verificado; se usa con Gemma E2B, sin cambiar el modelo ni los ojos F16."))
            }
            // La visión (mmproj) no se activa: queda junto a su modelo y se carga cuando llegue una foto.
            // La voz neuronal tampoco se activa como modelo: Salve cambia de motor de voz ella sola.
            if (id == salve.core.voice.NeuralVoice.ID) {
                salve.core.voice.NeuralVoice.notifyChanged()
                return Result.success(workDataOf(KEY_OPTIONAL_ID to id, KEY_STATUS to "ready",
                    KEY_MESSAGE to "Voz neuronal lista: Salve ya habla con ella."))
            }
            if (salve.core.LocalModelPolicy.isVisionCompanion(id))
                return Result.success(workDataOf(KEY_OPTIONAL_ID to id, KEY_STATUS to "ready", KEY_MESSAGE to if(id==salve.core.LocalModelPolicy.UNCENSORED_E2B_VISION) "$id: F16 de visión instalado; para audio se usa BF16 aparte." else "$id: componente de visión y audio instalado y verificado; falta comprobar una inferencia."))
            val llm = salve.core.SalveLLM.getInstance(applicationContext)
            val alreadyVerified = withContext(Dispatchers.IO) {
                llm.canReuseVerifiedDownload(file.file.absolutePath, file.supportsVision) { isStopped }
            }
            if (alreadyVerified && !isStopped) {
                requestVisionIfMissing(id, catalog)
                return Result.success(workDataOf(KEY_OPTIONAL_ID to id, KEY_STATUS to "ready",
                    KEY_MESSAGE to "$id ya estaba activo y verificado en esta sesión; conservo el motor cargado."))
            }
            updateProgress(99, "Cargando $id y comprobando una respuesta…")
            val result = withContext(Dispatchers.IO) {
                // El modelo sin censura se carga «sí o sí»: si falta memoria, espera a que Android la libere y reintenta.
                if (salve.core.LocalModelPolicy.isUncensored(id))
                    salve.core.ModelActivationRetry.run(
                        { llm.activateDownloadedModel(file.file.absolutePath, file.supportsVision) { isStopped } },
                        { isStopped })
                else llm.activateDownloadedModel(file.file.absolutePath, file.supportsVision) { isStopped }
            }
            if (result.isSuccess) {
                // Activo: ahora sus ojos (~1 GB, también solo con Wi-Fi), si aún no están.
                requestVisionIfMissing(id, catalog)
                Result.success(workDataOf(KEY_OPTIONAL_ID to id, KEY_STATUS to "ready",
                    KEY_MESSAGE to "$id activo. " + salve.core.SalveLLM.getInstance(applicationContext).statusDescription))
            }
            else Result.failure(workDataOf(KEY_OPTIONAL_ID to id, KEY_STATUS to "error",
                KEY_MESSAGE to "$id descargado pero no se pudo activar; se conserva el modelo anterior. ${result.error ?: ""}"))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if(automaticAudio && !selectedE2b())
                return Result.success(workDataOf(KEY_OPTIONAL_ID to id,KEY_STATUS to "ready",KEY_MESSAGE to "BF16 aplazado al cambiar de modelo."))
            if(diagnostic && unmeteredWifi()!=wifi && !isStopped)return Result.retry()
            android.util.Log.e("ModelDownloadWorker", "Modelo opcional fallido", error)
            Result.failure(workDataOf(KEY_OPTIONAL_ID to id, KEY_STATUS to "error", KEY_MESSAGE to (error.message ?: "No se pudo preparar $id")))
        }
    }

    private fun requestVisionIfMissing(id: String, catalog: salve.core.ModelCatalog) {
        salve.core.LocalModelPolicy.visionFor(id)?.let { vision ->
            val visionFile = java.io.File(salve.core.ModelStore.dir(applicationContext), salve.core.LocalModelPolicy.visionFileFor(id)!!)
            val expected = catalog.findById(vision)
            if (expected != null && (!visionFile.isFile || visionFile.length() != expected.sizeBytes) && !isStopped)
                enqueueOptionalAfterCurrent(applicationContext, vision)
        }
    }

    private var currentTarget: String? = null

    private suspend fun updateProgress(percent: Int, message: String) {
        setProgress(workDataOf(KEY_PROGRESS to percent, KEY_MESSAGE to message, KEY_STATUS to "running",
            KEY_OPTIONAL_ID to currentTarget))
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
        private const val KEY_FALLBACK = "fallback_only"
        /** Input-only key. Do not copy it into WorkManager output. */
        private const val KEY_REQUEST_ID = "requested_model_id"
        private const val AUTOMATIC_AUDIO_TAG = "automatic-e2b-audio"
        /** Legacy input plus progress/output for status UI; not authoritative in appended work. */
        const val KEY_OPTIONAL_ID = "optional_model_id"

        // Serializes query + enqueue completion off the UI thread, so rapid requests
        // cannot all observe the same stale pending-job snapshot.
        private val optionalQueue = java.util.concurrent.Executors.newSingleThreadExecutor()

        @JvmStatic fun enqueueOptionalAfterCurrent(context: Context, id: String) = enqueueOptionalOnce(context, id)

        /** Download or activate a distinct target, respecting the existing serial Wi-Fi chain. */
        @JvmStatic fun enqueueOptional(context: Context, id: String) = enqueueOptionalOnce(context, id)

        @JvmStatic fun enqueueAutomaticAudio(context: Context) =
            enqueueOptionalOnce(context,salve.core.voice.AudioProjectorArtifact.ID,true)

        private fun enqueueOptionalOnce(context: Context, id: String, automaticAudio: Boolean = false) {
            val app = context.applicationContext
            optionalQueue.execute {
                try {
                    val manager = WorkManager.getInstance(app)
                    val infos = manager.getWorkInfosForUniqueWork(UNIQUE_WORK_NAME)
                        .get(5, java.util.concurrent.TimeUnit.SECONDS)
                    if (infos.any { salve.core.ModelPreparationPolicy.pendingFor(id, it.tags, it.state.isFinished) })
                        return@execute
                    val work = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                        .setInputData(workDataOf(KEY_REQUEST_ID to id))
                        .apply { if(automaticAudio) addTag(AUTOMATIC_AUDIO_TAG) }
                        .addTag(salve.core.ModelPreparationPolicy.tag(id))
                        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED)
                            .setRequiresStorageNotLow(true).build()).build()
                    // APPEND keeps distinct targets sequential; wait for insertion to finish
                    // before checking the next request, not for download completion.
                    manager.enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, work)
                        .result.get(10, java.util.concurrent.TimeUnit.SECONDS)
                } catch (interrupted: InterruptedException) {
                    Thread.currentThread().interrupt()
                } catch (error: Exception) {
                    android.util.Log.e("ModelDownloadWorker", "No se pudo comprobar o poner en cola el modelo", error)
                }
            }
        }
        private const val CHANNEL_ID = "model_download_channel"
        private const val NOTIFICATION_ID = 2001

        /** Persisted 8B pressure/failure tries 3B first; a 3B failure permits Gemma. */
        @JvmStatic fun enqueueFallback(context: Context) {
            val prefs = context.getSharedPreferences("salve_prefs", Context.MODE_PRIVATE)
            val pending = prefs.getString(salve.core.LocalModelPolicy.PENDING_KEY, null)
                ?: if (!prefs.getString(salve.core.LocalModelPolicy.FAILURE_KEY, null).isNullOrBlank()) salve.core.LocalModelPolicy.LIGHT else return
            if (salve.core.LocalModelPolicy.next(pending) == null) return
            // Cached recovery is performed synchronously by SalveLLM with no socket access.
            // A corrupt cache may require a new transfer, so background work still requires Wi-Fi.
            val work = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                .setInputData(workDataOf(KEY_FALLBACK to true))
                .addTag(salve.core.ModelPreparationPolicy.tag(salve.core.LocalModelPolicy.DEFAULT_DOWNLOAD))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED)
                    .setRequiresStorageNotLow(true).build()).build()
            WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.KEEP, work)
        }

        /** «¿Cómo va la descarga?»: lo que está bajando, lo que espera y cómo acabó la última, en palabras. */
        @JvmStatic fun describe(context: Context): String {
            val infos = try {
                WorkManager.getInstance(context).getWorkInfosForUniqueWork(UNIQUE_WORK_NAME).get(3, java.util.concurrent.TimeUnit.SECONDS)
            } catch (error: Exception) { return "No pude consultar las descargas." }
            if (infos.isEmpty()) return "No hay ninguna descarga de modelos en marcha ni pendiente."
            val lines = infos.map { info ->
                val message = info.progress.getString(KEY_MESSAGE) ?: info.outputData.getString(KEY_MESSAGE)
                when (info.state) {
                    androidx.work.WorkInfo.State.RUNNING -> "Descargando: " + (message ?: "empezando…") +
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
                .addTag(salve.core.ModelPreparationPolicy.tag(salve.core.LocalModelPolicy.DEFAULT_DOWNLOAD)).setConstraints(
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
                    if (existing != null) manager.updateWork(builder.setId(existing.id).build())
                    else manager.enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.KEEP, builder.build())
                } catch (error: Exception) {
                    android.util.Log.e("ModelDownloadWorker", "No se pudo cambiar la red de descarga", error)
                }
            }, androidx.core.content.ContextCompat.getMainExecutor(context))
        }
    }
}
