package salve.core;

import org.junit.Test;
import static org.junit.Assert.*;

public class NpuBackendDiagnosticTest {
    @Test public void unloadedNeverReportsCpuOrNpuActive() {
        assertEquals("sin modelo cargado y confirmado", NpuBackendDiagnostic.backend(false, false, false));
        assertEquals("sin modelo cargado y confirmado", NpuBackendDiagnostic.backend(false, false, true));
        assertTrue(NpuBackendDiagnostic.npu(false, true, true, false, false, true, false).contains("HTP no confirmado"));
    }

    @Test public void distinguishesGpuCpuAndUnknown() {
        assertEquals("CPU", NpuBackendDiagnostic.backend(true, false, false));
        assertEquals("OpenCL seleccionado por el motor", NpuBackendDiagnostic.backend(true, true, false));
        assertTrue(NpuBackendDiagnostic.backend(true, true, true).contains("sin confirmar"));
        assertTrue(NpuBackendDiagnostic.npu(true, true, true, false, true, true, false).contains("contradictorio"));
    }

    @Test public void preconditionsDoNotCertifyNpu() {
        assertTrue(NpuBackendDiagnostic.npu(true, false, true, false, false, true, false).contains("no admitida"));
        assertTrue(NpuBackendDiagnostic.npu(true, true, false, false, false, true, false).contains("no contiene"));
        assertTrue(NpuBackendDiagnostic.npu(true, true, true, true, false, true, false).contains("protección activada"));
        assertTrue(NpuBackendDiagnostic.npu(true, true, true, false, true, false, false).contains("no seleccionado"));
    }

    @Test public void headerDistinguishesSelectedBackendAndPendingResponse() {
        assertEquals("NPU Hexagon (respuesta pendiente)", NpuBackendDiagnostic.compact(false, true, true));
        assertEquals("NPU Hexagon (HTP seleccionado)", NpuBackendDiagnostic.compact(false, true, false));
        assertEquals("GPU OpenCL", NpuBackendDiagnostic.compact(true, false, false));
        assertEquals("CPU", NpuBackendDiagnostic.compact(false, false, false));
        assertEquals("motor sin confirmar", NpuBackendDiagnostic.compact(true, true, false));
    }

    @Test public void warmupIsNotGenerationOrMeasuredHardwarePerformance() {
        assertTrue(NpuBackendDiagnostic.npu(true, true, true, false, false, true, true).contains("primera respuesta pendiente"));
        assertTrue(NpuBackendDiagnostic.npu(true, true, true, false, false, true, false).contains("no acredita todas las capas"));
    }
}
