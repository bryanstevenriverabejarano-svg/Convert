package salve.presentation.ui;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.webkit.*;
import android.widget.TextView;
import salve.core.identity.IdentityManager;
import salve.core.identity.SessionIdentity;

public final class MindMapActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private WebView web;
    private volatile long generation = -1;
    private volatile boolean active;
    private boolean started;
    private TextView wait;

    private boolean allowed() {
        IdentityManager id = IdentityManager.get(getApplicationContext());
        return active && generation >= 0 && id.privateAccess()
            && id.session().state() == SessionIdentity.State.VERIFIED_CREATOR
            && id.session().generation() == generation;
    }
    private final Runnable monitor = new Runnable() {
        @Override public void run() {
            if (!allowed()) { clearMap(); finish(); return; }
            main.postDelayed(this, 250);
        }
    };
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        setTitle("Mapa de su mente");
        wait = new TextView(this);
        wait.setText("Leyendo mi mente…"); wait.setTextColor(0xFFDCECFF); wait.setGravity(Gravity.CENTER);
        wait.setBackgroundColor(0xFF0B1420); wait.setTextSize(16);
        setContentView(wait);
        generation = IdentityManager.get(getApplicationContext()).session().generation();
    }
    @Override protected void onResume() {
        super.onResume(); active=true;
        if(!allowed() || started){finish();return;}
        started=true;main.post(monitor);
        new Thread(() -> {
            String page;
            try {
                if(!allowed())return;
                page=salve.core.MindRuntime.get(getApplicationContext()).privateMindMapHtml();
            } catch(Exception failure){page=null;}
            final String html=page;
            main.post(() -> {
                if(!allowed()||isFinishing()||isDestroyed())return;
                if(html==null){wait.setText("No pude leer mi mente ahora.");return;}
                web=new WebView(this);
                web.setBackgroundColor(Color.rgb(11,20,32));
                WebSettings s=web.getSettings();
                s.setJavaScriptEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);
                s.setBlockNetworkLoads(true);s.setBlockNetworkImage(true);s.setDomStorageEnabled(false);
                web.setWebViewClient(new WebViewClient(){
                    @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return true;}
                    @Override public boolean shouldOverrideUrlLoading(WebView v,String url){return true;}
                });
                setContentView(web);
                web.post(()->{if(allowed()&&web!=null)web.loadDataWithBaseURL(null,html,"text/html","utf-8",null);});
            });
        },"Salve-MapaMente").start();
    }
    private void clearMap(){
        if(web!=null){WebView old=web;web=null;old.stopLoading();setContentView(new TextView(this));old.destroy();}
    }
    @Override protected void onPause(){active=false;main.removeCallbacks(monitor);clearMap();finish();super.onPause();}
    @Override protected void onDestroy(){active=false;main.removeCallbacksAndMessages(null);clearMap();super.onDestroy();}
}
