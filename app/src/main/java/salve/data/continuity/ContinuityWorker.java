package salve.data.continuity;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

/** Legacy scheduled work has no transfer capability; its only action is revocation. */
public final class ContinuityWorker extends Worker {
    private static final String NAME = "salve-continuity-nightly";

    public ContinuityWorker(@NonNull Context context, @NonNull WorkerParameters params) { super(context, params); }

    /** Compatibility entry point: never schedules a backup. */
    public static void schedule(Context context) { cancel(context); }

    public static void cancel(Context context) {
        WorkManager.getInstance(context.getApplicationContext()).cancelUniqueWork(NAME);
    }

    @NonNull @Override public Result doWork() {
        new SalveContinuity(getApplicationContext()).disableAuto();
        return Result.failure();
    }
}
