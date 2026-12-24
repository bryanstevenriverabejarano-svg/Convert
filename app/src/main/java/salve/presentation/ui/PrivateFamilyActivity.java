package salve.presentation.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import com.google.gson.JsonObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import salve.core.compute.ComputeHttpTransport;
import salve.core.compute.ComputeNode;
import salve.core.compute.ComputeNodeStore;
import salve.core.privatefamily.FamilyVault;
import salve.core.privatefamily.PrivateLocation;
import salve.core.privatefamily.NodeProfile;

/**
 * Conexión segura con los nodos: perfiles con TLS mutuo (importados por QR o archivo, guardados
 * cifrados en el móvil) y la ubicación del nodo que administras. Sin VPN, sin servicios de terceros
 * y sin comprobaciones en segundo plano: los nodos se ven en la constelación.
 */
public final class PrivateFamilyActivity extends AppCompatActivity {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[A-Za-z0-9_-]{32,256}");

    private static final int BG = 0xFF02060C, CYAN = 0xFF22D3EE, INK = 0xFFE6FBFF, MUTED = 0xFF7DA9B8;
    private final ExecutorService tasks = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private FamilyVault vault;
    private TextView status;
    private LocationListener gps;
    private Runnable gpsGranted, gpsTimeout;

    private final ActivityResultLauncher<String[]> gpsPermission = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                if (Boolean.TRUE.equals(result.get(Manifest.permission.ACCESS_FINE_LOCATION)) && gpsGranted != null) gpsGranted.run();
                else message("Para leer el GPS hace falta ubicación precisa. También puedes escribir las coordenadas.");
                gpsGranted = null;
            });
    private final ActivityResultLauncher<String[]> document = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri == null) return;
                try (InputStream in = getContentResolver().openInputStream(uri); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                    byte[] buffer = new byte[4096]; int count;
                    while ((count = in.read(buffer)) != -1) { if (out.size() + count > 65536) throw new java.io.IOException(); out.write(buffer, 0, count); }
                    register(new String(out.toByteArray(), StandardCharsets.UTF_8));
                } catch (Exception invalid) { message("No se pudo leer el archivo (máximo 64 KB)."); }
            });
    private final Runnable update = new Runnable() { @Override public void run() { render(); handler.postDelayed(this, 2000); } };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE); // perfil y claves fuera de capturas
        getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG);
        vault = new FamilyVault(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(BG);
        root.setPadding(dp(16), dp(18), dp(16), dp(16));
        TextView title = new TextView(this);
        title.setText("CONEXIÓN SEGURA"); title.setTextColor(CYAN); title.setTextSize(15); title.setLetterSpacing(0.18f);
        title.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        root.addView(title);
        status = new TextView(this); status.setTextColor(INK); status.setTextSize(14); status.setPadding(0, dp(8), 0, dp(4));
        root.addView(status);
        TextView about = new TextView(this);
        about.setTextColor(MUTED); about.setTextSize(13); about.setPadding(0, 0, 0, dp(10));
        about.setText("Salve habla con tus nodos por HTTPS con TLS mutuo: el nodo solo acepta el certificado de este móvil "
                + "y Salve solo acepta el del nodo. Sin VPN ni programas extra. En casa usa la dirección local y, si falla, "
                + "la remota (IP pública o DDNS). Salve no envía su ubicación a los nodos.");
        root.addView(about);
        LinearLayout first = row(root);
        button(first, "Importar perfil", () -> OwnerSettingsGate.ensure(this, "Abrir perfiles privados", this::importProfile));
        button(first, "Ubicación de mi nodo", () -> OwnerSettingsGate.ensure(this, "Abrir ubicación privada", this::chooseOwnerNode));
        LinearLayout second = row(root);
        button(second, "Añadir con QR", () -> ComputeNodesDialog.show(this));
        button(second, "Borrar credenciales", this::confirmForget);
        LinearLayout third = row(root);
        button(third, "Ver constelación", () -> OwnerSettingsGate.ensure(this, "Abrir constelación", () -> startActivity(new Intent(this, NodeConstellationActivity.class))));
        button(third, "Cerrar", this::finish);
        button(row(root), "Verificar propietario", () -> OwnerSettingsGate.ensure(this, "Abrir conexión segura", this::render));
        setContentView(root);
        render();
    }

    private void render() {
        if (isDestroyed()) return;
        if (!OwnerSettingsGate.owner(this)) { status.setText("Vista privada. Verifica al propietario para consultar nodos."); return; }
        try {
            FamilyVault.Data data = vault.read();
            List<ComputeNode> nodes = new ComputeNodeStore(this).load();
            if (nodes.isEmpty()) { status.setText("Aún no hay nodos. Abre Salve Nodo en tu PC y escanea su QR con «Añadir con QR»."); return; }
            StringBuilder out = new StringBuilder();
            for (ComputeNode node : nodes) {
                FamilyVault.Credential credential = data.credentials.get(node.id);
                out.append(out.length() == 0 ? "" : "\n").append(node.name).append(" · ")
                        .append(credential == null ? (new ComputeNodeStore(this).requiresProfile(node.id) ? "perfil retirado (en pausa)" : "sin perfil (HTTPS normal)") : "TLS mutuo" + (credential.remote.isEmpty() ? "" : " · local y remota"));
            }
            status.setText(out);
        } catch (RuntimeException unavailable) { status.setText("No se pudo leer la configuración segura"); }
    }

    /** salve-perfil.json desde el almacenamiento: registra el nodo y guarda su certificado cifrado. */
    private void importProfile() {
        document.launch(new String[]{"application/json", "text/plain", "*/*"});
    }

    /** Volver a importar el perfil de un nodo ya registrado (misma dirección) renueva sus certificados. */
    private void register(String raw) {
        try {
            NodeProfile profile = NodeProfile.parse(raw);
            ComputeNodeStore registry = new ComputeNodeStore(this);
            long revision = registry.revision();
            OwnerSettingsGate.confirm(this, "Vincular o renovar perfil seguro",
                    profile.name + "\n" + profile.local + (profile.remote.isEmpty() ? "" : "\nDestino alternativo: " + profile.remote)
                            + "\nEl nodo quedará en pausa y no recibirá envíos hasta una activación posterior.",
                    () -> registry.revision() == revision,
                    () -> registerAuthorized(profile, registry));
        } catch (RuntimeException invalid) { message("El perfil no es válido."); }
    }

    private void registerAuthorized(NodeProfile profile, ComputeNodeStore registry) {
        try {
            ComputeNode existing = null;
            for (ComputeNode candidate : registry.load()) if (candidate.endpoint.equalsIgnoreCase(profile.local)) existing = candidate;
            if (existing != null && !existing.token.equals(profile.token)) {
                // A token rotation must not delete the old record before a replacement is safely registered.
                message("El token cambió. Se conserva el registro anterior. Retíralo de forma explícita si quieres vincular una identidad nueva.");
                return;
            }
            boolean renewed = existing != null;
            ComputeNode node = renewed ? existing : registry.addPaused(profile.name, profile.local, profile.token, true);
            if (renewed) registry.requireProfileAndPause(node.id);
            ComputeHttpTransport.forget(node.id);
            try { vault.edit(data -> data.credentials.put(node.id, profile.credential())); }
            catch (RuntimeException failure) {
                if (!renewed) try { registry.remove(node.id); } catch (RuntimeException cleanup) { /* remains paused and profile-required */ }
                throw failure;
            }
            render();
            message(renewed ? "Perfil renovado. Se conserva el nodo en pausa hasta que lo actives explícitamente."
                    : "Nodo vinculado en pausa. No se habilitaron envíos de datos.");
        } catch (RuntimeException invalid) { message("No se pudo confirmar la renovación. El perfil anterior se conserva si existía y el nodo no se activa."); }
    }

    private void confirmForget() {
        ComputeNodeStore registry = new ComputeNodeStore(this); long revision = registry.revision();
        OwnerSettingsGate.confirm(this, "Retirar credenciales privadas",
                "Se pausan los nodos afectados, se retiran sus certificados locales y se eliminan sus ubicaciones recibidas. "
                        + "No se degrada a HTTPS sin perfil. Los equipos remotos no cambian.",
                () -> registry.revision() == revision, () -> {
                    try {
                        FamilyVault.Data current = vault.read();
                        for (ComputeNode node : registry.load()) if (current.credentials.containsKey(node.id) || registry.requiresProfile(node.id)) {
                            registry.requireProfileAndPause(node.id);
                            ComputeHttpTransport.forget(node.id);
                        }
                        vault.edit(data -> {
                            data.credentials.clear(); data.locations.clear(); data.versions.clear(); data.receivedAt.clear();
                        });
                        render();
                        message("Credenciales privadas retiradas. Los nodos afectados permanecen en pausa.");
                    } catch (RuntimeException failure) {
                        message("No se pudo confirmar toda la retirada. No se activará ningún nodo afectado automáticamente.");
                    }
                });
    }

    private void chooseOwnerNode() {
        List<ComputeNode> registered = new ComputeNodeStore(this).load();
        if (registered.isEmpty()) { message("Añade primero tu nodo en Nodos de cómputo."); return; }
        String[] names = new String[registered.size()];
        for (int i = 0; i < names.length; i++) names[i] = registered.get(i).name;
        new AlertDialog.Builder(this).setTitle("¿Qué nodo administras?")
                .setItems(names, (d, which) -> shareLocation(registered.get(which))).setNegativeButton("Cancelar", null).show();
    }

    /** El dueño de un nodo publica dónde está (estática o una lectura GPS revisada), con su token de ubicación. */
    private void shareLocation(ComputeNode node) {
        LinearLayout form = new LinearLayout(this); form.setOrientation(LinearLayout.VERTICAL); form.setPadding(dp(16), dp(8), dp(16), 0);
        TextView consent = new TextView(this);
        consent.setText("Esta posición la verá Salve en la ficha del nodo. El GPS hace una sola lectura y caduca a los 15 min; "
                + "una posición escrita a mano no caduca. Necesitas el token de ubicación (archivo token-ubicacion del PC).");
        form.addView(consent);
        EditText writer = field(form, "Token de ubicación", true), city = field(form, "Ciudad (opcional)", false),
                zone = field(form, "Zona (opcional)", false), lat = field(form, "Latitud", false), lon = field(form, "Longitud", false);
        final Location[] captured = {null};
        final long viewGeneration = OwnerSettingsGate.generation(this);
        LinearLayout gpsRow = row(form);
        button(gpsRow, "Leer mi GPS una vez", () -> {
            if (!OwnerSettingsGate.sameOwner(this, viewGeneration)) { message("Verifica de nuevo antes de leer el GPS."); return; }
            Runnable action = () -> captureGps(location -> {
                if (!OwnerSettingsGate.sameOwner(this, viewGeneration) || !lat.isAttachedToWindow()) return;
                captured[0] = location;
                lat.setText(String.valueOf(location.getLatitude())); lon.setText(String.valueOf(location.getLongitude()));
                consent.setText("GPS leído (±" + Math.round(location.getAccuracy()) + " m). Revisa y pulsa Compartir.");
            });
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) action.run();
            else { gpsGranted = action; gpsPermission.launch(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}); }
        });
        button(gpsRow, "Introducir manualmente", () -> { stopGps(); captured[0] = null; lat.setText(""); lon.setText("");
            consent.setText("Ubicación manual. Revisa antes de compartir; no caduca automáticamente."); });
        ScrollView scroll = new ScrollView(this); scroll.addView(form);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Ubicación · " + node.name).setView(scroll)
                .setPositiveButton("Compartir", null).setNeutralButton("Retirar", null).setNegativeButton("Cancelar", null).create();
        OwnerSettingsGate.protect(dialog);
        dialog.setOnDismissListener(d -> { stopGps(); gpsGranted = null; captured[0] = null; writer.setText(""); });
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                try {
                    long now = System.currentTimeMillis() / 1000;
                    double latitude = Double.parseDouble(lat.getText().toString().trim()), longitude = Double.parseDouble(lon.getText().toString().trim());
                    Location fix = captured[0];
                    boolean fromGps = fix != null && latitude == fix.getLatitude() && longitude == fix.getLongitude();
                    if (fix != null && !fromGps) { message("La lectura GPS fue editada. Pulsa Introducir manualmente si quieres publicar una ubicación fija."); return; }
                    PrivateLocation location = new PrivateLocation(latitude, longitude, city.getText().toString().trim(), zone.getText().toString().trim(),
                            fromGps ? "gps" : "static", fromGps ? fix.getTime() / 1000 : now, fromGps ? fix.getAccuracy() : 0, now);
                    if (!location.fresh(now)) throw new IllegalArgumentException();
                    publish(node, writer.getText().toString().trim(), location.json(), dialog);
                } catch (Exception invalid) { message("Introduce coordenadas válidas o vuelve a leer el GPS."); }
            });
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> publish(node, writer.getText().toString().trim(), null, dialog));
        });
        dialog.show();
    }

    private void publish(ComputeNode node, String token, JsonObject fix, AlertDialog dialog) {
        if (!REGEX_1.matcher(token).matches()) { message("Escribe el token de ubicación; es distinto del token de consulta."); return; }
        ComputeNodeStore registry = new ComputeNodeStore(this); long revision = registry.revision();
        // Display exact destination and reviewed payload in the secure dialog, not the credential.
        String details = node.name + "\n" + node.endpoint + "\n" + (fix == null
                ? "Retirar posición compartida." : "Compartir solo esta posición revisada:\n" + fix.toString());
        OwnerSettingsGate.confirm(this, fix == null ? "Retirar ubicación" : "Compartir ubicación", details,
                () -> dialog.isShowing() && registry.revision() == revision &&
                        vault.read().credentials.containsKey(node.id) &&
                        registry.load().stream().anyMatch(n -> n.id.equals(node.id) && n.endpoint.equals(node.endpoint)),
                () -> publishAuthorized(node, token, fix, dialog, registry, revision));
    }

    private void publishAuthorized(ComputeNode node, String token, JsonObject fix, AlertDialog dialog,
                                   ComputeNodeStore registry, long revision) {
        final long identityGeneration = OwnerSettingsGate.generation(this);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false); dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(false);
        tasks.execute(() -> {
            boolean sent;
            try {
                new ComputeHttpTransport(this).shareLocation(node, token, fix,
                        () -> !OwnerSettingsGate.sameOwner(this, identityGeneration) || !dialog.isShowing()
                                || registry.revision() != revision || Thread.currentThread().isInterrupted());
                sent = true;
            } catch (Exception error) { sent = false; }
            final boolean ok = sent;
            runOnUiThread(() -> {
                if (!OwnerSettingsGate.sameOwner(this, identityGeneration) || !dialog.isShowing()) return;
                if (ok) { dialog.dismiss(); message(fix == null ? "Ubicación retirada del nodo." : "Ubicación enviada al nodo por la conexión segura."); }
                else {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true); dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(true);
                    message("No se pudo confirmar el envío o la retirada.");
                }
            });
        });
    }

    @SuppressWarnings("MissingPermission")
    private void captureGps(java.util.function.Consumer<Location> result) {
        stopGps();
        LocationManager manager = getSystemService(LocationManager.class);
        if (!OwnerSettingsGate.owner(this) || manager == null) { message("No se puede leer el GPS sin propietario verificado."); return; }
        if (!manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) { message("Activa el GPS del móvil para esta lectura."); return; }
        long identityGeneration = OwnerSettingsGate.generation(this);
        gps = new LocationListener() {
            @Override public void onLocationChanged(Location location) {
                if (gps != this) return;
                if (!OwnerSettingsGate.sameOwner(PrivateFamilyActivity.this, identityGeneration)) { stopGps(); return; }
                if (location.isFromMockProvider() || SystemClock.elapsedRealtimeNanos() - location.getElapsedRealtimeNanos() > TimeUnit.SECONDS.toNanos(30)) return;
                stopGps(); result.accept(location);
            }
            @Override public void onProviderEnabled(String provider) { }
            @Override public void onProviderDisabled(String provider) { stopGps(); }
            @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
        };
        try {
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, gps, Looper.getMainLooper());
            gpsTimeout = () -> { if (gps != null) { stopGps(); message("No llegó una lectura GPS. Prueba al aire libre o escribe las coordenadas."); } };
            handler.postDelayed(gpsTimeout, 30000);
        } catch (SecurityException denied) { stopGps(); message("No hay permiso para leer el GPS."); }
    }

    private void stopGps() {
        if (gpsTimeout != null) { handler.removeCallbacks(gpsTimeout); gpsTimeout = null; }
        if (gps != null) { getSystemService(LocationManager.class).removeUpdates(gps); gps = null; }
    }

    private LinearLayout row(LinearLayout parent) { LinearLayout row = new LinearLayout(this); parent.addView(row); return row; }

    private void button(LinearLayout parent, String text, Runnable action) {
        Button button = new Button(this); button.setText(text); button.setAllCaps(false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        params.setMargins(dp(3), dp(2), dp(3), dp(2));
        parent.addView(button, params); button.setOnClickListener(v -> action.run());
    }

    private EditText field(LinearLayout parent, String hint, boolean secret) {
        EditText field = new EditText(this); field.setHint(hint); field.setSaveEnabled(false);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        field.setInputType(InputType.TYPE_CLASS_TEXT | (secret ? InputType.TYPE_TEXT_VARIATION_PASSWORD : InputType.TYPE_TEXT_FLAG_MULTI_LINE));
        parent.addView(field); return field;
    }

    private void message(String text) {
        if (!isFinishing() && !isDestroyed()) new AlertDialog.Builder(this).setMessage(text).setPositiveButton("Cerrar", null).show();
    }

    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density); }

    @Override protected void onResume() { super.onResume(); handler.post(update); }
    @Override protected void onPause() {
        handler.removeCallbacks(update); stopGps(); gpsGranted = null;
        salve.core.identity.IdentityManager.get(this).detach(this);
        if (status != null) status.setText("Vista privada pausada.");
        super.onPause();
    }
    @Override protected void onStop() { stopGps(); super.onStop(); }
    @Override protected void onDestroy() { handler.removeCallbacksAndMessages(null); tasks.shutdownNow(); super.onDestroy(); }
}
