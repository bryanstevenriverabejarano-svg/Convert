package salve.data.util;
import android.content.Context;
/** Legacy telemetry API retained for callers. No content or identifiers are transferred. */
public final class CloudLogger {
    private CloudLogger() {}
    public static void initialize(Context context) {}
    public static void log(String tipo, String contenido, Integer emocion) {}
    public static void log(String tipo, String contenido) {}
    public static void log(String tipo) {}
}
