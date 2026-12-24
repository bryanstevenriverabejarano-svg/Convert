package salve.work;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.work.*;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import salve.avatar.AvatarState;
import salve.core.GoalAutonomyRuntime;
import salve.core.MindRuntime;
import salve.core.SalveLLM;
import salve.core.mind.BackgroundMindGate;
import salve.core.trace.ExecutionJournal;
import salve.core.trace.ExecutionTrace;
import salve.core.evaluation.SleepImprovementRuntime;
import salve.core.evaluation.NightPracticePolicy;

/** One authorized local maintenance cycle. Visual sleep is not permission for self-modification or new tasks. */
public final class SleepFocusWorker extends Worker {
    private static final String TAG="Salve/SleepFocus", PREFS="salve_sleep_focus", ENABLED="enabled",
            GRANT="grant_v2", PERIODIC="salve_sleep_focus_periodic", ONCE="salve_sleep_focus_once";
    private static final BackgroundGrantGate.Task TASK=BackgroundGrantGate.Task.FOCUSED_SLEEP;
    public SleepFocusWorker(@NonNull Context context,@NonNull WorkerParameters params){super(context,params);}
    static boolean visualSleepActive(Context context){
        String avatar=context.getApplicationContext().getSharedPreferences("salve_avatar",Context.MODE_PRIVATE).getString("state",null);
        return SleepFocusPolicy.active(true,AvatarState.decode(avatar));
    }
    public static boolean requestActive(Context context){
        Context app=context.getApplicationContext();
        SharedPreferences prefs=app.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
        return prefs.getBoolean(ENABLED,false) && visualSleepActive(app)
                && BackgroundWorkAuthorization.identityCurrent(app,TASK,prefs.getString(GRANT,null));
    }
    static boolean active(Context context){return requestActive(context);}
    private static boolean current(Context app,String token){
        SharedPreferences prefs=app.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
        return token!=null && token.equals(prefs.getString(GRANT,null)) && prefs.getBoolean(ENABLED,false)
                && visualSleepActive(app) && BackgroundWorkAuthorization.current(app,TASK,token);
    }
    @NonNull @Override public Result doWork(){
        Context app=getApplicationContext();String token=getInputData().getString(BackgroundWorkAuthorization.TOKEN);
        if(isStopped()||!current(app,token))return Result.success();
        MindRuntime mind=MindRuntime.get(app);GoalAutonomyRuntime goals=GoalAutonomyRuntime.get(app);
        BooleanSupplier stop=()->isStopped()||Thread.currentThread().isInterrupted()||goals.hasActiveConversation()||!current(app,token);
        BackgroundMindGate.Lease lease=BackgroundMindGate.get().acquire(BackgroundMindGate.Task.DREAM,
                goals.hasActiveConversation(),mind.journal().isPaused(),SalveLLM.getInstance(app).isLoading());
        if(lease==null)return current(app,token)&&getRunAttemptCount()<1?Result.retry():Result.success();
        ExecutionJournal journal=null;String trace=null;String verdict="INTERRUMPIDO";
        try{
            if(!BackgroundWorkAuthorization.claim(app,TASK,token)||stop.getAsBoolean())return Result.success();
            journal=ExecutionTrace.journal(app);trace=journal.begin("Sueño solicitado","Mantenimiento local único");
            String outcome=mind.dream(stop);
            if(stop.getAsBoolean())return Result.success();
            boolean completed=outcome!=null && outcome.startsWith("Sueño completado");
            // Do not invoke independent practice, self-exam, evolution, code review, or transfer trials.
            boolean saved=SleepImprovementRuntime.record(app,mind,NightPracticePolicy.observed(null,0),stop);
            if(stop.getAsBoolean())return Result.success();
            journal.append(trace,"RESULTADO",completed?"Mantenimiento local completado; no se ejecutaron ensayos de habilidades.":"Mantenimiento incompleto o sin resultado confirmado.");
            journal.append(trace,"INFORME",saved?"Resumen local guardado; no acredita aprendizaje.":"No se confirmó el guardado del resumen.");
            if(completed && saved){lease.complete();verdict="COMPLETADO";}else verdict="PARCIAL";
            return Result.success();
        }catch(RuntimeException failed){
            verdict=stop.getAsBoolean()?"INTERRUMPIDO":"FALLO";Log.w(TAG,"Ciclo solicitado no completado");
            return Result.failure();
        }finally{
            lease.close();if(journal!=null&&trace!=null)journal.finish(trace,verdict);
            BackgroundWorkAuthorization.finish(TASK,token);
            clearIfCurrent(app,token);
        }
    }
    private static synchronized void clearIfCurrent(Context app,String token){
        SharedPreferences prefs=app.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
        if(token!=null && token.equals(prefs.getString(GRANT,null)))
            prefs.edit().remove(GRANT).putBoolean(ENABLED,false).commit();
    }
    public static void start(Context context){start(context,false);}
    public static synchronized void start(Context context,boolean automatic){
        Context app=context.getApplicationContext();
        if(automatic)return; // visual idle sleep never authorizes cognitive work
        AutoSleepWorker.forgetAuto(app);
        if(!visualSleepActive(app))return;
        String token=BackgroundWorkAuthorization.issue(app,TASK);
        if(token==null)return;
        SharedPreferences prefs=app.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
        if(!prefs.edit().putString(GRANT,token).putBoolean(ENABLED,true).commit()){
            BackgroundWorkAuthorization.finish(TASK,token);return;
        }
        try{
            WorkManager work=WorkManager.getInstance(app);work.cancelUniqueWork(PERIODIC);
            work.enqueueUniqueWork(ONCE,ExistingWorkPolicy.REPLACE,new OneTimeWorkRequest.Builder(SleepFocusWorker.class)
                    .setInputData(BackgroundWorkAuthorization.data(token)).setInitialDelay(2,TimeUnit.SECONDS)
                    .setConstraints(new Constraints.Builder().setRequiresCharging(true).setRequiresBatteryNotLow(true).build()).build());
        }catch(RuntimeException failed){BackgroundWorkAuthorization.finish(TASK,token);clearIfCurrent(app,token);}
    }
    public static synchronized void stop(Context context){
        Context app=context.getApplicationContext();
        BackgroundWorkAuthorization.revoke(TASK);
        app.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putBoolean(ENABLED,false).remove(GRANT).commit();
        try{WorkManager work=WorkManager.getInstance(app);work.cancelUniqueWork(ONCE);work.cancelUniqueWork(PERIODIC);}
        catch(RuntimeException ignored){/* grant already revoked */}
        CodeReviewWorker.cancel(app);
    }
}
