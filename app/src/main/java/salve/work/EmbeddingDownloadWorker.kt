package salve.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.*
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import salve.core.EmbeddingsIndex
import salve.core.VerifiedModelFile
import salve.core.embeddings.EmbeddingArtifacts
import java.util.concurrent.TimeUnit

/** Independent Wi-Fi download. A partial model/tokenizer pair never becomes runnable. */
class EmbeddingDownloadWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    private var lastProgressAt = 0L
    override suspend fun doWork(): Result {
        val request = inputData.getString(REQUEST)
        if (!current(request) || isStopped) return Result.success()
        val artifacts = EmbeddingsIndex.artifacts(applicationContext)
        val transfer = VerifiedModelFile(OkHttpClient.Builder().connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS).build())
        return try {
            foreground("Preparando memoria en español", 0)
            coroutineScope {
                val work = currentCoroutineContext()
                val cancellation = launch(start = CoroutineStart.UNDISPATCHED) {
                    try { awaitCancellation() } finally { transfer.cancel() }
                }
                try {
                    runInterruptible(Dispatchers.IO) {
                        check(artifacts.directory.exists() || artifacts.directory.mkdirs()) { "Sin almacenamiento para la memoria" }
                        check(artifacts.directory.usableSpace >= EmbeddingArtifacts.TOTAL_BYTES) { "Almacenamiento insuficiente" }
                        transfer.download(EmbeddingArtifacts.MODEL_URL, artifacts.model, EmbeddingArtifacts.MODEL_BYTES,
                            EmbeddingArtifacts.MODEL_SHA, { bytes, _, verifying ->
                                publish(if (verifying) "Verificando modelo de memoria" else "Descargando memoria en español",
                                    (bytes * 100 / EmbeddingArtifacts.TOTAL_BYTES).toInt(), request)
                            }, { !work.isActive || isStopped || !current(request) })
                        transfer.download(EmbeddingArtifacts.TOKENIZER_URL, artifacts.tokenizer, EmbeddingArtifacts.TOKENIZER_BYTES,
                            EmbeddingArtifacts.TOKENIZER_SHA, { bytes, _, verifying ->
                                publish(if (verifying) "Verificando tokenizador" else "Descargando tokenizador",
                                    ((EmbeddingArtifacts.MODEL_BYTES + bytes) * 100 / EmbeddingArtifacts.TOTAL_BYTES).toInt(), request)
                            }, { !work.isActive || isStopped || !current(request) })
                        work.ensureActive()
                        if (isStopped || !commitVerified(applicationContext, request, artifacts))
                            throw CancellationException("Solicitud revocada")
                    }
                } finally { cancellation.cancel(); transfer.cancel() }
            }
            currentCoroutineContext().ensureActive()
            if (isStopped || !current(request)) return Result.success()
            // Verification of bytes is not calibration or inference evidence.
            finish(applicationContext, request, "Archivos verificados; recuperación semántica todavía no comprobada")
            Result.success()
        } catch (cancelled: CancellationException) {
            finish(applicationContext, request, "Descarga pausada; reanuda manualmente")
            throw cancelled
        } catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            if (!current(request) || isStopped) return Result.success()
            if (runAttemptCount < 2) {
                statusCurrent(applicationContext, request, "Descarga incompleta; esperando reintento autorizado")
                Result.retry()
            } else {
                finish(applicationContext, request, "Descarga incompleta; requiere nueva solicitud")
                Result.failure()
            }
        } finally { transfer.cancel() }
    }
    private fun notification(message: String, percent: Int) = NotificationCompat.Builder(applicationContext, CHANNEL)
        .setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("Memoria en español")
        .setContentText(message).setOnlyAlertOnce(true).setProgress(100, percent, false)
        .addAction(android.R.drawable.ic_media_pause, "Pausar", WorkManager.getInstance(applicationContext).createCancelPendingIntent(id))
        .build()
    private suspend fun foreground(message: String, percent: Int) {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Memoria en español", NotificationManager.IMPORTANCE_LOW))
        val info = if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(NOTIFICATION, notification(message, percent), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else ForegroundInfo(NOTIFICATION, notification(message, percent))
        setForeground(info)
    }
    private fun publish(message: String, percent: Int, request: String?) {
        if (!current(request) || isStopped) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastProgressAt < 500 && percent < 100) return
        lastProgressAt = now
        if (!statusCurrent(applicationContext, request, "$message ($percent %)")) return
        setProgressAsync(workDataOf("progress" to percent, "message" to message))
        try {
            (applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .notify(NOTIFICATION, notification(message, percent))
        } catch (_: SecurityException) { }
    }
    companion object {
        const val NAME = "salve-spanish-embeddings-v1"
        private const val PREFS = "salve_embedding_download"
        private const val CHANNEL = "salve_embedding_download"
        private const val NOTIFICATION = 2002
        private const val REQUEST = "download_request_v2"
        // Authorization is deliberately process-local. A worker restored after a reboot cannot continue without a new tap.
        @Volatile private var currentRequest: String? = null
        private fun current(token: String?): Boolean = token != null && token == currentRequest
        @Synchronized private fun statusCurrent(context: Context, token: String?, message: String): Boolean {
            if (!current(token)) return false
            status(context, message)
            return true
        }
        @Synchronized private fun finish(context: Context, token: String?, message: String) {
            if (!current(token)) return
            status(context, message)
            currentRequest = null
        }
        @Synchronized private fun commitVerified(context: Context, token: String?, artifacts: EmbeddingArtifacts): Boolean {
            if (!current(token)) return false
            artifacts.markVerified()
            status(context, "Archivos verificados; recuperación semántica todavía no comprobada")
            return true
        }
        /** Only the visible explicit Prepare/Resume action is permitted to download these public files. */
        @JvmStatic @Synchronized fun enqueue(context: Context, resume: Boolean = false) {
            if (!resume) return
            if (EmbeddingsIndex.artifacts(context).installed()) {
                status(context, "Archivos disponibles; comprueba el estado de recuperación semántica")
                return
            }
            val request = java.util.UUID.randomUUID().toString()
            currentRequest = request
            try {
                val work = OneTimeWorkRequestBuilder<EmbeddingDownloadWorker>()
                    .setInputData(workDataOf(REQUEST to request))
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED)
                        .setRequiresStorageNotLow(true).build())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
                WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, work)
                status(context, "Esperando Wi-Fi: descarga solicitada de 123,42 MB")
            } catch (_: RuntimeException) {
                finish(context, request, "No se pudo programar la descarga")
            }
        }
        @JvmStatic @Synchronized fun pause(context: Context) {
            currentRequest = null
            status(context, "Descarga pausada; pulsa Preparar / reanudar para continuar")
            try { WorkManager.getInstance(context).cancelUniqueWork(NAME) } catch (_: RuntimeException) { }
        }
        @JvmStatic fun describe(context: Context): String = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("status", "Memoria en español pendiente de preparar (123,42 MB)")!!
        @JvmStatic fun status(context: Context, message: String) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("status", message).apply()
        }
    }
}
