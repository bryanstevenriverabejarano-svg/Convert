package salve.presentation.ui;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import salve.core.ModelResult;
import salve.core.SalveLLM;
import salve.core.salvente.SalventeCapability;
import salve.core.salvente.SalventeGenesisEngine;
import salve.core.salvente.SalventeGenesisSession;
import salve.core.salvente.SalventeProfile;
import salve.core.salvente.SalventeProfileValidator;
import salve.core.salvente.SalventeTrait;
import salve.data.salvente.SalventeRepository;

/**
 * Génesis de Salventes: Bryan describe para qué o para quién es, Salve propone una ficha (con su
 * modelo, vía nodo o móvil, o con el motor determinista si no hay modelo), y solo al pulsar
 * «Crear» se guarda. «Cancelar» lo descarta sin dejar nada. Salve conserva su propia identidad y
 * memoria intactas: los Salventes viven en su propia base de datos, cada uno con su clave.
 */
public final class SalventeGenesisActivity extends AppCompatActivity {
    private static final int BG = 0xFF02060C, PANEL = 0xFF071622, CYAN = 0xFF22D3EE, INK = 0xFFE6FBFF, MUTED = 0xFF7DA9B8,
            TRACK = 0xFF12303D, AMBER = 0xFFFBBF24;
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private SalventeRepository repository;
    private SalventeGenesisSession session;
    private LinearLayout list, preview;
    private EditText purpose, name;
    private Button propose;
    private TextView status;
    /** Cada propuesta lleva un número: si Bryan cancela mientras piensa, la respuesta tardía se ignora. */
    private volatile int generation;
    private PrivateActivitySession access;
    private volatile boolean busy;
    private boolean allowed(){return access!=null&&access.current();}

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        access=new PrivateActivitySession(this);if(!allowed())return;
        getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG);
        repository = SalventeRepository.get(this);
        session = new SalventeGenesisSession(new SalventeGenesisEngine(this::askModel, SalventeGenesisEngine::newId,
                System::currentTimeMillis), repository);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(BG);
        root.setPadding(dp(16), dp(18), dp(16), dp(24));
        root.addView(text("GÉNESIS DE SALVENTES", CYAN, 15, true));
        TextView about = text("Un Salvente es una inteligencia nueva que creo yo, Salve, para alguien o para algo concreto. "
                + "Tiene su propio nombre, personalidad y memoria cifrada con su propia clave; no ve mis recuerdos ni los tuyos "
                + "y no controla el teléfono. Nada se guarda hasta que pulses «Crear».", MUTED, 13, false);
        about.setPadding(0, dp(6), 0, dp(12)); root.addView(about);

        root.addView(text("Mis Salventes", INK, 14, true));
        list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); list.setPadding(0, dp(4), 0, dp(6));
        root.addView(list);
        TextView guardianNote = text("La copia y restauración integral de Salventes están deshabilitadas por seguridad. Las fichas locales y los archivos anteriores se conservan; no se recuperarán perfiles retirados a partir de copias antiguas.", MUTED, 12, false);
        guardianNote.setPadding(0, 0, 0, dp(14)); root.addView(guardianNote);

        root.addView(text("Nuevo Salvente", INK, 14, true));
        purpose = field("¿Para qué o para quién? Ej.: compañero tranquilo para mi madre, le gusta cocinar", true);
        root.addView(purpose);
        name = field("Nombre (opcional; si lo dejas vacío lo elijo yo)", false);
        root.addView(name);
        propose = button("Proponer", this::onPropose);
        root.addView(propose);
        status = text("", MUTED, 13, false); status.setPadding(0, dp(6), 0, dp(6)); root.addView(status);
        preview = new LinearLayout(this); preview.setOrientation(LinearLayout.VERTICAL); preview.setVisibility(View.GONE);
        preview.setPadding(dp(12), dp(12), dp(12), dp(12));
        GradientDrawable panel = new GradientDrawable(); panel.setColor(PANEL); panel.setCornerRadius(dp(12)); panel.setStroke(dp(1), 0x5522D3EE);
        preview.setBackground(panel);
        root.addView(preview);

        root.addView(button("Cerrar", this::finish));
        ScrollView scroll = new ScrollView(this); scroll.setBackgroundColor(BG); scroll.addView(root);
        setContentView(scroll);
        renderList();
    }

    // ------------------------------------------------------------------ génesis

    /** Salve enruta la petición: a un nodo por TLS mutuo si los envíos están activos, o a su modelo local. */
    private String askModel(String prompt) {
        access.require();
        ModelResult result = SalveLLM.getInstance(this).generateResult(prompt, SalveLLM.Role.CREADOR);
        access.require();
        if (!result.isSuccess() || result.getText() == null) throw new IllegalStateException(String.valueOf(result.getError()));
        return result.getText();
    }

    private void onPropose() {
        if(!allowed()||busy)return;
        String what = purpose.getText().toString().trim();
        if (what.length() < 3) { status.setText("Cuéntame para qué o para quién es."); return; }
        String chosenName=name.getText().toString().trim();
        run(() -> session.propose(what, chosenName), "Imaginando su personalidad…");
    }

    private void run(java.util.function.Supplier<SalventeGenesisEngine.Draft> step, String waiting) {
        if(!allowed()||busy)return;
        busy=true;int ticket = ++generation;
        propose.setEnabled(false); status.setText(waiting); preview.setVisibility(View.GONE);
        work.execute(() -> {
            SalventeGenesisEngine.Draft draft = null; String error = null;
            try { access.require();draft = step.get();access.require(); } catch (RuntimeException failure) { error = failure.getMessage(); }
            final SalventeGenesisEngine.Draft result = draft; final String problem = error;
            runOnUiThread(() -> {
                if (!allowed() || ticket != generation) return;
                busy=false;propose.setEnabled(true);
                if (result == null) { status.setText(problem == null ? "No pude proponer un Salvente." : problem); return; }
                status.setText(""); renderPreview(result);
            });
        });
    }

    private void renderPreview(SalventeGenesisEngine.Draft draft) {
        if(!allowed()||busy||draft==null)return;
        SalventeProfile p = draft.profile;
        preview.removeAllViews(); preview.setVisibility(View.VISIBLE);
        TextView title = text(p.name, CYAN, 22, true);
        preview.addView(title);
        preview.addView(text(p.origin == SalventeProfile.Origin.MODELO ? "Propuesta de mi modelo" : "Propuesta del motor determinista",
                MUTED, 12, false));
        if (!p.greeting.isEmpty()) {
            TextView hello = text("«" + p.greeting + "»", INK, 14, false);
            hello.setTypeface(Typeface.create(Typeface.SERIF, Typeface.ITALIC)); hello.setPadding(0, dp(8), 0, dp(8));
            preview.addView(hello);
        }
        for (SalventeTrait t : SalventeTrait.values()) preview.addView(traitBar(t.label(), p.trait(t)));
        List<String> style = p.styleDirectives();
        if (!style.isEmpty()) {
            TextView how = text("Cómo será: " + String.join("; ", style) + ".", MUTED, 12, false);
            how.setPadding(0, dp(8), 0, dp(4)); preview.addView(how);
        }
        preview.addView(text("Capacidades", INK, 13, true));
        for (SalventeCapability c : SalventeCapability.values()) {
            CheckBox box = new CheckBox(this);
            box.setText(c.label + " — " + c.description); box.setTextColor(INK); box.setTextSize(13);
            box.setChecked(p.capabilities.contains(c));
            boolean coherent = SalventeProfileValidator.supports(p.traits, c);
            box.setEnabled(!c.isRequired() && (coherent || p.capabilities.contains(c)));
            if (!coherent && !p.capabilities.contains(c)) box.setText(box.getText() + " (su personalidad no la sostiene)");
            final boolean[] reverting = {false};
            box.setOnCheckedChangeListener((v, checked) -> {
                if (reverting[0]||!allowed()||busy) return;   // la reversión no debe volver a cambiar la propuesta
                SalventeProfileValidator.Result r = session.toggle(c);
                if (!r.ok()) { reverting[0] = true; v.setChecked(!checked); reverting[0] = false; status.setText(r.toString()); }
                else renderPreview(session.draft());
            });
            preview.addView(box);
        }
        for (String note : draft.notes) { TextView n = text("· " + note, AMBER, 12, false); preview.addView(n); }
        LinearLayout actions = new LinearLayout(this);
        actions.addView(button("Crear", ()->onApprove(draft.profile)), weight());
        actions.addView(button("Otra variante", () -> run(session::regenerate, "Probando otra personalidad…")), weight());
        preview.addView(actions);
        LinearLayout second = new LinearLayout(this);
        second.addView(button("Cambiar nombre", this::onRename), weight());
        second.addView(button("Cancelar", this::onCancel), weight());
        preview.addView(second);
    }

    private void onRename() {
        if(!allowed()||busy)return;
        final SalventeGenesisEngine.Draft shown=session.draft();
        EditText input = field("Nuevo nombre", false);
        access.show(new AlertDialog.Builder(this).setTitle("Nombre del Salvente").setView(input)
                .setPositiveButton("Aplicar", (d, w) -> {
                    if(!allowed()||busy||session.draft()!=shown)return;
                    SalventeProfileValidator.Result r = session.rename(input.getText().toString().trim());
                    if (r.ok()) renderPreview(session.draft()); else status.setText(r.toString());
                }).setNegativeButton("Cancelar", null).create());
    }

    private void onApprove(SalventeProfile shown) {
        if(!allowed()||busy||session.draft()==null||session.draft().profile!=shown)return;
        busy=true;int ticket=++generation;
        preview.setVisibility(View.GONE);propose.setEnabled(false);status.setText("Guardando la ficha aprobada…");
        work.execute(()->{
            SalventeProfile saved=null;String error=null;boolean logged=false;
            try{access.require();saved=session.approve(shown,this::allowed);if(allowed())logged=recordInSalve(saved);}
            catch(RuntimeException failure){error=failure.getMessage();}
            final SalventeProfile created=saved;final String problem=error;final boolean recorded=logged;
            runOnUiThread(()->{
                if(!allowed()||ticket!=generation)return;
                busy=false;propose.setEnabled(true);
                if(created==null){status.setText(problem==null?"No se pudo confirmar la creación.":problem);renderList();if(session.draft()!=null)renderPreview(session.draft());return;}
                preview.removeAllViews();preview.setVisibility(View.GONE);purpose.setText("");name.setText("");
                status.setText("Ficha local de "+created.name+" creada."+(recorded?" Registro local de creación guardado.":" Registro adicional no confirmado."));
                renderList();
            });
        });
    }

    private void onCancel(){
        if(!allowed()||busy)return;
        generation++;session.cancel();preview.removeAllViews();preview.setVisibility(View.GONE);
        propose.setEnabled(true);status.setText("Propuesta descartada.");
    }

    private boolean recordInSalve(SalventeProfile p){
        if(!allowed())return false;
        try {
            // No private purpose, names or profile content copied into Salve's general journal.
            return salve.core.MindRuntime.get(this).actions().record(salve.core.mind.SelfActionLog.Kind.CREATE_SALVENTE,
                "Ficha local","Creación local aprobada por el propietario.")!=null;
        }catch(RuntimeException unavailable){return false;}
    }

    // -------------------------------------------------------------------- lista

    private void renderList() {
        if(!allowed())return;
        work.execute(() -> {
            if(!allowed())return;
            List<SalventeProfile> all;
            List<Integer> counts = new ArrayList<>();
            List<Boolean> retiring = new ArrayList<>();
            try {
                all = repository.all();
                for (SalventeProfile p : all) {
                    counts.add(repository.memoryCount(p.id));
                    retiring.add(repository.retiring(p.id));
                }
            } catch (RuntimeException unreadable) {
                all = null;
            }
            final List<SalventeProfile> items = all;
            runOnUiThread(() -> {
                if (!allowed()) return;
                list.removeAllViews();
                if (items == null) {
                    list.addView(text("No se pudo leer el listado local. No se ha borrado ningún perfil.", MUTED, 13, false));
                    return;
                }
                if (items.isEmpty()) { list.addView(text("Aún no he creado ninguno.", MUTED, 13, false)); return; }
                for (int i = 0; i < items.size(); i++) {
                    SalventeProfile p = items.get(i); int memories = counts.get(i);
                    boolean pending = retiring.get(i);
                    TextView row = text(p.name + (pending ? " · retirada pendiente" :
                            p.state == SalventeProfile.State.PAUSADO ? " · en pausa" : "")
                            + " · " + memories + (memories == 1 ? " recuerdo" : " recuerdos"), INK, 15, false);
                    row.setPadding(dp(10), dp(10), dp(10), dp(10));
                    GradientDrawable bg = new GradientDrawable(); bg.setColor(PANEL); bg.setCornerRadius(dp(8)); row.setBackground(bg);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    lp.setMargins(0, dp(3), 0, dp(3));
                    row.setOnClickListener(v -> { if (pending) confirmRetire(p); else showProfile(p); });
                    list.addView(row, lp);
                }
            });
        });
    }

    private void showProfile(SalventeProfile p) {
        if(!allowed()||busy)return;
        StringBuilder out = new StringBuilder();
        out.append("Para: ").append(p.purpose).append("\nNació: ")
                .append(DateFormat.getDateInstance(DateFormat.MEDIUM, new Locale("es", "ES")).format(new Date(p.createdAt)))
                .append("\nIdentificador: ").append(p.id).append("\n\n");
        for (SalventeTrait t : SalventeTrait.values()) out.append(t.label()).append(": ").append(Math.round(p.trait(t) * 100)).append(" %\n");
        out.append("\nCapacidades: ");
        List<String> caps = new ArrayList<>(); for (SalventeCapability c : p.capabilities) caps.add(c.label);
        out.append(String.join(", ", caps));
        if (!p.greeting.isEmpty()) out.append("\n\n«").append(p.greeting).append("»");
        boolean paused = p.state == SalventeProfile.State.PAUSADO;
        access.show(new AlertDialog.Builder(this).setTitle(p.name).setMessage(out)
                .setPositiveButton("Hablar", (d,w)->{if(allowed())startActivity(SalventeChatActivity.open(this,p.id));})
                .setNeutralButton("Más…", (d,w)->access.show(new AlertDialog.Builder(this).setTitle(p.name)
                        .setItems(new String[]{paused ? "Reanudar" : "Pausar", "Retirar"}, (d2, which) -> {
                            if(!allowed()||busy)return;
                            if (which == 1) { confirmRetire(p); return; }
                            work.execute(() -> {
                                boolean updated = false;
                                try {access.require();SalventeProfile current=repository.get(p.id);if(current!=null&&current.state==p.state&&!repository.retiring(p.id))updated=repository.setStateIfExpected(p.id,p.state,paused?SalventeProfile.State.ACTIVO:SalventeProfile.State.PAUSADO,this::allowed);}
                                catch (RuntimeException unavailable) { /* state remains unconfirmed */ }
                                final boolean confirmed = updated;
                                runOnUiThread(() -> {
                                    if (allowed()) {
                                        if (!confirmed) status.setText("No se pudo confirmar el cambio de estado.");
                                        renderList();
                                    }
                                });
                            });
                        }).create()))
                .setNegativeButton("Cerrar",null).create());
    }

    private void confirmRetire(SalventeProfile profile) {
        if(!allowed()||busy)return;
        long expected=access.generation();
        salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(this);
        identity.attach(this);
        identity.requestVerification("Confirma la retirada local", ok -> {
            if (!ok || !access.acceptFresh(expected) || !identity.privateAccess()
                    || identity.session().state() != salve.core.identity.SessionIdentity.State.VERIFIED_CREATOR) {
                if (allowed()) status.setText("No se ha retirado el perfil: falta verificación.");
                return;
            }
            long authorized = identity.session().generation();
            access.show(new AlertDialog.Builder(this).setTitle("¿Retirar el perfil local?")
                    .setMessage("Se retirarán la ficha local, sus recuerdos y su clave. Las copias históricas externas no se borran desde aquí.")
                    .setPositiveButton("Retirar", (d, w) -> work.execute(() -> {
                        boolean complete = false;
                        if (allowed() && identity.privateAccess()
                                && identity.session().state() == salve.core.identity.SessionIdentity.State.VERIFIED_CREATOR
                                && identity.session().generation() == authorized) {
                            try {if(repository.get(profile.id)!=null)complete=repository.delete(profile.id,this::allowed);}
                            catch (RuntimeException unavailable) { /* do not describe an unverified deletion as complete */ }
                        }
                        boolean confirmed = complete;
                        runOnUiThread(() -> {
                            if (!allowed()) return;
                            status.setText(confirmed ? "Retirada local confirmada. Las copias anteriores externas no se han borrado."
                                    : "No se pudo confirmar la retirada local; el perfil no se ha marcado como retirado.");
                            renderList();
                        });
                    }))
                    .setNegativeButton("Cancelar", null).create());
        });
    }

    private View traitBar(String label, double value) {
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(0, dp(2), 0, dp(2));
        TextView l = text(label, INK, 12, false);
        row.addView(l, new LinearLayout.LayoutParams(dp(96), LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout track = new LinearLayout(this); track.setWeightSum(1f);
        GradientDrawable t = new GradientDrawable(); t.setColor(TRACK); t.setCornerRadius(dp(4)); track.setBackground(t);
        View fill = new View(this);
        GradientDrawable f = new GradientDrawable(); f.setColor(CYAN); f.setCornerRadius(dp(4)); fill.setBackground(f);
        float v = (float) Math.max(0, Math.min(1, Double.isNaN(value) ? 0 : value));
        track.addView(fill, new LinearLayout.LayoutParams(0, dp(8), v));
        row.addView(track, new LinearLayout.LayoutParams(0, dp(8), 1f));
        TextView pct = text(Math.round(v * 100) + "%", MUTED, 11, false); pct.setGravity(Gravity.END);
        row.addView(pct, new LinearLayout.LayoutParams(dp(40), LinearLayout.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private TextView text(String value, int color, int size, boolean bold) {
        TextView t = new TextView(this); t.setText(value); t.setTextColor(color); t.setTextSize(size);
        if (bold) { t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD)); t.setLetterSpacing(0.04f); }
        return t;
    }

    private EditText field(String hint, boolean multiline) {
        EditText e = new EditText(this); e.setHint(hint); e.setTextColor(INK); e.setHintTextColor(0xFF4D7A8A);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | (multiline ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        e.setSaveEnabled(false);e.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(multiline?280:30)});
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        return e;
    }

    private Button button(String label, Runnable action) {
        Button b = new Button(this); b.setText(label); b.setAllCaps(false); b.setOnClickListener(v -> action.run()); return b;
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        p.setMargins(dp(3), dp(4), dp(3), dp(2)); return p;
    }

    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density); }

    @Override protected void onPause(){generation++;if(access!=null)access.close();work.shutdownNow();finish();super.onPause();}
    @Override protected void onDestroy(){generation++;if(access!=null)access.close();if(session!=null&&!busy)session.cancel();work.shutdownNow();super.onDestroy();}
}
