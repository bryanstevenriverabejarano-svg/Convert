package salve.work;

import android.content.Context;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.work.*;
import salve.core.MindRuntime;
import salve.core.GoalAutonomyRuntime;
import salve.core.SalveLLM;
import salve.core.mind.BackgroundMindGate;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** One explicitly requested, local memory-maintenance cycle. Legacy periodic work is not authorized. */
public final class DreamWorker extends Worker {
    private static final String TAG="Salve/DreamWorker";
    public static final String PERIODIC_NAME="salve_dream_nightly", ONE_TIME_NAME="salve_dream_now";
    private static final BackgroundGrantGate.Task TASK=BackgroundGrantGate.Task.DREAM;
    public DreamWorker(@NonNull Context context,@NonNull WorkerParameters params){super(context,params);}
    @NonNull @Override public Result doWork(){
        Context app=getApplicationContext();
        String token=getInputData().getString(BackgroundWorkAuthorization.TOKEN);
        if(isStopped() || !BackgroundWorkAuthorization.current(app,TASK,token))return Result.success();
        GoalAutonomyRuntime goals=GoalAutonomyRuntime.get(app);
        MindRuntime mind=MindRuntime.get(app);
        BooleanSupplier stop=()->isStopped() || Thread.currentThread().isInterrupted()
                || !BackgroundWorkAuthorization.current(app,TASK,token) || goals.hasActiveConversation();
        BackgroundMindGate.Lease lease=BackgroundMindGate.get().acquire(BackgroundMindGate.Task.DREAM,
                goals.hasActiveConversation(),mind.journal().isPaused(),SalveLLM.getInstance(app).isLoading());
        if(lease==null) return BackgroundWorkAuthorization.current(app,TASK,token) && getRunAttemptCount()<1 ? Result.retry():Result.success();
        try{
            if(!BackgroundWorkAuthorization.claim(app,TASK,token)||stop.getAsBoolean())return Result.success();
            String outcome=mind.dream(stop);
            if(!stop.getAsBoolean() && outcome!=null && outcome.startsWith("Sueño completado")){
                lease.complete();Log.i(TAG,"Ciclo solicitado completado");
            }else Log.i(TAG,"Ciclo interrumpido o resultado no confirmado");
            return Result.success();
        }catch(RuntimeException failure){
            Log.w(TAG,"Ciclo no completado");return Result.failure();
        }finally{BackgroundWorkAuthorization.finish(TASK,token);lease.close();}
    }
    public static void schedule(Context context){
        try{WorkManager.getInstance(context.getApplicationContext()).cancelUniqueWork(PERIODIC_NAME);}catch(RuntimeException ignored){}
    }
    public static boolean enqueueNow(Context context){
        Context app=context.getApplicationContext();String token=BackgroundWorkAuthorization.issue(app,TASK);
        if(token==null)return false;
        try{
            WorkManager.getInstance(app).enqueueUniqueWork(ONE_TIME_NAME,ExistingWorkPolicy.REPLACE,
                    new OneTimeWorkRequest.Builder(DreamWorker.class)
                    .setInputData(BackgroundWorkAuthorization.data(token))
                    .setInitialDelay(2,TimeUnit.SECONDS)
                    .setConstraints(new Constraints.Builder().setRequiresCharging(true).setRequiresBatteryNotLow(true).build()).build());
            return true;
        }catch(RuntimeException unavailable){BackgroundWorkAuthorization.finish(TASK,token);return false;}
    }
}
