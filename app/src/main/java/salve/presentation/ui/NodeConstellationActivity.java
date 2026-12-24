package salve.presentation.ui;

import android.app.Activity;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import salve.core.compute.NodePairing;
import android.app.AlertDialog;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import salve.core.SalveLLM;
import salve.core.compute.ComputeHttpTransport;
import salve.core.compute.ComputeNode;
import salve.core.compute.ComputeNodeStore;
import salve.core.compute.ConstellationModel;
import salve.core.compute.NodeStatusCheck;
import salve.core.privatefamily.FamilyVault;
import salve.core.privatefamily.LocationSync;
import salve.core.privatefamily.PrivateLocation;

/**
 * Vista de constelación de los nodos propios, por HTTPS con TLS mutuo. El estado se
 * comprueba al abrirse o al pulsar «Comprobar ahora»; la ubicación que comparte cada nodo se
 * consulta cada 10 s solo mientras la pantalla está visible y solo viaja si cambió. Nada se
 * consulta en segundo plano. Salve no envía su propia ubicación a los nodos.
 */
public final class NodeConstellationActivity extends Activity {
    private static final int BG = 0xFF02060C, CYAN = 0xFF22D3EE, INK = 0xFFE6FBFF, MUTED = 0xFF7DA9B8;

    private final ExecutorService checks = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "salve-constellation"); thread.setDaemon(true); return thread;
    });
    private final Map<String, NodeStatusCheck.Result> results = new HashMap<>();
    private final Map<String, Long> checkedAt = new HashMap<>();
    private ComputeNodeStore store;
    private SalveLLM engine;
    private List<ComputeNode> nodes = new ArrayList<>();
    private NodeConstellationView constellation;
    private TextView summary;
    private Button sending;
    private Future<?> pending;
    private int generation;
    /** Ubicaciones: cada 10 s solo mientras la pantalla está visible, y solo viajan si cambiaron. */
    private static final long LOCATION_EVERY_MS = 10_000;
    private final ExecutorService locationChecks = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "salve-node-locations"); thread.setDaemon(true); return thread;
    });
    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable locationTick = new Runnable() {
        @Override public void run() { syncLocations(); ui.postDelayed(this, LOCATION_EVERY_MS); }
    };
    private Future<?> locationPending;
    private FamilyVault vault;
    private FamilyVault.Data vaultData = new FamilyVault.Data();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle("Constelación de nodos");
        store = new ComputeNodeStore(this);
        engine = SalveLLM.getInstance(this);
        vault = new FamilyVault(this);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        int pad = dp(16);
        root.setPadding(pad, dp(18), pad, pad);

        TextView title = new TextView(this);
        title.setText("CONSTELACIÓN DE NODOS");
        title.setTextColor(CYAN); title.setTextSize(15); title.setLetterSpacing(0.18f);
        title.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        root.addView(title);
        summary = new TextView(this);
        summary.setTextColor(MUTED); summary.setTextSize(13);
        summary.setPadding(0, dp(4), 0, dp(8));
        root.addView(summary);
        nearby = button("", v -> chooseNearby());
        nearby.setVisibility(View.GONE);
        root.addView(nearby);

        constellation = new NodeConstellationView(this);
        constellation.setListener(this::showCard);
        root.addView(constellation, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER);
        actions.setPadding(0, dp(10), 0, 0);
        actions.addView(button("Comprobar ahora", v -> refresh()), weight());
        actions.addView(button("Conexión segura", v -> startActivity(new android.content.Intent(this, PrivateFamilyActivity.class))), weight());
        root.addView(actions);
        LinearLayout more = new LinearLayout(this);
        more.setOrientation(LinearLayout.HORIZONTAL);
        more.setGravity(Gravity.CENTER);
        sending = button("", v -> toggleSending());
        more.addView(sending, weight());
        more.addView(button("Cerrar", v -> finish()), weight());
        root.addView(more);
        setContentView(root);
    }

    @Override protected void onResume() {
        super.onResume();
        nodes = new ArrayList<>(store.load());
        loadVault();
        updateSendingButton();
        refresh();
        ui.post(locationTick);
        radar = new Radar();
        radar.start();
    }

    private Button nearby;
    private Radar radar;

    private void chooseNearby() {
        Radar current = radar;
        if (current == null) return;
        List<NodePairing> list = new ArrayList<>(current.newNodes.values());
        String[] labels = new String[list.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = list.get(i).endpoint;
        new AlertDialog.Builder(this).setTitle("Nodos cercanos · vincular por QR")
                .setItems(labels, (dialog, index) -> {
                    if (current == radar && current.newNodes.containsValue(list.get(index)))
                        ComputeNodesDialog.add(this, list.get(index));
                }).setNegativeButton("Cerrar", null).show();
    }

    /** Una sesión por pantalla visible. Android antiguo admite una resolución a la vez. */
    @SuppressWarnings("deprecation")
    private final class Radar implements NsdManager.DiscoveryListener {
        final NsdManager nsd = (NsdManager) getSystemService(NSD_SERVICE);
        final Map<String, NsdServiceInfo> seen = new HashMap<>();
        final Map<String, NodePairing> newNodes = new HashMap<>();
        final java.util.ArrayDeque<NsdServiceInfo> queue = new java.util.ArrayDeque<>();
        boolean busy;
        final Runnable recheck = () -> {
            if (radar == this && store.enabled() && (pending == null || pending.isDone())) {
                nodes = new ArrayList<>(store.load());
                refresh();
            }
        };

        void start() {
            try {
                if (nsd != null) nsd.discoverServices(NodePairing.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, this);
            } catch (RuntimeException unavailable) { stop(); }
        }

        void stop() {
            ui.removeCallbacks(recheck);
            nearby.setVisibility(View.GONE);
            try { if (nsd != null) nsd.stopServiceDiscovery(this); }
            catch (RuntimeException ignored) { }
        }

        public void onDiscoveryStarted(String type) { }
        public void onDiscoveryStopped(String type) { }
        public void onStartDiscoveryFailed(String type, int error) { }
        public void onStopDiscoveryFailed(String type, int error) { }
        public void onServiceFound(NsdServiceInfo info) {
            ui.post(() -> {
                if (radar != this || seen.size() >= 16 || seen.containsKey(info.getServiceName())) return;
                seen.put(info.getServiceName(), info);
                queue.add(info);
                next();
            });
        }
        public void onServiceLost(NsdServiceInfo info) {
            ui.post(() -> {
                if (radar != this) return;
                queue.remove(seen.remove(info.getServiceName()));
                newNodes.remove(info.getServiceName());
                update();
            });
        }

        void update() {
            nearby.setVisibility(newNodes.isEmpty() ? View.GONE : View.VISIBLE);
            nearby.setText("Vincular nodos cercanos · " + newNodes.size());
        }

        void next() {
            if (busy || queue.isEmpty() || radar != this) return;
            busy = true;
            NsdServiceInfo original = queue.remove();
            try {
                nsd.resolveService(original, new NsdManager.ResolveListener() {
                    public void onResolveFailed(NsdServiceInfo info, int error) { ui.post(() -> done(original, null)); }
                    public void onServiceResolved(NsdServiceInfo info) { ui.post(() -> done(original, info)); }
                });
            } catch (RuntimeException unavailable) { done(original, null); }
        }

        void done(NsdServiceInfo original, NsdServiceInfo info) {
            if (radar != this) return;
            busy = false;
            String key = original.getServiceName();
            try {
                if (info == null || seen.get(key) != original || info.getHost() == null) return;
                NodePairing ad = NodePairing.fromAdvert(key, info.getAttributes());
                if (!ad.endpoint.equals("https://" + info.getHost().getHostAddress() + ":" + info.getPort())) return;
                for (ComputeNode node : store.load()) {
                    if (!ad.matches(node)) continue;
                    if (store.enabled() && store.nodeEnabled(node.id) && vaultData.credentials.containsKey(node.id)) {
                        ui.removeCallbacks(recheck);
                        ui.postDelayed(recheck, 1500);
                    }
                    return;
                }
                newNodes.put(key, ad);
                update();
            } catch (RuntimeException invalid) { /* anuncio incompatible */ }
            finally { next(); }
        }
    }

    private void loadVault() {
        try { vaultData = vault.read(); } catch (RuntimeException unreadable) { vaultData = new FamilyVault.Data(); }
    }

    /**
     * Pide a cada nodo activo su ubicación enviando la versión que ya conoce: si no cambió, el nodo
     * responde «sin cambios» y no viaja nada.
     */
    private void syncLocations() {
        if (locationPending != null && !locationPending.isDone()) return;
        List<ComputeNode> enabled = new ArrayList<>();
        for (ComputeNode node : nodes) if (store.nodeEnabled(node.id)) enabled.add(node);
        if (enabled.isEmpty()) return;
        long revision = store.revision();
        locationPending = locationChecks.submit(() -> {
            ComputeHttpTransport transport = new ComputeHttpTransport(this);
            boolean changed = false;
            for (ComputeNode node : enabled) {
                if (Thread.currentThread().isInterrupted() || store.revision() != revision) return;
                try {
                    FamilyVault.Data before = vault.read();
                    if (!before.credentials.containsKey(node.id)) continue;
                    LocationSync.RequestReceipt receipt = LocationSync.request(before.locations, before.versions, before.receivedAt, node.id);
                    com.google.gson.JsonObject response = transport.familyStatus(node, receipt.knownVersion,
                            () -> Thread.currentThread().isInterrupted() || store.revision() != revision);
                    long now = System.currentTimeMillis() / 1000;
                    if (Thread.currentThread().isInterrupted() || store.revision() != revision) return;
                    changed |= vault.editIf(data -> {
                        if (Thread.currentThread().isInterrupted() || store.revision() != revision
                                || data.revision != before.revision || !data.credentials.containsKey(node.id)) return false;
                        return LocationSync.apply(data.locations, data.versions, data.receivedAt, receipt, response, now);
                    });
                } catch (Exception unavailable) { /* un nodo sin respuesta conserva su última ubicación conocida */ }
            }
            if (changed) runOnUiThread(() -> { if (!isFinishing() && !isDestroyed()) { loadVault(); render(); } });
        });
    }

    @Override protected void onPause() {
        if (radar != null) radar.stop();
        radar = null;
        super.onPause();
        if (pending != null) pending.cancel(true);
        ui.removeCallbacks(locationTick);
        if (locationPending != null) locationPending.cancel(true);
        generation++;
    }

    @Override protected void onDestroy() { checks.shutdownNow(); locationChecks.shutdownNow(); super.onDestroy(); }

    /** Comprueba los nodos activos; los desactivados no se contactan. */
    private void refresh() {
        if (pending != null) pending.cancel(true);
        int current = ++generation;
        List<ComputeNode> enabled = new ArrayList<>();
        for (ComputeNode node : nodes) {
            results.remove(node.id);
            if (store.nodeEnabled(node.id)) enabled.add(node);
        }
        render();
        summary.setText(nodes.isEmpty() ? "Sin nodos registrados." : enabled.isEmpty()
                ? "Todos los nodos están desactivados." : "Comprobando " + enabled.size() + (enabled.size() == 1 ? " nodo…" : " nodos…"));
        if (enabled.isEmpty()) return;
        long revision = store.revision();
        pending = checks.submit(() -> {
            List<NodeStatusCheck.Result> found = NodeStatusCheck.run(enabled, new ComputeHttpTransport(this),
                    () -> Thread.currentThread().isInterrupted() || store.revision() != revision,
                    () -> System.nanoTime() / 1_000_000L);
            runOnUiThread(() -> {
                if (current != generation || isFinishing() || isDestroyed()) return;
                long now = System.currentTimeMillis();
                for (int i = 0; i < found.size(); i++) {
                    results.put(enabled.get(i).id, found.get(i));
                    checkedAt.put(enabled.get(i).id, now);
                }
                int online = 0;
                for (NodeStatusCheck.Result r : found) if (r.online) online++;
                summary.setText(online + " de " + enabled.size() + " nodos activos responden · con TLS mutuo");
                render();
            });
        });
    }

    private void render() {
        List<NodeConstellationView.Item> items = new ArrayList<>();
        long now = System.currentTimeMillis() / 1000;
        for (ComputeNode node : nodes) {
            String place = LocationSync.place(LocationSync.current(vaultData.locations, node.id, now));
            items.add(new NodeConstellationView.Item(node.name, place.isEmpty() ? store.locationLabel(node.id) : place, stateOf(node)));
        }
        constellation.setItems(items);
    }

    private ConstellationModel.State stateOf(ComputeNode node) {
        return ConstellationModel.stateOf(results.get(node.id), store.nodeEnabled(node.id));
    }

    /** Ficha del nodo: datos de la última comprobación y acciones sobre ese nodo. */
    private void showCard(int index) {
        if (index < 0 || index >= nodes.size()) return;
        ComputeNode node = nodes.get(index);
        NodeStatusCheck.Result result = results.get(node.id);
        ConstellationModel.State state = stateOf(node);
        boolean enabled = store.nodeEnabled(node.id);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(12), dp(20), dp(4));
        String label = store.locationLabel(node.id);
        long nowSeconds = System.currentTimeMillis() / 1000;
        PrivateLocation shared = LocationSync.current(vaultData.locations, node.id, nowSeconds);
        row(card, "Estado", ConstellationModel.label(state));
        if (shared != null) {
            row(card, "Ubicación del nodo", LocationSync.place(shared) + (shared.source.equals("gps") ? " · GPS puntual" : " · fijada por su dueño"));
            row(card, "Coordenadas", String.format(java.util.Locale.ROOT, "%.5f, %.5f", shared.latitude, shared.longitude)
                    + (shared.accuracy > 0 ? " (±" + Math.round(shared.accuracy) + " m)" : ""));
            row(card, "Compartida", java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT)
                    .format(new java.util.Date(shared.capturedAt * 1000)));
        } else row(card, "Ubicación del nodo", "No la comparte");
        if (!label.isEmpty()) row(card, "Etiqueta propia", label);
        if (result != null && result.online) {
            row(card, "Modelo", result.model);
            row(card, "Plazas libres", String.valueOf(result.freeSlots));
            row(card, "Latencia", result.millis + " ms");
            if (!result.telemetry.isEmpty()) row(card, "GPU", result.telemetry);
            if (!result.roles.isEmpty()) row(card, "Roles", String.join(" · ", result.roles).replace("guardian", "guardián"));
        } else if (result != null) {
            row(card, "Motivo", result.problem);
        }
        Long at = checkedAt.get(node.id);
        if (at != null) row(card, "Comprobado", "hace " + Math.max(0, (System.currentTimeMillis() - at) / 1000) + " s");
        row(card, "Dirección", node.endpoint);

        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(node.name).setView(card)
                .setNegativeButton("Cerrar", null).create();
        card.addView(button("Probar ahora", v -> { dialog.dismiss(); ComputeNodesDialog.probe(this, node); }));
        card.addView(button(enabled ? "Desactivar este nodo" : "Activar este nodo", v -> {
            try {
                store.setNodeEnabled(node.id, !enabled);
                dialog.dismiss();
                refresh();
                if (!enabled && !engine.isDistributedEnabled())
                    summary.setText("Nodo activado. Los envíos a nodos están desactivados: actívalos abajo para usarlo.");
            } catch (RuntimeException failure) { summary.setText(failure.getMessage()); }
        }));
        card.addView(button("Editar ubicación", v -> { dialog.dismiss(); editLocation(node); }));
        dialog.show();
    }

    private void editLocation(ComputeNode node) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setHint("Casa — salón, Oficina…");
        input.setText(store.locationLabel(node.id));
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(input, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        AlertDialog editor = new AlertDialog.Builder(this).setTitle("Ubicación de " + node.name)
                .setMessage("Solo se guarda en este móvil. El nodo no la conoce ni la envía.")
                .setView(box).setPositiveButton("Guardar", null).setNegativeButton("Cancelar", null).create();
        editor.setOnShowListener(d -> editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b -> {
            try { store.setLocationLabel(node.id, input.getText().toString()); editor.dismiss(); render(); }
            catch (IllegalArgumentException invalid) { input.setError(invalid.getMessage()); }
        }));
        editor.show();
    }

    private void toggleSending() {
        try {
            if (!engine.isDistributedEnabled() && store.loadActive().isEmpty()) {
                summary.setText("Activa al menos un nodo antes de encender los envíos.");
                return;
            }
            engine.setDistributedEnabled(!engine.isDistributedEnabled());
        } catch (RuntimeException failure) { summary.setText(failure.getMessage()); }
        updateSendingButton();
    }

    private void updateSendingButton() {
        sending.setText(engine.isDistributedEnabled() ? "Envíos: activados" : "Envíos: desactivados");
    }

    private void row(LinearLayout parent, String label, String value) {
        TextView view = new TextView(this);
        view.setText(label + ": " + value);
        view.setTextSize(14);
        view.setPadding(0, dp(3), 0, dp(3));
        view.setTextIsSelectable(true);
        parent.addView(view);
    }

    private Button button(String text, View.OnClickListener click) {
        Button button = new Button(this);
        button.setText(text); button.setAllCaps(false); button.setOnClickListener(click);
        return button;
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        params.setMargins(dp(3), 0, dp(3), 0);
        return params;
    }

    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density); }
}
