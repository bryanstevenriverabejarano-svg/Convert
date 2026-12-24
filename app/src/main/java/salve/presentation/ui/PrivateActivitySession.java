package salve.presentation.ui;

import android.app.Activity;
import android.app.Dialog;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowManager;
import salve.core.identity.IdentityManager;
import salve.core.identity.SessionIdentity;
import java.util.ArrayList;

/** One private screen, one verified creator generation. Never grants authority. */
final class PrivateActivitySession {
    private final Activity host;
    private final IdentityManager identity;
    private volatile long generation;
    private volatile boolean open;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ArrayList<Dialog> dialogs=new ArrayList<>();
    private final Runnable monitor=new Runnable(){
        public void run(){
            if(!current()){close();host.finish();return;}
            handler.postDelayed(this,250);
        }
    };
    PrivateActivitySession(Activity host){
        this.host=host;identity=IdentityManager.get(host.getApplicationContext());
        generation=identity.session().generation();
        host.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        open=true;
        if(!current()){open=false;host.finish();}else handler.post(monitor);
    }
    boolean current(){
        return open && !host.isFinishing() && !host.isDestroyed()
            && identity.session().state()==SessionIdentity.State.VERIFIED_CREATOR
            && identity.privateAccess() && identity.session().generation()==generation;
    }
    long generation(){return generation;}
    boolean acceptFresh(long expected){
        if(!open||generation!=expected||identity.session().generation()!=expected+1||identity.session().state()!=SessionIdentity.State.VERIFIED_CREATOR||!identity.privateAccess())return false;
        generation=expected+1;return current();
    }
    void require(){if(!current())throw new IllegalStateException("Sesión privada no vigente.");}
    void show(Dialog dialog){
        if(!current()){dialog.dismiss();return;}
        dialogs.removeIf(d->!d.isShowing());
        if(dialog.getWindow()!=null)dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
        if(dialog.getWindow()!=null)dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialogs.add(dialog);
    }
    void close(){
        open=false;handler.removeCallbacks(monitor);
        for(Dialog dialog:dialogs)dialog.dismiss();dialogs.clear();
    }
}
