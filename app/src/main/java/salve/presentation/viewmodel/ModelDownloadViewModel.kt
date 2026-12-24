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
                        "Esperando conexión, espacio libre o la descarga anterior.", model, info.id, activeCount == 1)
                    WorkInfo.State.RUNNING -> DownloadUiState.Running(data.getInt(ModelDownloadWorker.KEY_PROGRESS,0).coerceIn(0,100),
                        message, model, info.id, activeCount == 1)
                    WorkInfo.State.SUCCEEDED -> DownloadUiState.Success(message, model, info.id)
                    WorkInfo.State.FAILED -> DownloadUiState.Error(message ?: "No se pudo preparar el modelo",model,info.id)
                    WorkInfo.State.CANCELLED -> DownloadUiState.Error("Descarga cancelada; comprueba el progreso guardado al reintentar.",model,info.id)
                }
            }
        }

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
    data class Running(val percent:Int,val message:String?,val model:String?=null,override val id:UUID?=null,val pausable:Boolean=false):DownloadUiState()
    data class Success(val message:String?,val model:String?=null,override val id:UUID?=null):DownloadUiState()
    data class Error(val message:String,val model:String?=null,override val id:UUID?=null):DownloadUiState()
}
