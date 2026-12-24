package salve.data.sync;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Constraints;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

/**
 * SyncWorker
 *
 * Worker que fuerza un flush de eventos pendientes cuando haya conexión a Internet.
 * Usa WorkManager con constraints de red.
 */
public class SyncWorker extends Worker {

    private static final String TAG = "SyncWorker";
    private static final String UNIQUE_NAME = "salve_sync_flush";

    public SyncWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        try {
            if (!CloudSyncManager.isEnabled(getApplicationContext()) || !CloudSyncManager.isPCloudConfigured(getApplicationContext()))
                return Result.success();
            android.content.SharedPreferences prefs = getApplicationContext()
                    .getSharedPreferences(CloudAutoSync.PREFS, Context.MODE_PRIVATE);
            prefs.edit().putLong("worker_run_at", System.currentTimeMillis()).apply();
            CloudSyncManager.indexLocalJournal(getApplicationContext());
            // Recover history before a slow upload queue consumes the whole worker window.
            CloudSyncManager.RestoreBatch restored = CloudSyncManager.restoreMemoryBatch(getApplicationContext(), 200);
            CloudAutoSync.noteRestored(getApplicationContext(), restored.restored);
            if (restored.retry || restored.more || !CloudSyncManager.memoryRestoreComplete(getApplicationContext())) {
                // Journal paths are immutable/content-addressed; backup new local events without replacing remote snapshots.
                CloudSyncManager.flush(getApplicationContext(), 10);
                if (restored.retry) return Result.retry();
                if (restored.more) enqueueNextBatch(getApplicationContext());
                return Result.success();
            }
            CloudSyncManager.syncKnowledge(getApplicationContext());
            boolean memoriesPending = CloudSyncManager.enqueueExistingMemories(getApplicationContext());
            CloudSyncManager.enqueueExistingProfiles(getApplicationContext());
            CloudSyncManager.enqueueArchivedPhotos(getApplicationContext());
            CloudSyncManager.restoreMind(getApplicationContext(), false);
            int enviados = CloudSyncManager.flush(getApplicationContext(), 10);
            CloudSyncManager.uploadMind(getApplicationContext());
            Log.d(TAG, "Flush completado. Enviados=" + enviados);
            boolean outboxPending = CloudSyncManager.hasPending(getApplicationContext());
            prefs.edit().putLong("worker_done_at", System.currentTimeMillis()).apply();
            // Backoff is for network failures. Successful history pages continue immediately,
            // otherwise thousands of old memories would take days as retry delays grow.
            if (restored.retry || (outboxPending && enviados == 0)) return Result.retry();
            if (restored.more || outboxPending || memoriesPending) enqueueNextBatch(getApplicationContext());
            return Result.success();
        } catch (Exception e) {
            Log.e(TAG, "Error durante flush", e);
            return Result.retry();
        }
    }

    private static void enqueueNextBatch(Context context) {
        if (!CloudSyncManager.isEnabled(context)) return;
        Constraints constraints = new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build();
        WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE,
                new OneTimeWorkRequest.Builder(SyncWorker.class).setConstraints(constraints).build());
    }

    /** Sustituye un trabajo pendiente (quizá en espera por reintentos) por uno inmediato. */
    public static void restartNow(Context ctx) {
        Constraints constraints = new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build();
        WorkManager.getInstance(ctx).enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.REPLACE,
                new OneTimeWorkRequest.Builder(SyncWorker.class).setConstraints(constraints).build());
    }

    /**
     * Programa un flush cuando haya Internet disponible.
     * Usa enqueueUniqueWork para evitar trabajos duplicados.
     */
    public static void enqueueWhenOnline(Context ctx) {
        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();

        OneTimeWorkRequest req = new OneTimeWorkRequest.Builder(SyncWorker.class)
                .setConstraints(constraints)
                .build();

        WorkManager.getInstance(ctx).enqueueUniqueWork(
                UNIQUE_NAME,
                ExistingWorkPolicy.KEEP, // mantiene el flush si ya está programado
                req
        );
    }
}
