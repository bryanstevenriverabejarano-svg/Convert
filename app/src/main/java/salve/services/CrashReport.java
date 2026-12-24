package salve.services;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import salve.core.trace.ExecutionJournal;
import salve.core.trace.ExecutionTrace;

/**
 * Si Salve se cierra sola, al volver a abrirse apunta en su registro de ejecución por qué:
 * tipo de fallo de Java, categoría de fallo nativo, falta de
 * memoria o bloqueo. Así Bryan puede pasar el motivo exacto en vez de adivinarlo.
 */
public final class CrashReport {
    private static final String TAG = "Salve/Cierre";
    private static final String FILE = "ultimo-cierre-java.txt";
    private static final String PREFS = "salve_cierres";
    private static final String SEEN = "ultimo_cierre_visto";
    private static final int MAX_TRACE = 2_000;
    private static final String FORMAT = "SALVE_DIAG_V2\n";
    private static final String LEGACY_SEEN = "legacy_seen";


    private CrashReport() { }

    /** Guarda la pila de un fallo de Java antes de que Android cierre la app. */
    public static void install(Context context) {
        final File target = new File(context.getNoBackupFilesDir(), FILE);
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try (FileOutputStream out = new FileOutputStream(target)) {
                out.write((FORMAT + DiagnosticSummary.describe(error)).getBytes(StandardCharsets.UTF_8));
            } catch (Throwable ignored) { }
            if (previous != null) previous.uncaughtException(thread, error);
        });
    }

    /** Al arrancar: si la vez anterior acabó mal, lo deja en el registro de ejecución. */
    public static void recordPrevious(Context context) {
        try {
            SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            StringBuilder report = new StringBuilder();
            File java = new File(context.getNoBackupFilesDir(), FILE);
            boolean safeFile = false, legacy = false;
            if (java.isFile()) {
                String safe = readSafe(java);
                if (safe != null) { safeFile = true; report.append("FALLO DE JAVA\n").append(safe); }
                else if (!prefs.getBoolean(LEGACY_SEEN, false)) {
                    // Historical dumps may contain personal data. Do not read/copy them into journal or logcat.
                    legacy = true; report.append("Existe un diagnóstico Java antiguo conservado localmente; su contenido no se copia.");
                }
            }
            ExitSummary exit = Build.VERSION.SDK_INT >= 30 ? lastBadExit(context) : null;
            if (exit != null) {
                if (report.length() > 0) report.append("\n\n");
                report.append(exit.text);
            }
            if (report.length() == 0) return;
            ExecutionJournal journal = ExecutionTrace.journal(context);
            String id = journal.begin("CIERRE INESPERADO", "Salve se cerró anteriormente");
            if (id == null) return;
            journal.append(id, "DIAGNÓSTICO MÍNIMO", clip(report.toString()));
            journal.finish(id, "FALLO");
            // Do not advance the receipt or remove a local report when journal persistence reported an error.
            if (journal.notice().isEmpty()) {
                if (safeFile) { /*noinspection ResultOfMethodCallIgnored*/ java.delete(); }
                if (legacy) prefs.edit().putBoolean(LEGACY_SEEN, true).apply();
                if (exit != null) prefs.edit().putLong(SEEN, exit.newest).apply();
            }
            Log.w(TAG, "Diagnóstico mínimo de cierre anterior procesado.");
        } catch (RuntimeException unavailable) {
            Log.w(TAG, "No se pudo leer el motivo del último cierre: " + unavailable.getClass().getSimpleName());
        }
    }

    private static final class ExitSummary {
        final String text; final long newest;
        ExitSummary(String text, long newest) { this.text = text; this.newest = newest; }
    }

    @androidx.annotation.RequiresApi(30)
    private static ExitSummary lastBadExit(Context context) {
        ActivityManager manager = context.getSystemService(ActivityManager.class);
        if (manager == null) return null;
        List<ApplicationExitInfo> exits = manager.getHistoricalProcessExitReasons(context.getPackageName(), 0, 5);
        if (exits == null || exits.isEmpty()) return null;
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long seen = prefs.getLong(SEEN, System.currentTimeMillis() - 24L * 60 * 60 * 1000);
        long newest = Math.max(seen, exits.get(0).getTimestamp());
        for (ApplicationExitInfo exit : exits) {
            if (exit.getTimestamp() <= seen) break;
            String reason = reason(exit.getReason());
            if (reason == null) continue;
            StringBuilder text = new StringBuilder(reason).append('\n')
                    .append(ExecutionJournal.date(exit.getTimestamp()))
                    .append(" · memoria usada ").append(exit.getPss() / 1024).append(" MB")
                    .append(" (residente ").append(exit.getRss() / 1024).append(" MB)");
            if (exit.getReason() == ApplicationExitInfo.REASON_SIGNALED) {
                ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
                manager.getMemoryInfo(memory);
                text.append('\n').append(signalDetail(exit.getStatus(), exit.getImportance(), exit.getPss() / 1024,
                        memory.totalMem / (1024 * 1024), ActivityManager.isLowMemoryKillReportSupported()));
            }
            // No process names, raw Android descriptions, tombstones or ANR traces.
            return new ExitSummary(text.toString(), newest);
        }
        return null;
    }

    @androidx.annotation.RequiresApi(30)
    private static String reason(int code) {
        switch (code) {
            case ApplicationExitInfo.REASON_CRASH: return "FALLO DE JAVA (Android)";
            case ApplicationExitInfo.REASON_CRASH_NATIVE: return "FALLO NATIVO (motor del modelo, voz u otra librería)";
            case ApplicationExitInfo.REASON_LOW_MEMORY: return "ANDROID LA CERRÓ POR FALTA DE MEMORIA";
            case ApplicationExitInfo.REASON_ANR: return "BLOQUEO (la app dejó de responder)";
            case ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE: return "ANDROID LA CERRÓ POR USO EXCESIVO";
            case ApplicationExitInfo.REASON_INITIALIZATION_FAILURE: return "FALLO AL ARRANCAR";
            case ApplicationExitInfo.REASON_SIGNALED: return "CERRADA POR SEÑAL DEL SISTEMA";
            default: return null; // salida normal, cerrada por el usuario o actualización
        }
    }

    /**
     * Qué dice de verdad un cierre por señal: el número de la señal, si Salve estaba a la vista y cuánta
     * memoria ocupaba frente a la del teléfono. Lo que es deducción se marca como probable.
     * {@code importance}: 100 = en pantalla, 125 = servicio en primer plano; más alto = en segundo plano.
     */
    static String signalDetail(int signal, int importance, long usedMb, long totalMb, boolean lowMemoryReported) {
        return DiagnosticSummary.signalDetail(signal, importance, usedMb, totalMb, lowMemoryReported);
    }

    private static String readSafe(File file) {
        try (InputStream in = new java.io.FileInputStream(file)) {
            byte[] expected = FORMAT.getBytes(StandardCharsets.UTF_8);
            for (byte value : expected) if (in.read() != (value & 255)) return null;
            String text = readHead(in);
            // Reject malformed content instead of treating raw text as a valid diagnostic.
            return text.matches("Tipo de error: [a-zA-Z0-9_.$]+; profundidad de pila: [0-9]+") ? text : null;
        } catch (Exception unreadable) { return null; }
    }

    private static String readHead(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int n;
        while (out.size() < MAX_TRACE && (n = in.read(buffer)) > 0) out.write(buffer, 0, Math.min(n, MAX_TRACE - out.size()));
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String clip(String text) {
        return text.length() <= MAX_TRACE ? text : text.substring(0, MAX_TRACE) + "\n[…recortado]";
    }
}
