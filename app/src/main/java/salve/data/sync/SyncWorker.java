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
        Context ctx = getApplicationContext();
        String grant = getInputData().getString("grant_id");
        if (grant == null || !grant.equals(CloudSyncManager.currentGrantId(ctx)) || isStopped()) return Result.success();
        try {
            int sent = CloudSyncManager.flush(ctx, 10);
            if (isStopped() || !grant.equals(CloudSyncManager.currentGrantId(ctx))) return Result.success();
            boolean pending = CloudSyncManager.hasPending(ctx);
            if (pending && sent > 0) schedule(ctx, grant, ExistingWorkPolicy.APPEND_OR_REPLACE);
            return pending && sent == 0 && getRunAttemptCount() < 4 ? Result.retry() : Result.success();
        } catch (RuntimeException unavailable) {
            return !isStopped() && grant.equals(CloudSyncManager.currentGrantId(ctx))
                    && getRunAttemptCount() < 4 ? Result.retry() : Result.success();
        }
    }
    private static void schedule(Context ctx, String grant, ExistingWorkPolicy policy) {
        if (grant == null || grant.isEmpty() || !grant.equals(CloudSyncManager.currentGrantId(ctx))) return;
        Constraints constraints = new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build();
        WorkManager.getInstance(ctx).enqueueUniqueWork(UNIQUE_NAME, policy,
                new OneTimeWorkRequest.Builder(SyncWorker.class).setConstraints(constraints)
                        .setInputData(new androidx.work.Data.Builder().putString("grant_id", grant).build()).build());
    }
    public static void restartNow(Context ctx) { schedule(ctx, CloudSyncManager.currentGrantId(ctx), ExistingWorkPolicy.REPLACE); }
    public static void enqueueWhenOnline(Context ctx) { schedule(ctx, CloudSyncManager.currentGrantId(ctx), ExistingWorkPolicy.KEEP); }
    public static void cancel(Context ctx) { WorkManager.getInstance(ctx).cancelUniqueWork(UNIQUE_NAME); }
}
