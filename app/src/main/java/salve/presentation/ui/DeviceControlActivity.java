package salve.presentation.ui;

import android.Manifest;
import android.accessibilityservice.AccessibilityService;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import salve.core.GestorConectividad;
import salve.devices.BluetoothInspector;
import salve.core.devicecontrol.AppActionCommand;
import salve.core.devicecontrol.PanelProposalGate;
import salve.core.identity.IdentityManager;
import salve.core.identity.SessionIdentity;
import salve.devices.LocalServiceBrowser;
import salve.devices.PhoneActions;
import salve.devices.WhatsAppDraft;
import salve.services.SalveAccessibilityService;
import salve.services.MobileWorkspaceService;
import salve.core.text.FastText;

/** Visible, user-operated access to Android actions and compatible nearby device services. */
public final class DeviceControlActivity extends Activity {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("(?:mi |la )?(?:madre|mama|mami)");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("(?:mi |el )?(?:padre|papa|papi)");

    private static final int REQUEST_BLUETOOTH = 81;
    private static final int REQUEST_CONTACTS = 82;
    private static final int REQUEST_CALL = 83;
    private final PanelProposalGate proposals=new PanelProposalGate();
    private final PanelProposalGate scans=new PanelProposalGate();
    private long panelOwner=-1;
    private final android.os.Handler guardHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable sessionWatch=new Runnable(){@Override public void run(){
        if(!visible)return;
        if(owner()<0){finish();return;}
        if(discovery!=null&&!discoveryCurrent()){scans.clear();discovery=null;discoveredNetwork=null;localBrowser.close();localServices.removeAllViews();wifiStatus.setText("Búsqueda caducada o cambió la red. Inicia otra.");}
        guardHandler.postDelayed(this,500L);
    }};
    private PanelProposalGate.Proposal bluetoothPermission;
    private PanelProposalGate.Proposal discovery;
    private Network discoveredNetwork;
    private long bluetoothGeneration=-1;
    private boolean initialIntent;
    private final List<AlertDialog> dialogs=new ArrayList<>();
    private LinearLayout content;
    private LinearLayout localServices;
    private TextView screenStatus;
    private TextView appStatus;
    private TextView drivingStatus;
    private TextView bluetoothStatus;
    private TextView wifiStatus;
    private TextView networkStatus;
    private Button controlToggle;
    private BluetoothInspector bluetooth;
    private LocalServiceBrowser localBrowser;
    private boolean visible;

    public static final String EXTRA_PANEL = "open_mobile_panel";
    public static final String EXTRA_PHONE = "whatsapp_phone";
    public static final String EXTRA_MESSAGE = "whatsapp_message";
    public static final String EXTRA_DIRECT_DRAFT = "whatsapp_direct_draft";
    /** Nombre o número que el usuario pidió llamar; siempre se confirma en pantalla. */
    public static final String EXTRA_CALL = "call_target";
    /** Contacto nombrado para un borrador de WhatsApp; se elige y se revisa en pantalla. */
    public static final String EXTRA_WHATSAPP_CONTACT = "whatsapp_contact";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        panelOwner=rawOwner();
        if(owner()<0){android.widget.Toast.makeText(this,"Verifica al propietario en Salve antes de abrir el panel.",android.widget.Toast.LENGTH_LONG).show();finish();return;}
        initialIntent=state==null;
        if(!initialIntent)setIntent(new Intent(this,DeviceControlActivity.class));
        setTitle("Móvil y dispositivos");
        ScrollView scroll = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(16), dp(20), dp(32));
        scroll.addView(content);
        setContentView(scroll);

        title("Móvil y dispositivos");
        text("Abre aplicaciones, prepara mensajes y consulta dispositivos compatibles. Las consultas Bluetooth y Wi-Fi se cierran al salir; el panel flotante continúa hasta que lo cierres.");
        section("Panel flotante de Salve");
        text("Una mini ventana para buscar en la web, leer la pantalla y revisar acciones sobre la app abierta. Puedes moverla, minimizarla, pausarla y cerrarla. Necesita Mostrar sobre otras apps.");
        button("Abrir panel flotante", () -> openWorkspace(""));
        button("Abrir buscador en mini ventana", () -> openWorkspace(salve.core.web.WebSearchSettings.lastUrl(this)));
        button("Cerrar panel flotante", () -> stopService(new Intent(this, MobileWorkspaceService.class)));
        section("Aplicaciones y mensajes");
        button("Abrir una aplicación", this::chooseApp);
        button("Preparar borrador en WhatsApp", this::composeWhatsApp);
        appStatus = text("WhatsApp abrirá el destinatario y el texto que revises. El envío se realiza dentro de WhatsApp.");

        section("Modo conducción · Android Auto");
        text("La conexión activa un perfil de voz breve y muestra un acceso para hablar. No abre el micrófono en segundo plano ni crea un icono en la pantalla del coche.");
        drivingStatus = text(salve.core.driving.DrivingModeManager.get(this).description());
        button("Activar o desactivar modo conducción", () -> {
            salve.core.driving.DrivingModeManager mode = salve.core.driving.DrivingModeManager.get(this);
            mode.setEnabled(!mode.isEnabled());
            drivingStatus.setText(mode.description());
        });
        button("Hablar con Salve", () -> {
            Intent voice = new Intent(this, MainActivity.class)
                    .setAction(salve.core.voice.AssistantLaunch.ACTION_VOICE_COMMAND)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(voice);
        });

        section("Controles de pantalla");
        screenStatus = text("");
        button("Configurar accesibilidad", () -> openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS, screenStatus));
        controlToggle = button("Activar controles", () -> {
            SalveAccessibilityService.setControlEnabled(this, !SalveAccessibilityService.isControlEnabled(this));
            updateScreenStatus();
        });
        button("Atrás", () -> globalAction(AccessibilityService.GLOBAL_ACTION_BACK));
        button("Pantalla de inicio", () -> globalAction(AccessibilityService.GLOBAL_ACTION_HOME));

        section("Bluetooth");
        text("Elige un dispositivo ya emparejado. El inspector consulta servicios BLE y, si existen, batería, temperatura y humedad estándar. Otros controles requieren un adaptador específico del dispositivo.");
        button("Emparejar en ajustes de Android", () -> openSettings(Settings.ACTION_BLUETOOTH_SETTINGS, bluetoothStatus));
        button("Ver dispositivos emparejados", this::requestPairedDevices);
        button("Desconectar Bluetooth", () -> {
            bluetoothGeneration=-1;bluetooth.disconnect();
            bluetoothStatus.setText("Conexión Bluetooth de Salve cerrada.");
        });
        bluetoothStatus = text("Sin conexión Bluetooth de Salve.");

        section("Servicios de la red Wi-Fi");
        text("Busca servicios web que otros dispositivos anuncien en esta red. Selecciona un resultado para revisar y abrir su dirección en el navegador.");
        button("Elegir red Wi-Fi", () -> openSettings(Build.VERSION.SDK_INT >= 29
                ? Settings.Panel.ACTION_WIFI : Settings.ACTION_WIFI_SETTINGS, wifiStatus));
        button("Buscar servicios Wi-Fi (12 s)", this::discoverLocalServices);
        button("Detener búsqueda", () -> {
            scans.clear();discovery=null;discoveredNetwork=null;localBrowser.close();localServices.removeAllViews();
            wifiStatus.setText("Búsqueda y consultas pendientes detenidas.");
        });
        wifiStatus = text("Sin búsqueda activa.");
        localServices = new LinearLayout(this);
        localServices.setOrientation(LinearLayout.VERTICAL);
        content.addView(localServices);
        section("Estado de conexión");
        networkStatus = text("");
        button("Actualizar estado", () -> networkStatus.setText(new GestorConectividad(this).analizarEntorno()));
        button("Volver a Salve", this::finish);

        bluetooth = new BluetoothInspector(this, new BluetoothInspector.Listener() {
            @Override public void onStatus(String status) { if (bluetoothCurrent()) bluetoothStatus.setText(status); }
            @Override public void onServices(List<String> serviceIds) {
                if (!bluetoothCurrent()) return;
                bluetoothStatus.setText("Servicios consultados: " + serviceIds.size());
                show(new AlertDialog.Builder(DeviceControlActivity.this).setTitle("Servicios BLE del dispositivo")
                        .setMessage(serviceIds.isEmpty() ? "El dispositivo no expone servicios GATT."
                                : "Identificadores anunciados:\n" + join(serviceIds, "\n")
                                + "\n\nSalve no escribe en servicios desconocidos.")
                        .setPositiveButton("Cerrar", null).create());
            }
        },this::bluetoothCurrent);
        localBrowser = new LocalServiceBrowser(this, new LocalServiceBrowser.Listener() {
            @Override public void onStatus(String message) { if (discoveryCurrent()) wifiStatus.setText(message); }
            @Override public void onServices(List<LocalServiceBrowser.Service> services) {
                if (!discoveryCurrent()) return;
                localServices.removeAllViews();
                for (LocalServiceBrowser.Service service : services) {
                    Button row = new Button(DeviceControlActivity.this);
                    row.setAllCaps(false);
                    row.setText(service.getName() + " · " + service.getType());
                    final PanelProposalGate.Proposal scan=discovery;
                    row.setOnClickListener(view -> {if(scan==discovery && discoveryCurrent())resolveService(service);});
                    localServices.addView(row, new LinearLayout.LayoutParams(-1, -2));
                }
            }
        });
    }

    private long rawOwner(){
        IdentityManager identity=IdentityManager.get(this);
        SessionIdentity session=identity.session();
        return session.state()==SessionIdentity.State.VERIFIED_CREATOR && identity.privateAccess()?session.generation():-1L;
    }
    private long owner(){long now=rawOwner();return now==panelOwner?now:-1;}
    private PanelProposalGate.Proposal begin(String purpose){return proposals.begin(visible?owner():-1L,IdentityManager.now(),purpose);}
    private boolean current(PanelProposalGate.Proposal p,String purpose){return proposals.current(p,owner(),IdentityManager.now(),purpose,visible&&!isFinishing()&&!isDestroyed());}
    private boolean consume(PanelProposalGate.Proposal p,String purpose){return proposals.consume(p,owner(),IdentityManager.now(),purpose,visible&&!isFinishing()&&!isDestroyed());}
    private boolean bluetoothCurrent(){return visible&&owner()>=0&&owner()==bluetoothGeneration;}
    private Network wifiNetwork(){
        try {ConnectivityManager c=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);if(c==null)return null;
            Network n=c.getActiveNetwork();NetworkCapabilities cap=n==null?null:c.getNetworkCapabilities(n);
            return cap!=null&&cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)?n:null;
        }catch(RuntimeException unavailable){return null;}
    }
    private boolean discoveryCurrent(){return scans.current(discovery,owner(),IdentityManager.now(),"wifi_scan",visible&&!isFinishing()&&!isDestroyed())&&discoveredNetwork!=null&&discoveredNetwork.equals(wifiNetwork());}
    private void processInitialIntent(){
        if(!initialIntent)return;initialIntent=false;
        Intent input=getIntent();setIntent(new Intent(this,DeviceControlActivity.class));
        if(input.getBooleanExtra(EXTRA_PANEL,false)) openWorkspace(input.getStringExtra(MobileWorkspaceService.QUERY),input.getBooleanExtra(MobileWorkspaceService.LIVE,false));
        else if(input.hasExtra(EXTRA_PHONE)){
            try{chooseWhatsApp(WhatsAppDraft.create(input.getStringExtra(EXTRA_PHONE),input.getStringExtra(EXTRA_MESSAGE)));}
            catch(IllegalArgumentException invalid){appStatus.setText(invalid.getMessage());}
        }else if(input.hasExtra(EXTRA_WHATSAPP_CONTACT))startDraftToContact(input.getStringExtra(EXTRA_WHATSAPP_CONTACT),input.getStringExtra(EXTRA_MESSAGE));
        else if(input.hasExtra(EXTRA_CALL))startCall(input.getStringExtra(EXTRA_CALL));
    }
    private void show(AlertDialog dialog){
        if(!visible || owner()<0 || isFinishing()){dialog.dismiss();return;}
        dialogs.add(dialog);dialog.setOnDismissListener(d->dialogs.remove(dialog));
        dialog.show();if(dialog.getWindow()!=null)dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
    }
    private void openWorkspace(String search){openWorkspace(search,false);}
    private void openWorkspace(String search,boolean live){
        if(!visible||owner()<0)return;
        if (!Settings.canDrawOverlays(this)) {
            // System permission is not a request to resume an old search/panel.
            appStatus.setText("Concede el permiso y vuelve a pulsar Abrir panel; no se conserva la solicitud anterior.");
            try { startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))); }
            catch (RuntimeException unavailable) { appStatus.setText("Abre Ajustes → Aplicaciones → Acceso especial → Mostrar sobre otras apps y activa Salve."); }
            return;
        }
        boolean opened=live?salve.core.web.SearchLive.resume(this):MobileWorkspaceService.open(this,search==null?"":search);
        appStatus.setText(opened ? "Panel solicitado. La notificación permite cerrarlo en cualquier momento."
                : "Android no permitió abrir el panel flotante. Revisa el permiso Mostrar sobre otras apps.");
    }
    @Override protected void onResume(){
        super.onResume();if(content==null||owner()<0){finish();return;}
        visible=true;guardHandler.removeCallbacks(sessionWatch);guardHandler.post(sessionWatch);updateScreenStatus();
        if(drivingStatus!=null)drivingStatus.setText(salve.core.driving.DrivingModeManager.get(this).description());
        networkStatus.setText(new GestorConectividad(this).analizarEntorno());processInitialIntent();
    }
    @Override protected void onStop(){
        visible=false;guardHandler.removeCallbacks(sessionWatch);proposals.clear();scans.clear();bluetoothPermission=null;bluetoothGeneration=-1;discovery=null;discoveredNetwork=null;
        for(AlertDialog dialog:new ArrayList<>(dialogs))dialog.dismiss();dialogs.clear();
        if(bluetooth!=null)bluetooth.disconnect();if(localBrowser!=null)localBrowser.close();
        if(bluetoothStatus!=null)bluetoothStatus.setText("Conexión cerrada al salir del panel.");
        if(wifiStatus!=null)wifiStatus.setText("Búsqueda detenida al salir del panel. Puedes iniciarla de nuevo.");
        if(localServices!=null)localServices.removeAllViews();
        if(appStatus!=null)appStatus.setText("Las solicitudes anteriores han caducado al salir del panel. Vuelve a solicitar la acción.");
        super.onStop();
    }

    private void chooseApp() {
        PanelProposalGate.Proposal p=begin("open_app");if(p==null)return;
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> resolved = getPackageManager().queryIntentActivities(launcher, 0);
        Map<String, String> labels = new LinkedHashMap<>();
        for (ResolveInfo info : resolved) {
            if (info.activityInfo != null && info.activityInfo.exported && info.activityInfo.enabled
                    && !getPackageName().equals(info.activityInfo.packageName)) {
                labels.put(info.activityInfo.packageName, info.loadLabel(getPackageManager()).toString());
            }
        }
        List<String> packages = new ArrayList<>(labels.keySet());
        Collections.sort(packages, Comparator.comparing(labels::get, String.CASE_INSENSITIVE_ORDER));
        if (packages.isEmpty()) { appStatus.setText("Android no devolvió aplicaciones disponibles para abrir."); return; }
        String[] choices = new String[packages.size()];
        for (int i = 0; i < packages.size(); i++) choices[i] = labels.get(packages.get(i)) + "\n" + packages.get(i);
        show(new AlertDialog.Builder(this).setTitle("Elige una aplicación")
                .setItems(choices, (dialog, index) -> {
                    if(!consume(p,"open_app"))return;
                    String selected = packages.get(index);
                    Intent launch = getPackageManager().getLaunchIntentForPackage(selected);
                    if (launch == null) { appStatus.setText("La aplicación elegida ya no está disponible."); return; }
                    try { startActivity(launch); appStatus.setText("Apertura solicitada: " + labels.get(selected) + "."); }
                    catch (RuntimeException error) { appStatus.setText("Android no permitió abrir esa aplicación."); }
                }).setNegativeButton("Cancelar", (d,w)->proposals.cancel(p)).setOnCancelListener(d->proposals.cancel(p)).create());
    }

    private void composeWhatsApp() {
        // Los borradores iniciados manualmente siguen teniendo su revisión habitual.
        PanelProposalGate.Proposal p=begin("compose");
        if(p==null)return;
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(8), dp(20), 0);
        EditText phone = new EditText(this);
        phone.setHint("Número internacional: +34123456789");
        phone.setInputType(InputType.TYPE_CLASS_PHONE);
        phone.setSaveEnabled(false);
        phone.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        EditText message = new EditText(this);
        message.setHint("Texto exacto del mensaje");
        message.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        message.setMinLines(3);
        message.setMaxLines(7);
        message.setSaveEnabled(false);
        message.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        form.addView(phone); form.addView(message);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Borrador de WhatsApp")
                .setView(form).setPositiveButton("Revisar", null).setNegativeButton("Cancelar", (d,w)->proposals.cancel(p)).setOnCancelListener(d->proposals.cancel(p)).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            if(!current(p,"compose")){dialog.dismiss();return;}
            try {
                WhatsAppDraft draft = WhatsAppDraft.create(phone.getText().toString(), message.getText().toString());
                if(!consume(p,"compose")){dialog.dismiss();return;}
                dialog.dismiss();
                chooseWhatsApp(draft);
            } catch (IllegalArgumentException error) { message.setError(error.getMessage()); }
        }));
        show(dialog);
    }

    private void chooseWhatsApp(WhatsAppDraft draft) {
        PanelProposalGate.Proposal p=begin("choose_draft_app");if(p==null)return;
        List<String> packages = new ArrayList<>();
        List<String> names = new ArrayList<>();
        if (installed("com.whatsapp")) { packages.add("com.whatsapp"); names.add("WhatsApp"); }
        if (installed("com.whatsapp.w4b")) { packages.add("com.whatsapp.w4b"); names.add("WhatsApp Business"); }
        if (packages.isEmpty()) { appStatus.setText("No se encuentra WhatsApp ni WhatsApp Business instalado."); return; }
        if (packages.size() == 1) {if(consume(p,"choose_draft_app"))reviewDraft(draft, packages.get(0), names.get(0));}
        else show(new AlertDialog.Builder(this).setTitle("¿Qué WhatsApp quieres usar?")
                .setItems(names.toArray(new String[0]), (dialog, which) -> {if(consume(p,"choose_draft_app"))reviewDraft(draft, packages.get(which), names.get(which));})
                .setNegativeButton("Cancelar", (d,w)->proposals.cancel(p)).setOnCancelListener(d->proposals.cancel(p)).create());
    }

    private boolean installed(String packageName) {
        try { return getPackageManager().getApplicationInfo(packageName, 0).enabled; }
        catch (PackageManager.NameNotFoundException error) { return false; }
    }

    private void reviewDraft(WhatsAppDraft draft, String packageName, String appName) {
        PanelProposalGate.Proposal p=begin("review_draft");if(p==null)return;
        show(new AlertDialog.Builder(this).setTitle("Revisar borrador")
                .setMessage("Abrir en " + appName + "\nDestinatario: " + draft.getPhone() + "\n\n"
                        + draft.getMessage() + "\n\nComprueba el contacto en WhatsApp antes de pulsar Enviar.")
                .setPositiveButton("Abrir borrador", (dialog, which) -> {
                    if(consume(p,"review_draft")&&installed(packageName))openDraft(draft,packageName,appName);
                    else appStatus.setText("La autorización o la aplicación cambió. Revisa el borrador de nuevo.");
                }).setNegativeButton("Cancelar", (d,w)->proposals.cancel(p)).setOnCancelListener(d->proposals.cancel(p)).create());
    }

    private void openDraft(WhatsAppDraft draft, String packageName, String appName) {
        if(!visible||owner()<0)return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(draft.getUrl())).setPackage(packageName));
            appStatus.setText("Apertura del borrador solicitada a " + appName
                    + ". Comprueba destinatario y contenido en WhatsApp. No se ha enviado.");
        } catch (RuntimeException error) {
            appStatus.setText("No se pudo abrir el borrador en " + appName + ".");
        }
    }

    private void updateScreenStatus() {
        boolean connected = SalveAccessibilityService.getInstance() != null;
        boolean enabled = SalveAccessibilityService.isControlEnabled(this);
        screenStatus.setText(!connected ? "Activa Sistema Motor de Salve en Accesibilidad para usar los controles."
                : enabled ? "Servicio conectado y controles activados." : "Servicio conectado. Los controles están pausados.");
        controlToggle.setText(enabled ? "Pausar controles de pantalla" : "Activar controles de pantalla");
    }

    private void globalAction(int action) {
        SalveAccessibilityService service = SalveAccessibilityService.getInstance();
        if (service == null) { screenStatus.setText("Primero activa el servicio en Accesibilidad."); return; }
        boolean accepted = service.ejecutarAccionGlobal(action);
        screenStatus.setText(accepted ? "Android aceptó la acción de navegación."
                : "Android no aceptó la acción. Comprueba que los controles estén activos y el móvil desbloqueado.");
    }

    private void requestPairedDevices() {
        if(!visible||owner()<0)return;
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            bluetoothPermission=begin("bluetooth_permission");if(bluetoothPermission!=null)requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, REQUEST_BLUETOOTH);
            return;
        }
        showPairedDevices();
    }
    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if(!visible||owner()<0)return;
        if(requestCode==REQUEST_CONTACTS){
            appStatus.setText("Permiso de contactos actualizado. Vuelve a solicitar el contacto, el borrador o la llamada; no se conserva la anterior orden.");return;
        }
        if(requestCode==REQUEST_CALL){appStatus.setText("No se realizará ninguna llamada desde este permiso. Solicita el marcador nuevamente.");return;}
        if(requestCode==REQUEST_BLUETOOTH){
            PanelProposalGate.Proposal p=bluetoothPermission;bluetoothPermission=null;
            if(consume(p,"bluetooth_permission")&&permissions.length==1&&Manifest.permission.BLUETOOTH_CONNECT.equals(permissions[0])&&results.length==1&&results[0]==PackageManager.PERMISSION_GRANTED)showPairedDevices();
            else bluetoothStatus.setText("Permiso actualizado o solicitud caducada. Pulsa Ver dispositivos emparejados de nuevo.");
        }
    }

    /** Borrador pedido por voz a un contacto: buscar → (elegir) → revisar → abrir en WhatsApp. Nunca envía. */
    private void startDraftToContact(String name, String body) {
        if (!visible||owner()<0||name == null || name.trim().isEmpty() || body == null || body.trim().isEmpty()) return;
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            proposals.clear();appStatus.setText("Concede acceso y vuelve a solicitar ese borrador; no se guarda el texto.");
            requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, REQUEST_CONTACTS);
            return;
        }
        resolveDraftContact(name.trim(), body);
    }

    private void resolveDraftContact(String name, String body) {
        PanelProposalGate.Proposal p=begin("draft_contact");if(p==null)return;
        PhoneActions.ContactLookup lookup = PhoneActions.findContacts(this, name);
        if (!reportContactLookup(lookup)) return;
        List<PhoneActions.Contact> found = lookup.contacts;
        if (found.isEmpty()) {
            // If the user says "mi madre", the address book may store "Mami".
            // Search common labels without allowing the LLM to guess a contact
            // or the app to send anything. Ambiguous matches still require a tap.
            String family = FastText.stripMarks(java.text.Normalizer.normalize(name.toLowerCase(java.util.Locale.ROOT),
                    java.text.Normalizer.Form.NFD)).trim();
            String[] alternatives = null;
            if (REGEX_1.matcher(family).matches())
                alternatives = new String[] {"mami", "mama", "madre"};
            else if (REGEX_2.matcher(family).matches())
                alternatives = new String[] {"papi", "papa", "padre"};
            if (alternatives != null) {
                Map<String, PhoneActions.Contact> unique = new LinkedHashMap<>();
                for (String variant : alternatives) {
                    PhoneActions.ContactLookup alternative = PhoneActions.findContacts(this, variant);
                    if (!reportContactLookup(alternative)) return;
                    for (PhoneActions.Contact candidate : alternative.contacts)
                        unique.putIfAbsent(candidate.number, candidate);
                }
                found = new ArrayList<>(unique.values());
            }
        }
        if (found.isEmpty()) { appStatus.setText("No encuentro a «" + name + "» en tus contactos."); return; }
        final List<PhoneActions.Contact> options = found;
        if (options.size() == 1) { if(consume(p,"draft_contact"))draftFor(options.get(0), body); return; }
        String[] choices = new String[options.size()];
        for (int i = 0; i < choices.length; i++) choices[i] = options.get(i).describe();
        show(new AlertDialog.Builder(this).setTitle("¿A quién le escribo?")
                .setItems(choices, (d, which) -> {if(consume(p,"draft_contact"))draftFor(options.get(which), body);})
                .setNegativeButton("Cancelar", (d,w)->proposals.cancel(p)).setOnCancelListener(d->proposals.cancel(p)).create());
    }

    private void draftFor(PhoneActions.Contact contact, String body) {
        String international = WhatsAppDraft.internationalOrNull(contact.number);
        if (international == null) {
            String local = WhatsAppDraft.localNumberOrNull(contact.number);
            if (local != null) international = toE164(local);
        }
        if (international == null) {
            appStatus.setText("Elige o corrige un único número internacional de " + contact.name
                    + " en Contactos; no uniré alternativas, extensiones ni separadores ambiguos.");
            return;
        }
        try { chooseWhatsApp(WhatsAppDraft.create(international, body)); }
        catch (IllegalArgumentException invalid) { appStatus.setText(invalid.getMessage()); }
    }

    /** Número local de la agenda → +código del país de la SIM (o de la red, o del idioma del móvil). */
    private String toE164(String number) {
        String iso = "";
        try {
            android.telephony.TelephonyManager telephony = (android.telephony.TelephonyManager) getSystemService(TELEPHONY_SERVICE);
            if (telephony != null) iso = telephony.getSimCountryIso();
            if ((iso == null || iso.isEmpty()) && telephony != null) iso = telephony.getNetworkCountryIso();
        } catch (RuntimeException unavailable) { iso = ""; }
        if (iso == null || iso.isEmpty()) iso = java.util.Locale.getDefault().getCountry();
        if (iso == null || iso.isEmpty()) return null;
        String e164 = android.telephony.PhoneNumberUtils.formatNumberToE164(number, iso.toUpperCase(java.util.Locale.ROOT));
        return WhatsAppDraft.internationalOrNull(e164);
    }

    /** Llamada pedida por el usuario: contacto → (elegir) → confirmar → llamar. */
    private void startCall(String target) {
        if (!visible||owner()<0||target == null || target.trim().isEmpty()) return;
        String clean = target.trim();
        if (AppActionCommand.isPhoneNumber(clean)) { confirmCall(new PhoneActions.Contact(clean, clean, "")); return; }
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            proposals.clear();appStatus.setText("Concede acceso y vuelve a solicitar la llamada; no se guarda el contacto.");
            requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, REQUEST_CONTACTS);
            return;
        }
        resolveCall(clean);
    }

    private void resolveCall(String name) {
        PanelProposalGate.Proposal p=begin("call_contact");if(p==null)return;
        PhoneActions.ContactLookup lookup = PhoneActions.findContacts(this, name);
        if (!reportContactLookup(lookup)) return;
        List<PhoneActions.Contact> found = lookup.contacts;
        if (found.isEmpty()) { appStatus.setText("No encuentro a «" + name + "» en tus contactos."); return; }
        if (found.size() == 1) { if(consume(p,"call_contact"))confirmCall(found.get(0)); return; }
        String[] choices = new String[found.size()];
        for (int i = 0; i < choices.length; i++) choices[i] = found.get(i).describe();
        show(new AlertDialog.Builder(this).setTitle("¿A quién llamo?")
                .setItems(choices, (d, which) -> {if(consume(p,"call_contact"))confirmCall(found.get(which));})
                .setNegativeButton("Cancelar", (d,w)->proposals.cancel(p)).setOnCancelListener(d->proposals.cancel(p)).create());
    }

    private boolean reportContactLookup(PhoneActions.ContactLookup result) {
        if (result.status == PhoneActions.ContactLookup.Status.OK) return true;
        appStatus.setText(result.status == PhoneActions.ContactLookup.Status.PERMISSION_DENIED
                ? "No tengo permiso vigente para consultar Contactos. No he seleccionado ningún número."
                : "No se pudo consultar la agenda. No sé si el contacto existe.");
        return false;
    }

    private void confirmCall(PhoneActions.Contact contact) {
        String normalized=WhatsAppDraft.singleNumberOrNull(contact.number);
        if (normalized == null) {
            appStatus.setText("Selecciona o corrige un único número sin alternativas ni extensiones antes de llamar.");
            return;
        }
        PhoneActions.Contact reviewed=new PhoneActions.Contact(contact.name,normalized,contact.label);
        PanelProposalGate.Proposal p=begin("review_call");if(p==null)return;
        show(new AlertDialog.Builder(this).setTitle("¿Abrir marcador para " + contact.name + "?")
                .setMessage(reviewed.number + (reviewed.label.isEmpty() ? "" : " · " + reviewed.label))
                .setPositiveButton("Abrir marcador", (d,w)->{if(consume(p,"review_call"))dial(reviewed);else appStatus.setText("La solicitud de llamada caducó.");})
                .setNegativeButton("Cancelar", (d,w)->{proposals.cancel(p);appStatus.setText("Llamada cancelada.");})
                .setOnCancelListener(d->proposals.cancel(p)).create());
    }

    /** Sin permiso de llamada: abre el marcador con el número puesto; el usuario pulsa llamar. */
    private void dial(PhoneActions.Contact contact) {
        if(!visible||owner()<0)return;
        try {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", contact.number, null)));
            appStatus.setText("He abierto el marcador con el número de " + contact.name + ". Pulsa llamar para hacerla.");
        } catch (ActivityNotFoundException unavailable) { appStatus.setText("Este dispositivo no puede hacer llamadas."); }
    }

    private void showPairedDevices() {
        PanelProposalGate.Proposal p=begin("select_bluetooth");if(p==null)return;
        try {
            BluetoothManager manager = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
            BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
            if (adapter == null) { bluetoothStatus.setText("Bluetooth no está disponible."); return; }
            if (!adapter.isEnabled()) { bluetoothStatus.setText("Activa Bluetooth en los ajustes de Android."); return; }
            List<BluetoothDevice> devices = new ArrayList<>(adapter.getBondedDevices());
            if (devices.isEmpty()) { bluetoothStatus.setText("No hay dispositivos emparejados. Empareja uno en los ajustes de Android."); return; }
            String[] choices = new String[devices.size()];
            for (int i = 0; i < choices.length; i++) {
                BluetoothDevice device = devices.get(i);
                choices[i] = (device.getName() == null ? "Sin nombre" : device.getName()) + "\n" + device.getAddress();
            }
            show(new AlertDialog.Builder(this).setTitle("Consultar dispositivo emparejado")
                    .setItems(choices, (dialog,which)->{
                        if(!consume(p,"select_bluetooth"))return;
                        BluetoothDevice device=devices.get(which);
                        PanelProposalGate.Proposal selected=begin("confirm_bluetooth");if(selected==null)return;
                        show(new AlertDialog.Builder(this).setTitle("Conectar para consultar")
                                .setMessage(choices[which]+"\n\nConsultar servicios BLE y batería estándar, si están disponibles.")
                                .setPositiveButton("Conectar",(d,w)->{
                                    if(!consume(selected,"confirm_bluetooth"))return;
                                    try{
                                        BluetoothManager current=(BluetoothManager)getSystemService(BLUETOOTH_SERVICE);
                                        BluetoothAdapter active=current==null?null:current.getAdapter();
                                        if(active==null||!active.isEnabled()||!active.getBondedDevices().contains(device)||device.getBondState()!=BluetoothDevice.BOND_BONDED){bluetoothStatus.setText("El dispositivo ya no está emparejado. Elige de nuevo.");return;}
                                        bluetoothGeneration=owner();bluetooth.connect(device);
                                    }catch(RuntimeException revoked){bluetoothStatus.setText("Permiso o emparejamiento no vigente.");}
                                }).setNegativeButton("Cancelar",(d,w)->proposals.cancel(selected)).setOnCancelListener(d->proposals.cancel(selected)).create());
                    }).setNegativeButton("Cancelar",(d,w)->proposals.cancel(p)).setOnCancelListener(d->proposals.cancel(p)).create());
        } catch (SecurityException error) { bluetoothStatus.setText("Falta permiso Bluetooth o ha sido revocado."); }
        catch (RuntimeException error) { bluetoothStatus.setText("Android no pudo consultar los dispositivos Bluetooth."); }
    }

    private void discoverLocalServices() {
        Network network=wifiNetwork();
        if(network==null){wifiStatus.setText("Conecta el móvil a la red Wi-Fi de tus dispositivos antes de buscar.");return;}
        localBrowser.close();localServices.removeAllViews();
        discovery=scans.begin(owner(),IdentityManager.now(),"wifi_scan");discoveredNetwork=network;
        if(discoveryCurrent())localBrowser.start();
    }

    private void resolveService(LocalServiceBrowser.Service service){
        if(!discoveryCurrent())return;
        PanelProposalGate.Proposal p=begin("open_service");if(p==null)return;
        final PanelProposalGate.Proposal scan=discovery;final Network network=discoveredNetwork;
        wifiStatus.setText("Consultando dirección de "+service.getName()+"…");
        localBrowser.resolve(service,new LocalServiceBrowser.Resolution(){
            private boolean authorized(){return current(p,"open_service")&&scan==discovery&&discoveryCurrent()&&network.equals(wifiNetwork());}
            @Override public void onResolved(String url){
                if(!authorized())return;
                wifiStatus.setText("Dirección resuelta: "+url);
                show(new AlertDialog.Builder(DeviceControlActivity.this).setTitle("Abrir servicio elegido")
                        .setMessage(service.getName()+"\n"+url+"\n\nLa dirección local no verifica la identidad del equipo. Ábrela solo si reconoces este destino.")
                        .setPositiveButton("Abrir navegador",(d,w)->{
                            if(!authorized()||!consume(p,"open_service")||!localBrowser.consumeResolved(service,url)){wifiStatus.setText("La selección caducó o cambió. Busca y confirma de nuevo.");return;}
                            try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}
                            catch(RuntimeException error){wifiStatus.setText("No hay un navegador disponible para esa dirección.");}
                        }).setNegativeButton("Cancelar",(d,w)->proposals.cancel(p)).setOnCancelListener(d->proposals.cancel(p)).create());
            }
            @Override public void onError(String message){if(authorized())wifiStatus.setText(message);}
        });
    }

    private void openSettings(String action, TextView status) {
        try { startActivity(new Intent(action)); }
        catch (ActivityNotFoundException error) { status.setText("Estos ajustes no están disponibles en este dispositivo."); }
        catch (SecurityException error) { status.setText("Android no permite abrir estos ajustes."); }
    }

    private void title(String value) {
        TextView view = text(value);
        view.setTextSize(26);
        view.setTypeface(null, Typeface.BOLD);
    }

    private void section(String value) {
        TextView view = text(value);
        view.setTextSize(20);
        view.setTypeface(null, Typeface.BOLD);
        view.setPadding(0, dp(22), 0, dp(4));
    }

    private TextView text(String value) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(16);
        view.setPadding(0, dp(4), 0, dp(8));
        content.addView(view, new LinearLayout.LayoutParams(-1, -2));
        return view;
    }

    private Button button(String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setMinHeight(dp(48));
        button.setOnClickListener(view -> {if(visible&&owner()>=0){proposals.clear();action.run();}else finish();});
        content.addView(button, new LinearLayout.LayoutParams(-1, -2));
        return button;
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private static String join(List<String> strings, String separator) {
        StringBuilder output = new StringBuilder();
        for (String value : strings) { if (output.length() > 0) output.append(separator); output.append(value); }
        return output.toString();
    }
}
