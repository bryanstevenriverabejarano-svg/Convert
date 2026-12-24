package salve.work;

import android.content.Context;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.work.*;
import salve.core.GoalAutonomyRuntime;
import salve.core.MindRuntime;
import salve.core.SalveLLM;
import salve.core.mind.BackgroundMindGate;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** Bounded local practice only after a fresh explicit request. No automatic self-practice scheduling. */
public final class PlayWorker extends Worker {
    private static final String TAG="Salve/Play";
    private static final String PERIODIC="salve_play", NOW="salve_play_now", IDLE="salve_play_idle";
    private static final BackgroundGrantGate.Task TASK=BackgroundGrantGate.Task.PLAY;
    public PlayWorker(@NonNull Context context,@NonNull WorkerParameters params){super(context,params);}
    @NonNull @Override public Result doWork(){
        Context app=getApplicationContext();String token=getInputData().getString(BackgroundWorkAuthorization.TOKEN);
        if(isStopped()||!BackgroundWorkAuthorization.current(app,TASK,token))return Result.success();
        MindRuntime mind=MindRuntime.get(app);GoalAutonomyRuntime goals=GoalAutonomyRuntime.get(app);
        BooleanSupplier stop=()->isStopped()||Thread.currentThread().isInterrupted()||goals.hasActiveConversation()
                ||!BackgroundWorkAuthorization.current(app,TASK,token);
        BackgroundMindGate.Lease lease=BackgroundMindGate.get().acquire(BackgroundMindGate.Task.PLAY,
                goals.hasActiveConversation(),mind.journal().isPaused(),SalveLLM.getInstance(app).isLoading());
        if(lease==null)return BackgroundWorkAuthorization.current(app,TASK,token)&&getRunAttemptCount()<1?Result.retry():Result.success();
        try{
            if(!BackgroundWorkAuthorization.claim(app,TASK,token)||stop.getAsBoolean())return Result.success();
            String outcome=mind.play(stop,Math.max(1,Math.min(6,getInputData().getInt("rounds",4))));
            if(!stop.getAsBoolean() && outcome!=null && outcome.startsWith("Jugué ")&&!outcome.contains("no pude guardar")){
                lease.complete();Log.i(TAG,"Práctica solicitada completada");
            }else Log.i(TAG,"Práctica interrumpida o no confirmada");
            return Result.success();
        }catch(RuntimeException failed){Log.w(TAG,"Práctica no completada");return Result.failure();}
        finally{BackgroundWorkAuthorization.finish(TASK,token);lease.close();}
    }
    private static void cancel(Context context,String name){try{WorkManager.getInstance(context.getApplicationContext()).cancelUniqueWork(name);}catch(RuntimeException ignored){}}
    public static void schedule(Context context){cancel(context,PERIODIC);}
    public static void enqueueWhenIdle(Context context){cancel(context,IDLE);}
    public static boolean enqueueNow(Context context){
        Context app=context.getApplicationContext();String token=BackgroundWorkAuthorization.issue(app,TASK);
        if(token==null)return false;
        try{
            WorkManager.getInstance(app).enqueueUniqueWork(NOW,ExistingWorkPolicy.REPLACE,
                    new OneTimeWorkRequest.Builder(PlayWorker.class).setInputData(BackgroundWorkAuthorization.data(token))
                    .setInitialDelay(2,TimeUnit.SECONDS)
                    .setConstraints(new Constraints.Builder().setRequiresBatteryNotLow(true).build()).build());
            return true;
        }catch(RuntimeException unavailable){BackgroundWorkAuthorization.finish(TASK,token);return false;}
    }
}
