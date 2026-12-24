package salve.presentation.ui;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import java.text.DateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import salve.core.ModelResult;
import salve.core.SalveLLM;
import salve.core.salvente.SalventeConversation;
import salve.core.salvente.SalventeMind;
import salve.core.salvente.SalventeProfile;
import salve.data.salvente.SalventeRepository;

/**
 * Conversación con un Salvente. Piensa con el canal neutro (rol SALVENTE: sin la identidad de
 * Salve), en el nodo de inferencia por TLS mutuo si los envíos están activos o en el móvil, y
 * recuerda solo en su propio espacio cifrado. Bryan puede ver lo que recuerda y borrarlo.
 */
public final class SalventeChatActivity extends AppCompatActivity {
    private static final String EXTRA_ID = "salvente_id";
    private static final int BG = 0xFF02060C, PANEL = 0xFF071622, MINE = 0xFF0E3A47, CYAN = 0xFF22D3EE, INK = 0xFFE6FBFF, MUTED = 0xFF7DA9B8;
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private SalventeRepository repository;
    private SalventeProfile profile;
    private SalventeConversation conversation;
    private LinearLayout messages;
    private ScrollView scroll;
    private EditText input;
    private Button send;
    private TextView thinking;
    private volatile int ticket;
    private PrivateActivitySession access;
    private boolean allowed(){return access!=null&&access.current();}
    private volatile boolean busy;
    private static final int MAX_INPUT=2000;

    public static Intent open(Context context, String salventeId) {
        return new Intent(context, SalventeChatActivity.class).putExtra(EXTRA_ID, salventeId);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        access=new PrivateActivitySession(this);if(!allowed())return;
        getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG);
        repository = SalventeRepository.get(this);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(BG);
        root.setPadding(dp(12), dp(14), dp(12), dp(10));
        LinearLayout header = new LinearLayout(this); header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("…", CYAN, 18, true);
        header.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button memoriesButton = button("Recuerdos", this::showMemories); header.addView(memoriesButton);
        Button close = button("Cerrar", this::finish); header.addView(close);
        root.addView(header);
        TextView style = text("", MUTED, 12, false); style.setPadding(0, dp(2), 0, dp(8)); root.addView(style);
        scroll = new ScrollView(this);
        messages = new LinearLayout(this); messages.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(messages);
        root.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        thinking = text("", MUTED, 12, false); root.addView(thinking);
        LinearLayout bar = new LinearLayout(this); bar.setGravity(Gravity.CENTER_VERTICAL);
        input = new EditText(this); input.setTextColor(INK); input.setHintTextColor(0xFF4D7A8A);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(MAX_INPUT)});
        input.setSaveEnabled(false);input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING); input.setMaxLines(4);
        bar.addView(input, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        send = button("Enviar", this::onSend); bar.addView(send);
        root.addView(bar);
        setContentView(root);
        send.setEnabled(false);

        String id = getIntent().getStringExtra(EXTRA_ID);
        work.execute(() -> {
            if(!allowed())return;
            SalventeProfile loaded;int remembered;
            try{loaded=id==null?null:repository.get(id);remembered=loaded==null?0:repository.memoryCount(loaded.id);}catch(RuntimeException invalid){runOnUiThread(()->{if(allowed())thinking.setText("No se pudo leer el perfil.");});return;}
            if(!allowed())return;
            runOnUiThread(() -> {
                if (!allowed()) return;
                if (loaded == null) { thinking.setText("Ese Salvente ya no existe."); return; }
                profile = loaded;
                conversation = newConversation(loaded,repository.memoryRevision(loaded.id));
                title.setText(loaded.name);
                List<String> directives = loaded.styleDirectives();
                style.setText(directives.isEmpty() ? loaded.purpose : String.join(" · ", directives.subList(0, Math.min(3, directives.size()))));
                input.setHint("Escribe a " + loaded.name);
                if (loaded.state == SalventeProfile.State.PAUSADO) { thinking.setText(loaded.name + " está en pausa. Reanúdalo en la génesis."); return; }
                send.setEnabled(true);
                if (remembered == 0 && !loaded.greeting.isEmpty()) bubble(loaded.greeting, false);
                else thinking.setText("Recuerda " + remembered + (remembered == 1 ? " conversación." : " conversaciones."));
            });
        });
    }

    private SalventeConversation newConversation(SalventeProfile loaded,long revision){
        return new SalventeConversation(loaded,new SalventeConversation.Memories(){
            public List<SalventeMind.Memory> recent(int max){access.require();return repository.recentForMind(loaded.id,max);}
            public void remember(String text){repository.rememberIfCurrent(loaded.id,text,this::active);}
            public void rememberIfCurrent(String text,java.util.function.BooleanSupplier current){repository.rememberIfCurrent(loaded.id,text,()->active()&&current.getAsBoolean());}
            public boolean active(){if(!allowed()||repository.memoryRevision(loaded.id)!=revision)return false;SalventeProfile now=repository.get(loaded.id);return now!=null&&now.state==SalventeProfile.State.ACTIVO;}
        },this::think,"Bryan");
    }

    /** Canal neutro: el prompt ya trae la identidad del Salvente; SalveLLM no añade la de Salve. */
    private String think(String prompt) {
        access.require();
        ModelResult result = SalveLLM.getInstance(this).generateResult(prompt, SalveLLM.Role.SALVENTE);
        access.require();
        if (!result.isSuccess() || result.getText() == null)
            throw new IllegalStateException("Ahora no tengo un modelo con el que pensar: " + result.getError());
        return result.getText();
    }

    private void onSend() {
        if(!allowed()||busy)return;
        String said = input.getText().toString().trim();
        if (said.isEmpty() || said.length()>MAX_INPUT || conversation == null) return;
        busy=true;SalventeConversation pending=conversation;
        input.setText(""); bubble(said, true);
        send.setEnabled(false); thinking.setText(profile.name + " está pensando…");
        int mine = ++ticket;
        work.execute(() -> {
            String reply = null, problem = null; boolean corrected = false;
            try { access.require();SalventeConversation.Reply r = pending.say(said); reply = r.text; corrected = r.corrected; }
            catch (Exception failure) { problem = failure.getMessage(); }
            final String text = reply, error = problem; final boolean fixed = corrected;
            runOnUiThread(() -> {
                if (!allowed() || mine != ticket) return;
                busy=false;send.setEnabled(true);
                if (text == null) { thinking.setText(error == null ? "No pudo responder." : error); return; }
                thinking.setText(fixed ? "(Corregí una confusión de identidad del modelo.)" : "");
                bubble(text, false);
            });
        });
    }

    private void showMemories() {
        if (!allowed() || profile == null || busy) return;
        work.execute(() -> {
            if(!allowed())return;
            final List<SalventeRepository.Memory> list;final int total;
            try{list=repository.memories(profile.id,30);total=repository.memoryCount(profile.id);}catch(RuntimeException failed){runOnUiThread(()->{if(allowed())thinking.setText("No se pudo leer la memoria.");});return;}
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                StringBuilder out = new StringBuilder();
                DateFormat format = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, new Locale("es", "ES"));
                for (SalventeRepository.Memory m : list) out.append(format.format(new Date(m.at))).append("\n").append(m.text).append("\n\n");
                if (out.length() == 0) out.append("Todavía no recuerda nada.");
                access.show(new AlertDialog.Builder(this).setTitle("Lo que recuerda " + profile.name + " (" + total + ")")
                        .setMessage(out.toString().trim())
                        .setPositiveButton("Cerrar", null)
                        .setNeutralButton("Olvidar todo", (d, w) -> confirmForget()).create());
            });
        });
    }

    private void confirmForget() {
        if(!allowed()||profile==null||busy)return;
        access.show(new AlertDialog.Builder(this).setTitle("¿Olvidar todo?")
                .setMessage(profile.name+" olvidará sus conversaciones locales. Conserva su ficha y clave.")
                .setPositiveButton("Olvidar",(d,w)->{
                    if(!allowed()||busy)return;
                    busy=true;send.setEnabled(false);int mine=++ticket;
                    SalventeConversation old=conversation;conversation=null;if(old!=null)old.close();
                    work.execute(()->{
                        boolean success=false;SalventeConversation next=null;
                        try{access.require();repository.forgetMemories(profile.id,this::allowed);access.require();
                            next=newConversation(profile,repository.memoryRevision(profile.id));success=true;
                        }catch(RuntimeException failed){}
                        final boolean confirmed=success;final SalventeConversation fresh=next;
                        runOnUiThread(()->{
                            if(!allowed()||ticket!=mine){if(fresh!=null)fresh.close();return;}
                            busy=false;conversation=fresh;send.setEnabled(confirmed&&profile.state==SalventeProfile.State.ACTIVO);
                            if(confirmed){messages.removeAllViews();input.setText("");thinking.setText("Olvido local confirmado.");}
                            else thinking.setText("No se pudo confirmar el olvido. Reabre el perfil antes de continuar.");
                        });
                    });
                }).setNegativeButton("Cancelar",null).create());
    }

    private void bubble(String value, boolean mine) {
        if(!allowed())return;
        while(messages.getChildCount()>=100)messages.removeViewAt(0);
        TextView t = text(value, INK, 15, false);
        t.setTextIsSelectable(true);
        t.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable bg = new GradientDrawable(); bg.setColor(mine ? MINE : PANEL); bg.setCornerRadius(dp(14));
        if (!mine) bg.setStroke(dp(1), 0x4422D3EE);
        t.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.gravity = mine ? Gravity.END : Gravity.START;
        lp.setMargins(mine ? dp(48) : 0, dp(4), mine ? 0 : dp(48), dp(4));
        messages.addView(t, lp);
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private TextView text(String value, int color, int size, boolean bold) {
        TextView t = new TextView(this); t.setText(value); t.setTextColor(color); t.setTextSize(size);
        if (bold) t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        return t;
    }

    private Button button(String label, Runnable action) {
        Button b = new Button(this); b.setText(label); b.setAllCaps(false); b.setOnClickListener(v -> action.run()); return b;
    }

    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density); }

    @Override protected void onPause(){ticket++;if(access!=null)access.close();if(conversation!=null)conversation.close();work.shutdownNow();finish();super.onPause();}
    @Override protected void onDestroy() { ticket++;if(access!=null)access.close();if(conversation!=null)conversation.close();work.shutdownNow(); super.onDestroy(); }
}
