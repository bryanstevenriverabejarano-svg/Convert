package salve.work;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import androidx.annotation.NonNull;
import androidx.work.*;
import java.util.concurrent.TimeUnit;
import salve.avatar.AvatarStore;

/** Optional visual sleep only. No cognitive job is scheduled from an idle sampler. */
public final class AutoSleepWorker extends Worker {
    private static final String NAME="salve_auto_sleep_sampler";
    static final String PREFS="salve_auto_sleep";
    private static final String ENABLED="visual_only_opt_in_v2", LAST_USE="last_use_elapsed_v2", BOOT="last_boot_v2",
            AUTO="auto_sleeping", AUTO_BED="auto_bed";
    public AutoSleepWorker(@NonNull Context context,@NonNull WorkerParameters params){super(context,params);}
    public static void schedule(Context context){
        Context app=context.getApplicationContext();
        WorkManager w=WorkManager.getInstance(app);
        if(!app.getSharedPreferences(PREFS,Context.MODE_PRIVATE).getBoolean(ENABLED,false)){
            w.cancelUniqueWork(NAME);return;
        }
        w.enqueueUniquePeriodicWork(NAME,ExistingPeriodicWorkPolicy.KEEP,
                new PeriodicWorkRequest.Builder(AutoSleepWorker.class,15,TimeUnit.MINUTES).build());
    }
    public static boolean setVisualOnlyEnabled(Context context,boolean enabled){
        Context app=context.getApplicationContext();
        salve.core.identity.IdentityManager identity=salve.core.identity.IdentityManager.get(app);
        if(enabled && (identity.session().state()!=salve.core.identity.SessionIdentity.State.VERIFIED_CREATOR || !identity.privateAccess()))return false;
        SharedPreferences prefs=app.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
        if(!prefs.edit().putBoolean(ENABLED,enabled).commit())return false;
        if(enabled)touch(app);
        else if(prefs.getBoolean(AUTO,false)){
            boolean bed=prefs.getBoolean(AUTO_BED,false);
            if(SleepFocusWorker.visualSleepActive(app))AvatarStore.get(app).change(s->{if(bed)s.removeBed();else s.wake();});
            forgetAuto(app);
        }
        try{schedule(app);}catch(RuntimeException unavailable){
            if(enabled)prefs.edit().putBoolean(ENABLED,false).commit();
            return !enabled;
        }
        return true;
    }
    private static long boot(Context app){
        try{return android.provider.Settings.Global.getInt(app.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT);}
        catch(Exception unknown){return -1L;}
    }
    public static void touch(Context context){
        Context app=context.getApplicationContext();
        app.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putLong(LAST_USE,SystemClock.elapsedRealtime())
                .putLong(BOOT,boot(app)).apply();
    }
    static void forgetAuto(Context context){
        context.getApplicationContext().getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit()
                .putBoolean(AUTO,false).putBoolean(AUTO_BED,false).apply();
    }
    private static boolean interactive(Context app){
        PowerManager manager=app.getSystemService(PowerManager.class);return manager==null||manager.isInteractive();
    }
    private static boolean charging(Context app){
        BatteryManager manager=app.getSystemService(BatteryManager.class);return manager!=null&&manager.isCharging();
    }
    private static long lastUse(Context app,SharedPreferences prefs,long now,long boot){
        return boot<0||prefs.getLong(BOOT,-2L)!=boot?now:prefs.getLong(LAST_USE,now);
    }
    @NonNull @Override public Result doWork(){
        Context app=getApplicationContext();SharedPreferences prefs=app.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
        long now=SystemClock.elapsedRealtime(), boot=boot(app), last=lastUse(app,prefs,now,boot);
        boolean active=SleepFocusWorker.visualSleepActive(app), auto=prefs.getBoolean(AUTO,false);
        if(auto&&!active){forgetAuto(app);auto=false;}
        AutoSleepPolicy.Action action=AutoSleepPolicy.decide(prefs.getBoolean(ENABLED,false),interactive(app),charging(app),now,last,active,auto);
        prefs.edit().putLong(LAST_USE,AutoSleepPolicy.nextLastUse(interactive(app),now,last)).putLong(BOOT,boot).apply();
        if(action!=AutoSleepPolicy.Action.NONE && !isStopped())new Handler(Looper.getMainLooper()).post(()->{
            // The callback can be older than a manual wake or foreground interaction. Re-read all state.
            if(isStopped())return;
            long actualNow=SystemClock.elapsedRealtime(), actualBoot=boot(app);
            AutoSleepPolicy.Action fresh=AutoSleepPolicy.decide(prefs.getBoolean(ENABLED,false),interactive(app),charging(app),
                    actualNow,lastUse(app,prefs,actualNow,actualBoot),SleepFocusWorker.visualSleepActive(app),prefs.getBoolean(AUTO,false));
            if(fresh!=action)return;
            AvatarStore store=AvatarStore.get(app);
            if(fresh==AutoSleepPolicy.Action.SLEEP){
                boolean hadBed=store.state().hasBed();
                if(!prefs.edit().putBoolean(AUTO,true).putBoolean(AUTO_BED,!hadBed).commit())return;
                store.change(s->{s.createBed();s.sleep();});
                // Visual idle sleep never grants or activates a cognitive session.
            }else if(fresh==AutoSleepPolicy.Action.WAKE){
                boolean bed=prefs.getBoolean(AUTO_BED,false);
                SleepFocusWorker.stop(app);
                store.change(s->{if(bed)s.removeBed();else s.wake();});forgetAuto(app);
            }
        });
        return Result.success();
    }
}
