package salve.work;

import android.content.Context;
import androidx.work.Data;
import androidx.work.WorkManager;
import salve.core.identity.IdentityManager;
import salve.core.identity.SessionIdentity;

/** Android boundary for an explicit bounded local task. No persisted identity authorization. */
public final class BackgroundWorkAuthorization {
    private static final BackgroundGrantGate GATE=new BackgroundGrantGate();
    static final String TOKEN="salve_work_grant";
    private BackgroundWorkAuthorization(){}
    private static boolean verified(IdentityManager identity){
        return identity.session().state()==SessionIdentity.State.VERIFIED_CREATOR && identity.privateAccess();
    }
    private static boolean paused(Context app){
        try{return salve.core.GoalAutonomyRuntime.get(app).isPaused() || salve.core.MindRuntime.get(app).journal().isPaused();}
        catch(RuntimeException unavailable){return true;}
    }
    static String issue(Context app,BackgroundGrantGate.Task task){
        IdentityManager identity=IdentityManager.get(app);
        boolean verified=verified(identity);
        if(!verified || paused(app))return null;
        return GATE.issue(task,true,identity.session().generation(),IdentityManager.now());
    }
    static boolean identityCurrent(Context app,BackgroundGrantGate.Task task,String token){
        if(token==null)return false;
        IdentityManager identity=IdentityManager.get(app);
        return GATE.current(task,token,verified(identity),identity.session().generation(),IdentityManager.now(),false);
    }
    static boolean current(Context app,BackgroundGrantGate.Task task,String token){
        if(token==null)return false;
        IdentityManager identity=IdentityManager.get(app);
        boolean verified=verified(identity);
        long owner=identity.session().generation();
        return GATE.current(task,token,verified,owner,IdentityManager.now(),!verified || paused(app));
    }
    static boolean claim(Context app,BackgroundGrantGate.Task task,String token){
        if(!current(app,task,token))return false;
        IdentityManager identity=IdentityManager.get(app);
        return GATE.claim(task,token,verified(identity),identity.session().generation(),IdentityManager.now(),paused(app));
    }
    static Data data(String token){return new Data.Builder().putString(TOKEN,token).putBoolean(SleepFocusPolicy.EXPLICIT_REQUEST,true).build();}
    static void finish(BackgroundGrantGate.Task task,String token){GATE.finish(task,token);}
    static void revoke(BackgroundGrantGate.Task task){GATE.revoke(task);}
    /** A later resume requires new explicit requests; old queued or running work remains revoked. */
    public static void revokeAll(Context context){
        GATE.revokeAll();
        final WorkManager work;
        try{work=WorkManager.getInstance(context.getApplicationContext());}
        catch(RuntimeException unavailable){return;}
        for(String name:new String[]{DreamWorker.ONE_TIME_NAME,DreamWorker.PERIODIC_NAME,"salve_play_now","salve_play","salve_play_idle","salve_curiosity_now","salve_curiosity","salve_curiosity_idle","salve_sleep_focus_once","salve_sleep_focus_periodic","salve_code_review"}){
            try{work.cancelUniqueWork(name);}catch(RuntimeException unavailable){/* grant already revoked */}
        }
    }
}
