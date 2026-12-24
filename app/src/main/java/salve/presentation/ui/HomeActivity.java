package salve.presentation.ui;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import salve.core.compute.ComputeHttpTransport;
import salve.core.compute.ComputeNode;
import salve.core.compute.ComputeNodeStore;
import salve.core.compute.HomeAccess;
import salve.core.devicecontrol.PanelProposalGate;
import salve.core.identity.IdentityManager;

/**
 * Mi casa: los dispositivos que Bryan permitió en Salve Nodo (Home Assistant local). Cada botón es
 * una orden explícita; Salve no actúa sobre la casa por su cuenta. Sin nubes: móvil → nodo (TLS
 * mutuo) → Home Assistant en la red de casa.
 */
public final class HomeActivity extends AppCompatActivity {
    private static final int BG = 0xFF02060C, PANEL = 0xFF071622, CYAN = 0xFF22D3EE, INK = 0xFFE6FBFF, MUTED = 0xFF7DA9B8;
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private LinearLayout list;
    private TextView status;
    private volatile long screenRevision;
    private long owner=-1;
    private volatile boolean visible;
    private volatile HomeAccess shownAccess;
    private volatile android.net.Network screenNetwork;
    private final PanelProposalGate proposals=new PanelProposalGate();
    private android.app.AlertDialog review;
    private final android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable tick=new Runnable(){@Override public void run(){
        if(!visible)return;
        if(HomeAccess.owner(HomeActivity.this)!=owner){finish();return;}
        if(screenNetwork!=null&&!screenNetwork.equals(HomeAccess.network(HomeActivity.this))){invalidate();status.setText("La red Wi-Fi cambió; vuelve a actualizar.");}
        handler.postDelayed(this,500L);
    }};

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        owner=HomeAccess.owner(this);
        if(owner<0){android.widget.Toast.makeText(this,"Verifica al propietario antes de consultar el hogar.",android.widget.Toast.LENGTH_LONG).show();finish();return;}
        getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(BG);
        root.setPadding(dp(16), dp(18), dp(16), dp(24));
        TextView title = text("MI CASA", CYAN, 15, true); root.addView(title);
        TextView about = text("Solo aparecen los dispositivos que permitiste en Salve Nodo. Por voz también funciona: "
                + "«enciende la luz del salón», y te pido confirmación antes.", MUTED, 13, false);
        about.setPadding(0, dp(6), 0, dp(10)); root.addView(about);
        status = text("Buscando tu Home Assistant…", MUTED, 13, false); root.addView(status);
        list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); root.addView(list);
        LinearLayout bar = new LinearLayout(this);
        bar.addView(button("Actualizar", this::load), weight()); bar.addView(button("Cerrar", this::finish), weight());
        root.addView(bar);
        ScrollView scroll = new ScrollView(this); scroll.setBackgroundColor(BG); scroll.addView(root);
        setContentView(scroll);
    }

    private void invalidate(){screenRevision++;screenNetwork=null;shownAccess=null;proposals.clear();if(review!=null){review.dismiss();review=null;}if(list!=null)list.removeAllViews();}
    private boolean screenCurrent(long revision){return visible&&!isDestroyed()&&!isFinishing()&&revision==screenRevision&&HomeAccess.owner(this)==owner&&screenNetwork!=null&&screenNetwork.equals(HomeAccess.network(this));}
    @Override protected void onResume(){super.onResume();if(status==null||HomeAccess.owner(this)!=owner){finish();return;}visible=true;handler.post(tick);load();}
    @Override protected void onStop(){visible=false;handler.removeCallbacks(tick);invalidate();super.onStop();}

    private void load() {
        invalidate();screenNetwork=HomeAccess.network(this);final long revision=screenRevision;
        if(!screenCurrent(revision)){status.setText("Verifica al propietario y conecta Wi-Fi para consultar tu hogar.");return;}
        status.setText("Buscando tu Home Assistant…");
        work.execute(()->{
            ComputeHttpTransport transport=new ComputeHttpTransport(this);
            JsonObject found=null;ComputeNode node=null;HomeAccess binding=null;
            try{
                for(ComputeNode candidate:new ComputeNodeStore(this).loadActive()){
                    if(!screenCurrent(revision))return;
                    try{HomeAccess access=HomeAccess.capture(this,candidate);
                        JsonObject result=transport.home(access,()->!screenCurrent(revision));
                        if(!access.current()||!screenCurrent(revision))continue;
                        if(result.get("protocol").getAsInt()!=1||!result.get("entities").isJsonArray()||result.getAsJsonArray("entities").size()>256)continue;
                        found=result;node=candidate;binding=access;break;
                    }catch(Exception unavailable){/* only try another already registered node on a read, not a mutation */}
                }
            }catch(RuntimeException unavailable){/* unavailable registry */}
            final JsonObject data=found;final ComputeNode destination=node;final HomeAccess access=binding;
            runOnUiThread(()->{
                if(!screenCurrent(revision))return;list.removeAllViews();
                if(data==null||access==null||!access.current()){status.setText("No hay un nodo de hogar autorizado, activo y con TLS mutuo vigente.");return;}
                shownAccess=access;status.setText("Desde "+destination.name+" ("+destination.id+"):");
                for(JsonElement el:data.getAsJsonArray("entities")){
                    try{LinearLayout item=card(el.getAsJsonObject(),destination,access,revision);if(item!=null)list.addView(item);}
                    catch(RuntimeException malformed){/* no action from malformed card */}
                }
            });
        });
    }

    private LinearLayout card(JsonObject e,ComputeNode node,HomeAccess access,long revision){
        String entity=e.get("entity").getAsString();if(!entity.matches("[a-z0-9_]+\\.[a-z0-9_]+")||entity.length()>120)return null;
        String entityName=e.get("name").getAsString();if(entityName.length()>120)return null;
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(dp(12),dp(10),dp(12),dp(8));
        GradientDrawable bg=new GradientDrawable();bg.setColor(PANEL);bg.setCornerRadius(dp(10));card.setBackground(bg);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0,dp(4),0,dp(4));card.setLayoutParams(lp);
        TextView name=text(entityName+" · "+e.get("state").getAsString(),INK,15,false);card.addView(name);
        LinearLayout actions=new LinearLayout(this);
        java.util.Set<String> services=new java.util.LinkedHashSet<>();
        for(JsonElement service:e.getAsJsonArray("services")){String code=service.getAsString();if(label(code)!=null)services.add(code);}
        for(String service:services)actions.addView(button(label(service),()->reviewAction(node,access,revision,entity,entityName,service,name)),weight());
        card.addView(actions);return card;
    }
    private boolean cardCurrent(HomeAccess access,long revision){return screenCurrent(revision)&&shownAccess==access&&access.current();}
    private void reviewAction(ComputeNode node,HomeAccess access,long revision,String entity,String entityName,String service,TextView name){
        if(!cardCurrent(access,revision)){invalidate();status.setText("El vínculo o tarjeta caducó; actualiza antes de actuar.");return;}
        if(review!=null)review.dismiss();PanelProposalGate.Proposal p=proposals.begin(owner,IdentityManager.now(),"home_action");
        review=new android.app.AlertDialog.Builder(this).setTitle("Confirmar acción de hogar")
                .setMessage(label(service)+" · "+entityName+" ("+entity+")\nNodo: "+node.name+"\n"+node.endpoint)
                .setPositiveButton("Confirmar",(d,w)->{if(proposals.consume(p,HomeAccess.owner(this),IdentityManager.now(),"home_action",visible)&&cardCurrent(access,revision))act(node,access,revision,entity,entityName,service,name);else status.setText("La confirmación caducó.");})
                .setNegativeButton("Cancelar",(d,w)->proposals.cancel(p)).setOnCancelListener(d->proposals.cancel(p)).create();
        review.show();if(review.getWindow()!=null)review.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
    }
    private void act(ComputeNode node,HomeAccess access,long revision,String entity,String entityName,String service,TextView name){
        if(!cardCurrent(access,revision))return;
        // Consume this card set immediately; another button press cannot enqueue a second mutation.
        shownAccess=null;list.removeAllViews();status.setText("Enviando la acción confirmada a "+node.name+"…");
        work.execute(()->{
            String result;
            try{
                if(!screenCurrent(revision)||!access.current())return;
                JsonObject reply=new ComputeHttpTransport(this).homeAction(access,entity,service,null,()->!screenCurrent(revision));
                String state=reply.getAsJsonObject("entity").get("state").getAsString();
                if(!screenCurrent(revision)||!access.current())return;
                result="Nodo "+node.name+" confirma estado de "+entityName+": "+state+". Actualiza para nuevas acciones.";
            }catch(Exception uncertain){result="No hay confirmación verificable de esa acción; puede haber llegado al dispositivo. Actualiza y comprueba su estado antes de repetir.";}
            final String message=result;runOnUiThread(()->{if(screenCurrent(revision)&&access.current())status.setText(message);});
        });
    }

    /** La temperatura se ajusta por voz («pon la calefacción a 21 grados»): necesita un valor. */
    private static String label(String service) {
        switch (service) {
            case "turn_on": return "Encender";
            case "turn_off": return "Apagar";
            case "toggle": return "Alternar";
            case "open_cover": return "Abrir";
            case "close_cover": return "Cerrar";
            case "stop_cover": return "Parar";
            default: return null;
        }
    }

    private TextView text(String value, int color, int size, boolean bold) {
        TextView t = new TextView(this); t.setText(value); t.setTextColor(color); t.setTextSize(size);
        if (bold) { t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD)); t.setLetterSpacing(0.12f); }
        return t;
    }

    private Button button(String label, Runnable action) {
        Button b = new Button(this); b.setText(label); b.setAllCaps(false); b.setOnClickListener(v -> action.run()); return b;
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        p.setMargins(dp(2), dp(2), dp(2), dp(2)); return p;
    }

    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density); }

    @Override protected void onDestroy() { visible=false;handler.removeCallbacks(tick);invalidate();work.shutdownNow();super.onDestroy(); }
}
