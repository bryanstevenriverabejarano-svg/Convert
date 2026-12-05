package salve.work;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

/** Compatibilidad con trabajos antiguos: nunca realiza conexiones ni ejecuta órdenes remotas. */
public class SatelliteWorker extends Worker {
    public static final String PERIODIC_NAME = "salve_satellite_serve";

    public SatelliteWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override public Result doWork() { return Result.success(); }

    /** No vuelve a programar el modo experimental, incluso si lo llama un código antiguo. */
    public static void schedule(Context context) { cancel(context); }

    public static void cancel(Context context) {
        WorkManager.getInstance(context.getApplicationContext()).cancelUniqueWork(PERIODIC_NAME);
    }
}
