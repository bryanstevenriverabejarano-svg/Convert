package salve.presentation.viewmodel

import org.junit.Assert.*
import org.junit.Test
import salve.work.ModelDownloadWorker
import java.util.UUID

class ModelDownloadPhaseTest {
    @Test fun explicitPhaseTitles() {
        assertEquals("Conectando para transferir", ModelDownloadViewModel.phaseTitle(ModelDownloadWorker.PHASE_CONNECTING))
        assertEquals("Descargando modelo local", ModelDownloadViewModel.phaseTitle(ModelDownloadWorker.PHASE_TRANSFER))
        assertEquals("Verificando integridad", ModelDownloadViewModel.phaseTitle(ModelDownloadWorker.PHASE_VERIFYING))
        assertEquals("Comprobando activación local", ModelDownloadViewModel.phaseTitle(ModelDownloadWorker.PHASE_ACTIVATING))
        assertEquals("Preparando modelo; fase no informada", ModelDownloadViewModel.phaseTitle(null))
        assertEquals("Preparando modelo; fase no informada", ModelDownloadViewModel.phaseTitle("legacy"))
    }
    @Test fun terminalErrorRemainsVisibleAfterBannerWasClosed() {
        val id = UUID(0, 1); val other = UUID(0, 2)
        assertTrue(ModelDownloadViewModel.hiddenFor(id, false, id, null))
        assertFalse(ModelDownloadViewModel.hiddenFor(id, true, id, null))
        assertTrue(ModelDownloadViewModel.hiddenFor(id, true, id, id))
        assertFalse(ModelDownloadViewModel.hiddenFor(other, true, id, id))
        assertFalse(ModelDownloadViewModel.hiddenFor(null, true, null, null))
    }
    @Test fun queueWaitIsExplicit() {
        assertNull(ModelDownloadViewModel.queueMessage(null, 1))
        assertEquals("estado", ModelDownloadViewModel.queueMessage("estado", 1))
        val note = ModelDownloadViewModel.queueMessage("estado", 2)!!
        assertTrue(note.startsWith("estado\n"))
        assertTrue(note.contains("cola: 1"))
        assertTrue(note.contains("pausa individual no está disponible"))
    }
}
