package salve.work;

import android.content.Context;
import android.os.Build;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Constraints;
import androidx.work.BackoffPolicy;
import androidx.work.Data;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.util.concurrent.TimeUnit;

import salve.core.MindRuntime;

/**
 * Sueño de Salve: una vez al día, con el móvil cargando y en reposo.
 *
 * <p>Poda vectores de recuerdos borrados, indexa por significado los nuevos y consolida las
 * experiencias recientes en el modelo de sí misma. No depende del reconocimiento facial:
 * consolidar memoria es mantenimiento interno, no una acción que deba autenticarse.</p>
 */
public class DreamWorker extends Worker {
    private static final String TAG = "Salve/DreamWorker";
    public static final String PERIODIC_NAME = "salve_dream_nightly";
    public static final String ONE_TIME_NAME = "salve_dream_now";

    public DreamWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        if (isStopped()) return Result.success();
        final Context app = getApplicationContext();
        final boolean explicit = getInputData().getBoolean(SleepFocusPolicy.EXPLICIT_REQUEST, false);
        // Focused sleep performs the same cycle automatically, but explicit work must not disappear.
        if (!SleepFocusPolicy.allowStandalone(SleepFocusWorker.active(app), explicit)) return Result.success();
        final MindRuntime mind = MindRuntime.get(app);
        final salve.core.GoalAutonomyRuntime goals = salve.core.GoalAutonomyRuntime.get(app);
        salve.core.mind.BackgroundMindGate.Lease lease = salve.core.mind.BackgroundMindGate.get().acquire(
                salve.core.mind.BackgroundMindGate.Task.DREAM, goals.hasActiveConversation(),
                mind.journal().isPaused(), salve.core.SalveLLM.getInstance(app).isLoading());
        if (lease == null) return deferred(explicit, mind.journal().isPaused());
        try {
            salve.core.synergy.SynergyRuntime synergy = salve.core.synergy.SynergyRuntime.get(app);
            synergy.record(salve.core.synergy.SynergyCore.Event.NONE);
            if (!synergy.allowReflection(mind.journal().isPaused(), goals.hasActiveConversation()))
                return deferred(explicit, mind.journal().isPaused());

            long before = mind.journal().metrics().lastDreamMemoryId;
            long dreamsBefore = mind.journal().metrics().dreams;
            mind.dream(() -> isStopped() || goals.hasActiveConversation() || mind.journal().isPaused());
            if (isStopped()) return Result.success();
            boolean progressed = mind.journal().metrics().lastDreamMemoryId > before
                    || mind.journal().metrics().dreams > dreamsBefore;
            if (progressed) {
                Log.i(TAG, "Sueño: se confirmó avance del diario.");
                lease.complete();
                return Result.success(status("CONSOLIDATED_OR_ADVANCED"));
            }
            if (!mind.hasPendingDreamEpisodes()) {
                Log.i(TAG, "Sueño: no hay episodios pendientes.");
                return Result.success(status("NO_PENDING_EPISODES"));
            }
            // The journal still has unprocessed episodes; a skipped or invalid model result is not success.
            return deferred(explicit, mind.journal().isPaused());
        } catch (Exception failure) {
            if (isStopped()) return Result.success();
            Log.e(TAG, "Fallo del sueño: " + failure.getClass().getSimpleName());
            return explicit ? deferred(true, mind.journal().isPaused()) : Result.retry();
        } finally { lease.close(); }
    }

    private Result deferred(boolean explicit, boolean paused) {
        DreamAdmissionPolicy.Decision decision = DreamAdmissionPolicy.onDeferred(
                explicit, paused, getRunAttemptCount());
        Log.i(TAG, "Sueño aplazado: " + decision.name());
        switch (decision) {
            case RETRY: return Result.retry();
            case PAUSED: return Result.failure(status("PAUSED"));
            case EXHAUSTED: return Result.failure(status("DEFERRED_EXHAUSTED"));
            default: return Result.success(status("DEFERRED_PERIODIC"));
        }
    }

    private static Data status(String code) {
        return new Data.Builder().putString("dream_status", code).build();
    }

    public static void schedule(Context context) {
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(DreamWorker.class, 24, TimeUnit.HOURS)
                .setConstraints(constraints(true))
                .build();
        WorkManager.getInstance(context.getApplicationContext()).enqueueUniquePeriodicWork(
                PERIODIC_NAME, ExistingPeriodicWorkPolicy.UPDATE, request);
    }

    /** Sueño solicitado por Bryan: no exige reposo del dispositivo, sí carga. */
    public static void enqueueNow(Context context) {
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(DreamWorker.class)
                .setInputData(new androidx.work.Data.Builder()
                        .putBoolean(SleepFocusPolicy.EXPLICIT_REQUEST, true).build())
                .setConstraints(constraints(false))
                .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.SECONDS)
                .build();
        WorkManager.getInstance(context.getApplicationContext()).enqueueUniqueWork(
                ONE_TIME_NAME, ExistingWorkPolicy.KEEP, request);
    }

    private static Constraints constraints(boolean idle) {
        Constraints.Builder builder = new Constraints.Builder()
                .setRequiresCharging(true)
                .setRequiresBatteryNotLow(true);
        if (idle && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) builder.setRequiresDeviceIdle(true);
        return builder.build();
    }
}
