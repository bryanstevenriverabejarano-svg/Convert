package salve.work;
import android.content.Context;
import androidx.annotation.NonNull;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

/** Legacy autonomous search jobs are inert. Search a named public topic through the explicit chat route instead. */
public final class CuriosityWorker extends Worker {
    private static final String PERIODIC="salve_curiosity", NOW="salve_curiosity_now", IDLE="salve_curiosity_idle";
    public CuriosityWorker(@NonNull Context context,@NonNull WorkerParameters params){super(context,params);}
    @NonNull @Override public Result doWork(){return Result.success();}
    private static void cancelLegacy(Context context){
        try {
            WorkManager work=WorkManager.getInstance(context.getApplicationContext());
            for(String name:new String[]{PERIODIC,NOW,IDLE})work.cancelUniqueWork(name);
        }catch(RuntimeException ignored){/* no job is allowed to perform a search */}
    }
    public static void schedule(Context context){cancelLegacy(context);}
    public static void enqueueWhenIdle(Context context){cancelLegacy(context);}
    /** A request without an explicit public topic is insufficient to transmit a query derived from memories. */
    public static boolean enqueueNow(Context context){cancelLegacy(context);return false;}
}
