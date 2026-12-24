package salve.services;

/** Private diagnostics: no exception message, thread name, filenames, stack contents or user text. */
public final class DiagnosticSummary {
    private DiagnosticSummary() {}
    public static String describe(Throwable error) {
        if (error == null) return "Tipo de error desconocido";
        // Java class names are not exception content. Do not copy stack frames or nested messages.
        return "Tipo de error: " + error.getClass().getName() + "; profundidad de pila: " + error.getStackTrace().length;
    }
    public static String signalDetail(int signal, int importance, long usedMb, long totalMb, boolean lowMemoryReported) {
        String name = signal == 9 ? "SIGKILL: terminación por señal; causa raíz no establecida"
                : signal == 6 ? "SIGABRT: señal de aborto"
                : signal == 11 ? "SIGSEGV: señal de acceso inválido a memoria"
                : signal == 15 ? "SIGTERM: solicitud de terminación" : "señal poco habitual";
        String where = importance <= 100 ? "estaba en pantalla" : importance <= 125 ? "tenía un servicio en primer plano"
                : "estaba en segundo plano";
        StringBuilder out = new StringBuilder("Señal ").append(signal).append(" (").append(name).append("); Salve ")
                .append(where).append(". Ocupaba ").append(usedMb).append(" MB de ").append(totalMb).append(" MB del teléfono");
        if (totalMb > 0) out.append(" (").append(Math.round(usedMb * 100.0 / totalMb)).append(" %)");
        out.append('.');
        if (signal == 9) out.append(" La proporción de RAM por sí sola no prueba falta de memoria ni descarta un fallo de software. ")
                .append(lowMemoryReported ? "El dispositivo puede informar cierres por falta de memoria." : "El dispositivo puede no distinguir ese caso.");
        return out.toString();
    }
}
