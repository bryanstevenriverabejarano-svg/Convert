package salve.presentation.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.ArrayAdapter;
import android.text.InputFilter;
import java.util.List;
import salve.avatar.AvatarState;
import salve.avatar.AvatarBodyCue;
import salve.avatar.AvatarStore;
import salve.avatar.AvatarView;
import salve.avatar.AvatarMotion;
import salve.avatar.AvatarMotionController;
import salve.avatar.AvatarDesignCatalog;
import salve.avatar.AvatarDesignSpec;
import salve.avatar.AvatarDesignRequest;
import salve.avatar.AvatarWardrobeStore;
import salve.avatar.MotionPreferenceProfile;
import salve.avatar.MotionPreferenceStore;
import salve.services.BurbujaFlotanteService;

/** Original illustrated character, gesture previews and persistent room controls. */
public final class AvatarRoomActivity extends Activity {
    private AvatarStore store;
    private AvatarView avatar;
    private TextView status;
    private TextView motionStatus;
    private LinearLayout wardrobeRows;
    private AvatarWardrobeStore wardrobe;
    private boolean returningFromOverlaySettings;
    private volatile long ownerGeneration=-1,epoch;
    private volatile boolean active;
    private final java.util.List<android.app.Dialog> dialogs=new java.util.ArrayList<>();
    private final android.os.Handler main=new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean owner(){
        salve.core.identity.IdentityManager id=salve.core.identity.IdentityManager.get(getApplicationContext());
        return ownerGeneration>=0&&id.privateAccess()&&id.session().state()==salve.core.identity.SessionIdentity.State.VERIFIED_CREATOR&&id.session().generation()==ownerGeneration&&!isFinishing()&&!isDestroyed();
    }
    private boolean live(){return active&&owner();}
    private java.util.function.BooleanSupplier permit(){long ticket=epoch;return ()->live()&&ticket==epoch;}
    private final Runnable monitor=new Runnable(){public void run(){if(!live()){closeDialogs();finish();return;}main.postDelayed(this,250);}};
    private void closeDialogs(){for(android.app.Dialog d:dialogs)d.dismiss();dialogs.clear();}
    private void showPrivate(android.app.Dialog d){if(!live()){d.dismiss();return;}dialogs.removeIf(old->!old.isShowing());if(d.getWindow()!=null)d.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);d.show();if(d.getWindow()!=null)d.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);dialogs.add(d);}
    private void executeWardrobe(AvatarDesignRequest request){if(live())wardrobe.execute(request,permit(),this::toast);}
    private void wear(String template){if(live())wardrobe.wearTemplate(template,permit(),this::toast);}
    private final Runnable changed = this::updateStatus;
    private final Runnable wardrobeChanged = this::updateWardrobe;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        ownerGeneration=salve.core.identity.IdentityManager.get(getApplicationContext()).session().generation();
        if(!owner()){finish();return;}
        setTitle("La habitación de Salve");
        store = AvatarStore.get(this);
        wardrobe = AvatarWardrobeStore.get(this);
        AvatarMotionController.get().initializePreferences(this);
        returningFromOverlaySettings=false;
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(24));
        root.setBackgroundColor(0xFF101827);
        scroll.addView(root);
        TextView title = label("Salve · Mi espacio", 25, Color.WHITE);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        root.addView(title);
        root.addView(label("Salve reacciona mientras conversáis. Aquí puedes ver sus gestos, caminar y descansar.", 15, 0xFFB3C5D1));
        avatar = new AvatarView(this);
        root.addView(avatar, new LinearLayout.LayoutParams(-1, dp(310)));
        status = label("", 14, 0xFF80E1DA);
        root.addView(status);
        row(root, "Saludar", () -> preview(AvatarMotion.Gesture.WAVE, AvatarMotion.Expression.WARM),
                "Asentir", () -> preview(AvatarMotion.Gesture.NOD, AvatarMotion.Expression.WARM));
        row(root, "Explicar", () -> preview(AvatarMotion.Gesture.EXPLAIN, AvatarMotion.Expression.NEUTRAL),
                "Negar", () -> preview(AvatarMotion.Gesture.SHAKE, AvatarMotion.Expression.NEUTRAL));
        row(root, "Reír", () -> preview(AvatarMotion.Gesture.LAUGH, AvatarMotion.Expression.WARM),
                "Tristeza", () -> preview(AvatarMotion.Gesture.CRY, AvatarMotion.Expression.SAD));
        row(root, "Enfado", () -> preview(AvatarMotion.Gesture.NONE, AvatarMotion.Expression.ANGRY),
                "Sorpresa", () -> preview(AvatarMotion.Gesture.STARTLE, AvatarMotion.Expression.SURPRISED));
        row(root, "Sentarse", () -> body(AvatarBodyCue.SIT), "De rodillas", () -> body(AvatarBodyCue.KNEEL));
        row(root, "Cuclillas", () -> body(AvatarBodyCue.CROUCH), "De pie", () -> body(AvatarBodyCue.STAND));
        row(root, "Baile pop", () -> body(AvatarBodyCue.DANCE_POP), "Baile urbano", () -> body(AvatarBodyCue.DANCE_URBAN));
        root.addView(label("Núcleo se muestra en 3D con sus animaciones. Los dos botones de baile usan por ahora el mismo baile suave. Otros trajes y el descanso en la cama conservan sus ilustraciones.", 14, 0xFFB3C5D1));
        row(root, "Caminar", () -> {
                    store.change(s -> s.walkTo(s.getX() > .5f ? .08f : .92f));
                },
                "Detenerse", () -> {
                    store.change(AvatarState::wake);
                });
        row(root, "Crear cama", () -> store.change(AvatarState::createBed), "Acostarse", () -> {
            if (!store.state().hasBed()) toast("Crea primero una cama.");
            else {
                store.change(AvatarState::sleep);
                toast("Descanso visual. No inicia ninguna tarea de aprendizaje.");
            }
        });
        row(root, "Despertar", () -> {
            store.change(AvatarState::wake);
        }, "Guardar cama", () -> {
            store.change(AvatarState::removeBed);
        });
        button(root, "Solicitar un ciclo local de mantenimiento", () -> {
            salve.work.SleepFocusWorker.start(this);
            toast(salve.work.SleepFocusWorker.requestActive(this)
                    ? "Solicitud local activa; requiere carga y autorización vigente."
                    : "No se inició mantenimiento. Requiere descanso visual, propietario verificado y tareas habilitadas.");
        });
        button(root,"Detener la solicitud de mantenimiento",()->{salve.work.SleepFocusWorker.stop(this);toast("Solicitud de detención enviada.");});
        row(root, "Descanso visual automático", () -> toast(salve.work.AutoSleepWorker.setVisualOnlyEnabled(this,true)
                        ? "Descanso visual automático activado; no ejecuta tareas cognitivas." : "Verifica tu identidad antes de activar."),
                "Desactivar descanso automático", () -> {
                    salve.work.AutoSleepWorker.setVisualOnlyEnabled(this,false);
                    toast("Descanso visual automático desactivado.");
                });
        button(root, "Núcleo · vistas y movimiento", () -> startActivity(new Intent(this, AvatarCoreActivity.class)));
        button(root, "Taller de posturas · avatar anterior", () -> startActivity(new Intent(this, AvatarPoseActivity.class)));
        root.addView(label("Cómo me muevo", 19, Color.WHITE));
        motionStatus = label("", 14, 0xFFB3C5D1); root.addView(motionStatus);
        row(root, "Más despacio", () -> movementFeedback(MotionPreferenceProfile.Feedback.TOO_FAST),
                "Más suave", () -> movementFeedback(MotionPreferenceProfile.Feedback.TOO_STRONG));
        row(root, "Así está bien", () -> movementFeedback(MotionPreferenceProfile.Feedback.COMFORTABLE),
                "Restablecer", () -> movementFeedback(MotionPreferenceProfile.Feedback.RESET));
        root.addView(label("Evolución de Salve", 19, Color.WHITE));
        root.addView(label("Cada cuerpo que ha tenido Salve se conserva aquí como registro. Elige cuál quieres ver; la ropa y los gestos no cambian.", 14, 0xFFB3C5D1));
        bodyRows = new LinearLayout(this); bodyRows.setOrientation(LinearLayout.VERTICAL); root.addView(bodyRows);
        updateBodies();
        root.addView(label("Vestuario", 19, Color.WHITE));
        root.addView(label("Crea diseños con las prendas ilustradas disponibles. No se aplica color ni patrón sin una máscara validada; los diseños históricos se conservan.", 14, 0xFFB3C5D1));
        button(root, "Diseñar una prenda", this::createDesign);
        button(root, "Núcleo · modelo 3D", () -> wear("core"));
        row(root, "Kuro", () -> wear("kuro"),
                "Shiro", () -> wear("shiro"));
        row(root, "Vestido original", () -> wear("original_dress"),
                "Pijama", () -> wear("pajamas"));
        button(root, "Conjunto exploradora", () -> wear("explorer"));
        wardrobeRows = new LinearLayout(this); wardrobeRows.setOrientation(LinearLayout.VERTICAL); root.addView(wardrobeRows);
        button(root, "Color de la manta", this::chooseColor);
        root.addView(label("Sobre otras apps", 19, Color.WHITE));
        root.addView(label("Activa el personaje flotante para acompañarte por la pantalla. Arrástralo para moverlo; el botón × lo cierra.", 14, 0xFFB3C5D1));
        button(root, "Mostrar sobre otras apps", this::showOverlay);
        button(root, "Ocultar personaje flotante", () -> stopService(new Intent(this, BurbujaFlotanteService.class)));
        button(root, "Volver", this::finish);
        setContentView(scroll);
        updateStatus();
        updateWardrobe();
    }
    private void preview(AvatarMotion.Gesture gesture, AvatarMotion.Expression expression) {
        if (store.state().getPose() == AvatarState.Pose.SLEEPING) {
            store.change(AvatarState::wake);
        }
        AvatarMotionController.get().previewGesture(this,gesture,expression);
    }
    private void body(AvatarBodyCue cue) {
        if (cue.requiresCoreArtwork() && !"core".equals(wardrobe.selected().template)) {
            toast("Esta postura está disponible con el traje Núcleo."); return;
        }
        AvatarMotionController.get().previewBody(this,cue);
    }
    private void movementFeedback(MotionPreferenceProfile.Feedback feedback) {
        if(!live())return;
        try{AvatarMotionController.get().recordFeedback(this,feedback,confirmed->{if(!live())return;if(confirmed){updateStatus();toast("Preferencia guardada.");}else toast("No se pudo confirmar la preferencia.");});}
        catch(RuntimeException failure){toast("No se pudo confirmar la preferencia; conserva el valor anterior.");}
    }
    private void createDesign() {
        if(!live())return;
        if (!wardrobe.isReady()) { toast("El armario todavía no está disponible."); return; }
        List<AvatarDesignCatalog.Template> templates = wardrobe.availableTemplates();
        LinearLayout form = new LinearLayout(this); form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(22), dp(8), dp(22), 0);
        EditText name = new EditText(this); name.setHint("Nombre del diseño"); name.setSingleLine(true);
        name.setSaveEnabled(false);name.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);name.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(48)}); form.addView(name);
        String[] templateNames = new String[templates.size()];
        for (int i = 0; i < templates.size(); i++) templateNames[i] = templates.get(i).name;
        Spinner template = selector(form, "Prenda", templateNames);
        Spinner palette = selector(form, "Color de la ropa", new String[]{"Colores originales"});
        Spinner pattern = selector(form, "Patrón de la ropa", new String[]{"Sin patrón"});
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Diseñar y guardar")
                .setView(form).setPositiveButton("Guardar y vestir", null).setNegativeButton("Cancelar", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            if(!live())return;
            try {
                AvatarDesignRequest request = AvatarDesignRequest.create(name.getText().toString(),
                        templates.get(template.getSelectedItemPosition()).id,
                        AvatarDesignSpec.Palette.values()[palette.getSelectedItemPosition()],
                        AvatarDesignSpec.Pattern.values()[pattern.getSelectedItemPosition()], true);
                executeWardrobe(request); dialog.dismiss();
            } catch (IllegalArgumentException invalid) { name.setError(invalid.getMessage()); }
        }));
        showPrivate(dialog);
    }
    private Spinner selector(LinearLayout form, String title, String[] values) {
        TextView caption = new TextView(this); caption.setText(title); caption.setPadding(0, dp(12), 0, dp(3)); form.addView(caption);
        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, values);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item); spinner.setAdapter(adapter); form.addView(spinner);
        return spinner;
    }
    private LinearLayout bodyRows;

    /** «Evolución de Salve»: la versión actual primero y las anteriores como registro. */
    private void updateBodies() {
        if (bodyRows == null||!owner()) return;
        bodyRows.removeAllViews();
        String active = salve.avatar.AvatarBodyVersions.selected(this);
        for (salve.avatar.AvatarBodyVersions.Version version : salve.avatar.AvatarBodyVersions.all()) {
            boolean on = version.id.equals(active);
            bodyRows.addView(makeButton((on ? "✓ " : "") + version.name + " · " + version.approved, () -> {
                try{salve.avatar.AvatarBodyVersions.select(this,version.id);updateBodies();toast("Versión guardada: "+version.name);}
                catch(RuntimeException failure){toast("No se pudo confirmar la versión guardada.");}
            }));
            bodyRows.addView(label(version.note, 13, on ? 0xFF9FE6F0 : 0xFF8FA6B5));
        }
    }

    private void updateWardrobe() {
        if (wardrobeRows == null||!owner()) return;
        wardrobeRows.removeAllViews();
        if (!wardrobe.lastError().isEmpty()) wardrobeRows.addView(label(wardrobe.lastError(), 14, 0xFFE7B59D));
        for (AvatarDesignSpec design : wardrobe.list()) {
            String title=design.name+(wardrobe.savedSelection().id.equals(design.id)?" · Selección guardada":"")+(wardrobe.selected().id.equals(design.id)?" · Presentación prevista":"");
            wardrobeRows.addView(label(title, 15, 0xFFD9E7EB));
            if (AvatarDesignSpec.isBundled(design.id)) {
                button(wardrobeRows, "Vestir", () -> executeWardrobe(AvatarDesignRequest.select(design.id)));
                continue;
            }
            row(wardrobeRows, "Vestir", () -> executeWardrobe(AvatarDesignRequest.select(design.id)),
                    "Eliminar", () -> confirmDelete(design));
        }
        updateStatus();
    }
    private void confirmDelete(AvatarDesignSpec design){
        if(!live()||AvatarDesignSpec.isBundled(design.id))return;
        showPrivate(new AlertDialog.Builder(this).setTitle("Eliminar diseño local")
            .setMessage("¿Eliminar sólo «"+design.name+"» del armario?")
            .setPositiveButton("Eliminar",(d,w)->{if(live())executeWardrobe(AvatarDesignRequest.delete(design.id));})
            .setNegativeButton("Cancelar",null).create());
    }
    private void chooseColor() {
        int[] colors = {0xFF15CCC8, 0xFF9A86E8, 0xFFE19CAD, 0xFF609EE8, 0xFFE1B36C};
        showPrivate(new AlertDialog.Builder(this).setTitle("Color de la manta")
                .setItems(new String[]{"Turquesa", "Lavanda", "Rosa", "Azul", "Ámbar"}, (d, i) ->
                        {if(live())store.change(s -> s.wear(s.getOutfit(), colors[i], s.getPattern()));})
                .setNegativeButton("Cancelar", null).create());
    }
    private void showOverlay() {
        if(!live())return;
        if (!Settings.canDrawOverlays(this)) {
            returningFromOverlaySettings = true;
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (RuntimeException e) { returningFromOverlaySettings = false; toast("No pude abrir el permiso de superposición."); }
            return;
        }
        showPrivate(new AlertDialog.Builder(this).setTitle("Mostrar sobre otras apps").setMessage("¿Solicitar el inicio del personaje flotante en esta sesión?")
            .setPositiveButton("Mostrar",(d,w)->{if(live())startOverlay();}).setNegativeButton("Cancelar",null).create());
    }
    private void startOverlay() {
        if(!live()||!Settings.canDrawOverlays(this))return;
        try {
            Intent intent = new Intent(this, BurbujaFlotanteService.class).putExtra("salve_owner_generation",ownerGeneration);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent); else startService(intent);
            toast("Inicio del personaje flotante solicitado. Android aún debe mostrarlo.");
        } catch (RuntimeException e) { toast("Android no permitió iniciar el personaje flotante. Revisa el permiso."); }
    }
    @Override protected void onResume() {
        super.onResume();
        if(!owner()||store==null){finish();return;}
        active=true;main.post(monitor);
        store.addListener(changed);
        wardrobe.addListener(wardrobeChanged);
        AvatarMotionController.get().addListener(changed);
        avatar.setAnimationEnabled(true);
        updateStatus();
        updateWardrobe();
        if (returningFromOverlaySettings) {
            returningFromOverlaySettings = false;
            if (Settings.canDrawOverlays(this)) toast("Permiso concedido. Pulsa Mostrar sobre otras apps para iniciar.");
            else toast("Puedes usar la habitación sin activar la superposición.");
        }
    }
    @Override protected void onPause() {
        active=false;epoch++;main.removeCallbacks(monitor);closeDialogs();
        if(avatar!=null)avatar.setAnimationEnabled(false);if(store!=null)store.removeListener(changed);if(wardrobe!=null)wardrobe.removeListener(wardrobeChanged);
        AvatarMotionController.get().removeListener(changed);super.onPause();
    }
    @Override protected void onDestroy(){active=false;epoch++;main.removeCallbacksAndMessages(null);closeDialogs();super.onDestroy();}
    private void updateStatus() {
        if (status == null||!owner()) return;
        AvatarState s = store.state();
        status.setText((s.isGoingToSleep() ? "Caminando hacia la cama" : AvatarBodyCue.label(s.getPose()))
                + " · " + wardrobe.selected().name
                + " · " + (s.hasBed() ? "Cama creada" : "Sin cama"));
        if (motionStatus != null) motionStatus.setText(MotionPreferenceStore.get(this).profile().description());
    }
    private TextView label(String value, int size, int color) {
        TextView view = new TextView(this); view.setText(value); view.setTextSize(size); view.setTextColor(color);
        view.setPadding(0, dp(6), 0, dp(10)); return view;
    }
    private void row(LinearLayout parent, String a, Runnable aa, String b, Runnable bb) {
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER); parent.addView(row);
        Button first = makeButton(a, aa), second = makeButton(b, bb);
        row.addView(first, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(second, new LinearLayout.LayoutParams(0, -2, 1));
    }
    private void button(LinearLayout parent, String text, Runnable action) { parent.addView(makeButton(text, action)); }
    private Button makeButton(String text, Runnable action) {
        Button button = new Button(this); button.setText(text); button.setAllCaps(false); button.setMinHeight(dp(48));
        button.setOnClickListener(v->{if(live())action.run();else finish();}); return button;
    }
    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private void toast(String text) { if(live())Toast.makeText(this,text,Toast.LENGTH_SHORT).show(); }
}
