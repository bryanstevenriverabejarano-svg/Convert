package salve.services;

/** Private diagnostics: no exception message, thread name, filenames, stack contents or user text. */
public final class DiagnosticSummary {
    private DiagnosticSummary() {}
    public static String describe(Throwable error) {
        if (error == null) return "Tipo de error desconocido";
        // Java class names are not exception content. Do not copy stack frames or nested messages.
        return "Tipo de error: " + error.getClass().getName() + "; profundidad de pila: " + error.getStackTrace().length;
    }
    static String readStored(java.io.File file) {
        if(file==null || !java.nio.file.Files.isRegularFile(file.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) return null;
        try(java.io.InputStream in=java.nio.file.Files.newInputStream(file.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            byte[] expected="SALVE_DIAG_V2\n".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            for(byte value:expected) if(in.read()!=(value&255))return null;
            java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
            for(int count=0;count<=2000;count++) {
                int v=in.read();
                if(v<0) {
                    String text=new String(out.toByteArray(),java.nio.charset.StandardCharsets.UTF_8);
                    return text.matches("Tipo de error: [a-zA-Z0-9_.$]+; profundidad de pila: [0-9]+")?text:null;
                }
                if(count==2000)return null;
                out.write(v);
            }
        } catch(java.io.IOException | RuntimeException unreadable) { return null; }
        return null;
    }
    public static String signalDetail(int signal, int importance, long usedMb, long totalMb, boolean lowMemoryReported) {
        String name = signal == 9 ? "SIGKILL: terminación por señal; causa raíz no establecida"
                : signal == 6 ? "SIGABRT: señal de aborto"
                : signal == 11 ? "SIGSEGV: señal de acceso inválido a memoria"
                : signal == 15 ? "SIGTERM: solicitud de terminación" : "señal poco habitual";
        String where = importance <= 0 ? "tenía estado de visibilidad desconocido" : importance <= 100 ? "estaba en pantalla" : importance <= 125 ? "tenía un servicio en primer plano"
                : "estaba en segundo plano";
        StringBuilder out = new StringBuilder("Señal ").append(signal).append(" (").append(name).append("); Salve ")
                .append(where);
        if(usedMb>=0 && totalMb>0 && usedMb<=totalMb) {
            out.append(". Ocupaba ").append(usedMb).append(" MB de ").append(totalMb).append(" MB del teléfono");
            out.append(" (").append(Math.round(usedMb * 100.0 / totalMb)).append(" %)");
        } else out.append(". Datos de memoria incompletos o incoherentes");
        out.append('.');
        if (signal == 9) out.append(" La proporción de RAM por sí sola no prueba falta de memoria ni descarta un fallo de software. ")
                .append(lowMemoryReported ? "El dispositivo puede informar cierres por falta de memoria." : "El dispositivo puede no distinguir ese caso.");
        return out.toString();
    }
}
