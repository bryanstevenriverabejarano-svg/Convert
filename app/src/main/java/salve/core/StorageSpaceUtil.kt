package salve.core

import android.os.StatFs
import java.io.File

/**
 * Estimación para ZIP sin manifiesto y comprobación del tamaño declarado para importación.
 * -1 representa espacio desconocido; no debe interpretarse como capacidad ilimitada.
 */
object StorageSpaceUtil {
    data class SpaceRequirement(
        val zipSizeBytes: Long,
        val estimatedExtractBytes: Long,
        val marginBytes: Long,
        val requiredBytes: Long,
        val availableBytes: Long
    ) {
        val enough: Boolean get() = StorageSpacePolicy.enough(availableBytes, requiredBytes)
    }

    fun calculateRequirement(zipSizeBytes: Long, targetDir: File): SpaceRequirement {
        val estimated = StorageSpacePolicy.estimateExtractBytes(zipSizeBytes)
        val margin = StorageSpacePolicy.margin(estimated)
        val required = StorageSpacePolicy.required(estimated, margin)
        return SpaceRequirement(zipSizeBytes, estimated, margin, required, getAvailableBytes(targetDir))
    }

    fun hasEnoughSpace(zipSizeBytes: Long, targetDir: File): Boolean = try {
        calculateRequirement(zipSizeBytes, targetDir).enough
    } catch (e: IllegalArgumentException) {
        false
    }

    fun requireImportSpace(uncompressedBytes: Long, parent: File) {
        val required = StorageSpacePolicy.importRequired(uncompressedBytes)
        val available = getAvailableBytes(parent)
        check(available >= 0) { "No se pudo determinar el espacio libre. No se inició la extracción." }
        check(StorageSpacePolicy.enough(available, required)) { "Espacio insuficiente para el tamaño descomprimido." }
    }

    private fun getAvailableBytes(path: File): Long {
        return try {
            if (!path.isDirectory) return -1
            val stat = StatFs(path.absolutePath)
            StorageSpacePolicy.available(stat.availableBlocksLong, stat.blockSizeLong)
        } catch (e: RuntimeException) {
            -1
        }
    }
}
