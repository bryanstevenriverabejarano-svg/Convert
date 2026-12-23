package salve.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import net.lingala.zip4j.ZipFile
import java.io.File

/**
 * Utilidad para descomprimir modelos ZIP usando Zip4j con soporte Zip64.
 */
class ModelZipExtractor(
    private val bufferSize: Int = DEFAULT_BUFFER_SIZE
) {
    suspend fun extract(context: Context, zipFile: File, prefixLower: String): File {
        return withContext(Dispatchers.IO) {
            extractInternal(context, zipFile, prefixLower)
        }
    }

    fun extractWithProgress(context: Context, zipFile: File, prefixLower: String): Flow<ExtractProgress> {
        return channelFlow {
            withContext(Dispatchers.IO) {
                try {
                    validateZip(zipFile)
                    trySend(ExtractProgress.Progress(0))
                    val targetDir = extractInternal(context, zipFile, prefixLower)
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    trySend(ExtractProgress.Progress(100))
                    trySend(ExtractProgress.Completed(targetDir))
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (e: Exception) {
                    trySend(ExtractProgress.Error(e))
                    ModelConsoleOverlay.log("⚠ Error al descomprimir: ${e.message}")
                    ModelConsoleOverlay.hideDelayed(2500)
                }
            }
        }.flowOn(Dispatchers.IO)
    }

    private suspend fun extractInternal(context: Context, zipFile: File, prefixLower: String): File {
        validateZip(zipFile)

        val targetDir = targetDir(context, prefixLower)
        val zf = ZipFile(zipFile)
        val headers = zf.fileHeaders
        val entries = headers.map { ZipPublicationPolicy.Entry(it.fileName, it.uncompressedSize, it.isDirectory, it.crc) }
        val total = ZipPublicationPolicy.validate(entries)
        if (targetDir.exists()) {
            if (ZipPublicationPolicy.complete(targetDir, entries)) return targetDir
            throw IllegalStateException("Existe una carpeta incompleta; se conserva. Elige otro nombre para importar.")
        }
        val parent = targetDir.parentFile!!
        if (total > parent.usableSpace - 256L * 1024 * 1024)
            throw IllegalStateException("Espacio insuficiente para el tamaño descomprimido.")
        val stage = java.nio.file.Files.createTempDirectory(parent.toPath(), ".model-stage-").toFile()
        ModelConsoleOverlay.show()
        ModelConsoleOverlay.log("Descomprimiendo en carpeta temporal…")
        try {
            // Validate every member before extraction. No partially extracted directory is a model.
            zf.setBufferSize(bufferSize)
            zf.setRunInThread(false)
            val unzip = net.lingala.zip4j.model.UnzipParameters()
            unzip.setExtractSymbolicLinks(false)
            zf.extractAll(stage.absolutePath, unzip)
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            check(ZipPublicationPolicy.complete(stage, entries)) { "ZIP incompleto; no se publicó el modelo." }
            java.nio.file.Files.move(stage.toPath(), targetDir.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE)
            ModelConsoleOverlay.log("Modelo descomprimido: $prefixLower")
            ModelConsoleOverlay.hideDelayed(1200)
            return targetDir
        } finally {
            if (stage.exists()) stage.deleteRecursively()
        }
    }

    private fun validateZip(zipFile: File?) {
        require(!(zipFile == null || !zipFile.exists())) { "ZIP inválido o inexistente" }
        check(zipFile.length() >= MIN_ZIP_BYTES) { "Archivo ZIP demasiado pequeño: ${zipFile.length()}" }
    }

    private fun targetDir(context: Context, prefixLower: String): File {
        require(prefixLower.matches(Regex("[A-Za-z0-9._-]{1,120}")) && prefixLower != "." && prefixLower != "..") { "Nombre de carpeta inválido" }
        return File(ModelStore.dir(context), prefixLower)
    }

    sealed class ExtractProgress {
        data class Progress(val percent: Int) : ExtractProgress()
        data class Completed(val targetDir: File) : ExtractProgress()
        data class Error(val error: Exception) : ExtractProgress()
    }

    companion object {
        private const val TAG = "ModelZipExtractor"
        private const val DEFAULT_BUFFER_SIZE = 256 * 1024
        private const val MIN_ZIP_BYTES = 1L shl 20

        @JvmStatic
        @JvmOverloads
        fun extractSync(context: Context, zipFile: File, prefixLower: String, bufferSize: Int = DEFAULT_BUFFER_SIZE): File {
            return kotlinx.coroutines.runBlocking {
                ModelZipExtractor(bufferSize).extract(context, zipFile, prefixLower)
            }
        }
    }
}
