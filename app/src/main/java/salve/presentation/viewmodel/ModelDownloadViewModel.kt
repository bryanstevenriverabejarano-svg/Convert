package salve.presentation.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.map
import androidx.work.WorkInfo
import androidx.work.WorkManager
import salve.work.ModelDownloadWorker
import java.util.UUID

class ModelDownloadViewModel(application: Application) : AndroidViewModel(application) {
    private val workManager = WorkManager.getInstance(application)
    private var activeCount = 0
    var hiddenId: UUID? = null
    var hiddenErrorId: UUID? = null
    internal fun isHidden(state: DownloadUiState): Boolean = hiddenFor(state.id, state is DownloadUiState.Error, hiddenId, hiddenErrorId)
    val uiState: LiveData<DownloadUiState> = workManager
        .getWorkInfosForUniqueWorkLiveData(ModelDownloadWorker.UNIQUE_WORK_NAME).map { infos ->
            activeCount = infos.count { !it.state.isFinished }
            val info = chooseWork(infos)
            if (info == null) DownloadUiState.Idle
            else {
                val data = if (info.state.isFinished) info.outputData else info.progress
                val message = data.getString(ModelDownloadWorker.KEY_MESSAGE)
                val model = data.getString(ModelDownloadWorker.KEY_OPTIONAL_ID)
                    ?: info.tags.firstOrNull { it.startsWith(ModelDownloadWorker.MODEL_TAG) }?.removePrefix(ModelDownloadWorker.MODEL_TAG)
                when (info.state) {
                    WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> DownloadUiState.Running(0,
                        queueMessage("Esperando conexión, espacio libre o la descarga anterior.", activeCount), model, info.id, activeCount == 1, "Solicitud en espera")
                    WorkInfo.State.RUNNING -> DownloadUiState.Running(data.getInt(ModelDownloadWorker.KEY_PROGRESS,0).coerceIn(0,100),
                        queueMessage(message, activeCount), model, info.id, activeCount == 1, phaseTitle(data.getString(ModelDownloadWorker.KEY_PHASE)))
                    WorkInfo.State.SUCCEEDED -> DownloadUiState.Success(message, model, info.id)
                    WorkInfo.State.FAILED -> DownloadUiState.Error(message ?: "No se pudo preparar el modelo",model,info.id)
                    WorkInfo.State.CANCELLED -> DownloadUiState.Error("Descarga cancelada; comprueba el progreso guardado al reintentar.",model,info.id)
                }
            }
        }

    /** Read-only description for the header; a request is not an installed model. */
    fun getPreparationSummary(initialRequested: Boolean): String =
        preparationSummary(uiState.value, initialRequested)

    @JvmOverloads fun startDownload(allowMetered:Boolean=false) {
        ModelDownloadWorker.enqueue(getApplication(),allowMetered)
    }

    /** Legacy callers can request base explicitly; the overlay never guesses a missing model. */
    fun retry(model:String?) {
        if(model!=null) ModelDownloadWorker.enqueueOptional(getApplication(),model) else startDownload()
    }
    fun retry(id:UUID?,model:String?) {
        val state=uiState.value
        if(state is DownloadUiState.Error && state.id==id && model!=null && state.model==model) retry(model)
    }
    fun pauseDownload() {
        val state=uiState.value as? DownloadUiState.Running ?: return
        pauseDownload(state.id)
    }
    fun pauseDownload(id:UUID?) {
        val state=uiState.value as? DownloadUiState.Running ?: return
        if(id!=null && state.id==id && state.pausable && activeCount==1) {
            // Cancellation propagates to dependent work. Recheck actual queue before cancelling.
            val pending=workManager.getWorkInfosForUniqueWork(ModelDownloadWorker.UNIQUE_WORK_NAME)
            pending.addListener({
                try {
                    val active=pending.get().filter{!it.state.isFinished}
                    if(active.size==1 && active.single().id==id && (uiState.value as? DownloadUiState.Running)?.id==id)
                        workManager.cancelWorkById(id)
                } catch (_:Exception) {}
            }, androidx.core.content.ContextCompat.getMainExecutor(getApplication()))
        }
    }

    companion object {
        // Report only the local preparation queue, not which language model is installed or running.
        // Auxiliary tasks can share this queue. Never surface untrusted output text in the header.
        internal fun preparationSummary(state: DownloadUiState?, initialRequested: Boolean): String =
            when (state) {
                null -> "Estado de preparación aún no consultado"
                DownloadUiState.Idle -> if (initialRequested)
                    "Solicitud inicial registrada; ninguna preparación visible"
                else "Ninguna preparación visible"
                is DownloadUiState.Running -> when (state.title) {
                    "Solicitud en espera" -> "Preparación local en espera"
                    "Conectando para transferir" -> "Preparación local conectando"
                    "Descargando modelo local" -> "Preparación local transfiriendo"
                    "Verificando integridad" -> "Preparación local verificando"
                    "Comprobando activación local" -> "Preparación local comprobando activación"
                    else -> "Preparación local en curso; fase no confirmada"
                }
                is DownloadUiState.Success -> "Última preparación local finalizada; sin modelo activo"
                is DownloadUiState.Error -> "Última preparación local fallida o cancelada"
            }

        internal fun hiddenFor(id: UUID?, error: Boolean, hiddenId: UUID?, hiddenErrorId: UUID?): Boolean =
            id != null && id == (if (error) hiddenErrorId else hiddenId)
        internal fun phaseTitle(phase: String?): String = when (phase) {
            ModelDownloadWorker.PHASE_CONNECTING -> "Conectando para transferir"
            ModelDownloadWorker.PHASE_TRANSFER -> "Descargando modelo local"
            ModelDownloadWorker.PHASE_VERIFYING -> "Verificando integridad"
            ModelDownloadWorker.PHASE_ACTIVATING -> "Comprobando activación local"
            else -> "Preparando modelo; fase no informada"
        }
        internal fun queueMessage(message: String?, activeCount: Int): String? =
            if (activeCount <= 1) message else listOfNotNull(message,
                "Otras solicitudes pendientes o en curso en esta cola: ${activeCount - 1}. La pausa individual no está disponible mientras hay varias.").joinToString("\n")
        internal fun chooseWork(infos:List<WorkInfo>):WorkInfo? {
            fun order(info:WorkInfo)=info.tags.firstOrNull{it.startsWith(ModelDownloadWorker.ORDER_TAG)}
                ?.removePrefix(ModelDownloadWorker.ORDER_TAG)?.toLongOrNull() ?: Long.MIN_VALUE
            val active=infos.filter{!it.state.isFinished}
            if(active.isNotEmpty())return active.sortedWith(compareBy<WorkInfo>{
                when(it.state){WorkInfo.State.RUNNING->0;WorkInfo.State.ENQUEUED->1;else->2}
            }.thenBy{order(it)}.thenBy{it.id.toString()}).first()
            // Untagged historical results have no trustworthy order; do not claim they're latest.
            return infos.filter{order(it)!=Long.MIN_VALUE}.maxByOrNull{order(it)}
        }
    }
}

sealed class DownloadUiState {
    abstract val id:UUID?
    data object Idle:DownloadUiState(){override val id:UUID?=null}
    data class Running(val percent:Int,val message:String?,val model:String?=null,override val id:UUID?=null,val pausable:Boolean=false,val title:String="Preparando el modelo local"):DownloadUiState()
    data class Success(val message:String?,val model:String?=null,override val id:UUID?=null):DownloadUiState()
    data class Error(val message:String,val model:String?=null,override val id:UUID?=null):DownloadUiState()
}
