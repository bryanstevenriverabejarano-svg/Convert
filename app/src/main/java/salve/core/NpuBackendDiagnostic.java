package salve.core;

/** Describes the reported backend conservatively; never admits or retries a model. */
final class NpuBackendDiagnostic {
    private NpuBackendDiagnostic() { }

    static String compact(boolean gpu, boolean npu, boolean firstResponsePending) {
        if (gpu && npu) return "motor sin confirmar";
        if (npu) return firstResponsePending ? "NPU Hexagon (respuesta pendiente)" : "NPU Hexagon (HTP seleccionado)";
        if (gpu) return "GPU OpenCL";
        return "CPU";
    }

    static String backend(boolean loaded, boolean gpu, boolean npu) {
        if (!loaded) return "sin modelo cargado y confirmado";
        if (gpu && npu) return "estado contradictorio, sin confirmar";
        if (npu) return "HTP seleccionado por el motor";
        if (gpu) return "OpenCL seleccionado por el motor";
        return "CPU";
    }

    static String npu(boolean loaded, boolean eligible, boolean packaged, boolean disabled,
                      boolean gpu, boolean npu, boolean firstResponsePending) {
        if (!eligible) return "combinación de SoC y formato no admitida; HTP no confirmado";
        if (!packaged) return "la APK no contiene el binario DSP requerido; HTP no confirmado";
        if (disabled) return "protección activada tras fallo anterior; HTP no confirmado";
        if (!loaded) return "sin modelo cargado y confirmado; HTP no confirmado";
        if (gpu && npu) return "estado contradictorio; HTP no confirmado";
        if (!npu) return "HTP no seleccionado por el motor actual";
        if (firstResponsePending) return "HTP seleccionado tras carga y calentamiento; primera respuesta pendiente";
        return "HTP seleccionado; no acredita todas las capas ni un rendimiento físico medido";
    }
}
