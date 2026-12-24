package salve.data.continuity;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Map;
import java.util.function.BooleanSupplier;
import salve.core.compute.ComputeNode;
import salve.core.continuity.MemorySnapshot;

/**
 * Compatibility boundary for legacy whole-agent backups. These operations are disabled:
 * they mix the owner's records with agent state and permissions. Existing files are left untouched.
 * Only removal of obsolete automatic-copy credentials is permitted here.
 */
public final class SalveContinuity {
    private static final String TAG = "Salve/Continuity";
    static final String PREFS = "salve_continuity", READY = "READY";
    static final String REVOCATION_PENDING = "revocation_pending";
    public static final String UNAVAILABLE =
            "La copia y restauración integral están deshabilitadas por seguridad. No se moverán ni sobrescribirán datos.";
    private final Context app;

    public SalveContinuity(Context context) { app = context.getApplicationContext(); }

    public static boolean supported() { return false; }
    public Map<String, byte[]> collect() { throw unavailable(); }
    Map<String, byte[]> collectUnchecked() { throw unavailable(); }

    public static final class Result {
        public final long bytes;
        public final int files;
        public final long at;
        Result(long bytes, int files, long at) { this.bytes = bytes; this.files = files; this.at = at; }
    }

    public Result backup(ComputeNode guardian, char[] passphrase, BooleanSupplier stopped) {
        clear(passphrase); throw unavailable();
    }

    Result backupInBackground(ComputeNode guardian, char[] passphrase, BooleanSupplier stopped,
                              boolean conversing, boolean mindPaused, boolean modelLoading) {
        clear(passphrase); throw unavailable();
    }

    public MemorySnapshot.Contents stageRestore(ComputeNode guardian, char[] passphrase, BooleanSupplier stopped) {
        clear(passphrase); throw unavailable();
    }

    static void stage(Context app, MemorySnapshot.Contents contents) throws IOException {
        throw new IOException(UNAVAILABLE);
    }

    /** A legacy marker is informational only; it is never read, applied, moved or erased. */
    public static boolean pending(Context context) {
        return new File(context.getNoBackupFilesDir(), "continuity/pending/" + READY).isFile();
    }

    /** Called at process start. Never changes the live database or any legacy backup. */
    public static void applyPending(Context context) {
        new SalveContinuity(context).revokeLocal();
    }

    public void enableAuto(ComputeNode guardian, char[] passphrase) {
        clear(passphrase); throw unavailable();
    }

    /** Disable regardless of cleanup success. False means credential cleanup could not be verified. */
    public boolean disableAuto() {
        boolean complete = ContinuityRevocation.attempt(
                this::revokeLocal,
                () -> { ContinuityWorker.cancel(app); return true; });
        if (!complete) recordPending(true);
        return complete;
    }

    private boolean revokeLocal() {
        boolean complete = ContinuityRevocation.attempt(
                () -> prefs().edit().putBoolean("auto", false)
                        .remove("node").remove("node_name").commit(),
                () -> new ContinuitySecret(app).forget());
        boolean noted = recordPending(!complete);
        if (!complete || !noted) Log.w(TAG, "Limpieza de credencial antigua no confirmada");
        return complete && noted;
    }

    private boolean recordPending(boolean pending) {
        try {
            return prefs().edit().putBoolean(REVOCATION_PENDING, pending).commit();
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    public SharedPreferences prefs() { return app.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    public String describe() {
        String message = UNAVAILABLE + " Los archivos existentes se conservan.";
        if (pending(app)) message += " Hay una restauración antigua pendiente que no se aplicará.";
        if (prefs().getBoolean(REVOCATION_PENDING, false))
            message += " La retirada de la credencial antigua no está confirmada; puedes volver a solicitarla.";
        return message;
    }

    private static IllegalStateException unavailable() { return new IllegalStateException(UNAVAILABLE); }
    private static void clear(char[] chars) { if (chars != null) Arrays.fill(chars, '\0'); }
}
