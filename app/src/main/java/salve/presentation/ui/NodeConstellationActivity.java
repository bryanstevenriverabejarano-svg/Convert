package salve.presentation.ui;

import androidx.appcompat.app.AppCompatActivity;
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
public final class NodeConstellationActivity extends AppCompatActivity {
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
    private final ExecutorService locationChecks = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "salve-node-locations"); thread.setDaemon(true); return thread;
    });
    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
    private Future<?> locationPending;
    private FamilyVault vault;
    private FamilyVault.Data vaultData = new FamilyVault.Data();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle("Constelación de nodos");
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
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
        nearby = button("Vincular nodo con QR", v -> ComputeNodesDialog.add(this, null));
        root.addView(nearby);

        constellation = new NodeConstellationView(this);
        constellation.setListener(this::showCard);
        root.addView(constellation, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER);
        actions.setPadding(0, dp(10), 0, 0);
        actions.addView(button("Comprobar ahora", v -> requestCheck()), weight());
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
        // Opening a screen is not permission to discover or contact other devices.
        OwnerSettingsGate.ensure(this, "Abrir constelación privada", this::reloadLocal);
    }

    private Button nearby;

    private void reloadLocal() {
        if (!OwnerSettingsGate.owner(this)) return;
        nodes = new ArrayList<>(store.load());
        loadVault();
        updateSendingButton();
        render();
        summary.setText("Estado local. Pulsa Comprobar ahora para consultar nodos autorizados.");
    }

    private void requestCheck() {
        OwnerSettingsGate.ensure(this, "Abrir constelación privada", () -> {
            List<ComputeNode> active;
            try { active = store.loadActive(); }
            catch (RuntimeException unavailable) { summary.setText("Registro de nodos inaccesible."); return; }
            if (active.isEmpty()) { summary.setText("No hay nodos activos."); return; }
            long revision = store.revision();
            StringBuilder reviewed = new StringBuilder("Solo se consultará el estado y, si tiene perfil seguro, la ubicación compartida de:");
            for (ComputeNode n : active) reviewed.append("\n").append(n.name).append(" · ").append(n.endpoint);
            OwnerSettingsGate.confirm(this, "Consultar nodos", reviewed.toString(),
                    () -> store.revision() == revision, () -> { reloadLocal(); refresh(); syncLocations(); });
        });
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
        long revision = store.revision(), ownerGeneration = OwnerSettingsGate.generation(this);
        locationPending = locationChecks.submit(() -> {
            ComputeHttpTransport transport = new ComputeHttpTransport(this);
            boolean changed = false;
            for (ComputeNode node : enabled) {
                if (Thread.currentThread().isInterrupted() || store.revision() != revision || !OwnerSettingsGate.sameOwner(this, ownerGeneration)) return;
                try {
                    FamilyVault.Data before = vault.read();
                    if (!before.credentials.containsKey(node.id)) continue;
                    LocationSync.RequestReceipt receipt = LocationSync.request(before.locations, before.versions, before.receivedAt, node.id);
                    com.google.gson.JsonObject response = transport.familyStatus(node, receipt.knownVersion,
                            () -> Thread.currentThread().isInterrupted() || store.revision() != revision || !OwnerSettingsGate.sameOwner(this, ownerGeneration));
                    long now = System.currentTimeMillis() / 1000;
                    if (Thread.currentThread().isInterrupted() || store.revision() != revision || !OwnerSettingsGate.sameOwner(this, ownerGeneration)) return;
                    changed |= vault.editIf(data -> {
                        if (Thread.currentThread().isInterrupted() || store.revision() != revision || !OwnerSettingsGate.sameOwner(this, ownerGeneration)
                                || data.revision != before.revision || !data.credentials.containsKey(node.id)) return false;
                        return LocationSync.apply(data.locations, data.versions, data.receivedAt, receipt, response, now);
                    });
                } catch (Exception unavailable) { /* un nodo sin respuesta conserva su última ubicación conocida */ }
            }
            if (changed) runOnUiThread(() -> { if (OwnerSettingsGate.sameOwner(this, ownerGeneration)) { loadVault(); render(); } });
        });
    }

    @Override protected void onPause() {
        if (pending != null) pending.cancel(true);
        if (locationPending != null) locationPending.cancel(true);
        generation++;
        nodes.clear(); results.clear(); checkedAt.clear();
        vaultData = new FamilyVault.Data();
        constellation.setItems(java.util.Collections.emptyList());
        summary.setText("Vista privada pausada.");
        salve.core.identity.IdentityManager.get(this).detach(this);
        super.onPause();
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
        long revision = store.revision(), ownerGeneration = OwnerSettingsGate.generation(this);
        pending = checks.submit(() -> {
            List<NodeStatusCheck.Result> found = NodeStatusCheck.run(enabled, new ComputeHttpTransport(this),
                    () -> Thread.currentThread().isInterrupted() || store.revision() != revision || !OwnerSettingsGate.sameOwner(this, ownerGeneration),
                    () -> System.nanoTime() / 1_000_000L);
            runOnUiThread(() -> {
                if (current != generation || !OwnerSettingsGate.sameOwner(this, ownerGeneration)) return;
                long now = System.currentTimeMillis();
                for (int i = 0; i < found.size(); i++) {
                    results.put(enabled.get(i).id, found.get(i));
                    checkedAt.put(enabled.get(i).id, now);
                }
                int online = 0;
                for (NodeStatusCheck.Result r : found) if (r.online) online++;
                summary.setText(online + " de " + enabled.size() + " nodos activos responden");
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
        if (!OwnerSettingsGate.owner(this) || index < 0 || index >= nodes.size()) return;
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
            Runnable update = () -> {
                try { store.setNodeEnabled(node.id, !enabled); dialog.dismiss(); reloadLocal(); }
                catch (RuntimeException failure) { summary.setText("No se pudo confirmar el cambio del nodo."); }
            };
            long revision = store.revision();
            if (enabled) update.run(); // pausing must remain easy
            else OwnerSettingsGate.confirm(this, "Activar nodo", node.name + "\n" + node.endpoint +
                            "\nEste nodo podrá recibir tareas si activas los envíos globales.",
                    () -> dialog.isShowing() && store.revision() == revision && !store.nodeEnabled(node.id), update);
        }));
        card.addView(button("Editar ubicación", v -> { dialog.dismiss(); editLocation(node); }));
        OwnerSettingsGate.protect(dialog);
        dialog.show();
    }

    private void editLocation(ComputeNode node) {
        EditText input = new EditText(this);
        input.setSingleLine(true); input.setSaveEnabled(false);
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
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
            String reviewed = input.getText().toString();
            long revision = store.revision();
            OwnerSettingsGate.confirm(this, "Guardar etiqueta local", node.name + "\n" + reviewed,
                    () -> editor.isShowing() && store.revision() == revision && reviewed.equals(input.getText().toString()),
                    () -> { try { store.setLocationLabel(node.id, reviewed); editor.dismiss(); render(); }
                        catch (RuntimeException invalid) { input.setError("No se pudo guardar la etiqueta."); } });
        }));
        OwnerSettingsGate.protect(editor);
        editor.show();
    }

    private void toggleSending() {
        if (engine.isDistributedEnabled()) {
            try { engine.setDistributedEnabled(false); updateSendingButton(); }
            catch (RuntimeException failure) { summary.setText("No se pudo confirmar la pausa."); }
            return;
        }
        ComputeNodesDialog.show(this); // activation reviews exact destination list and obtains fresh native authentication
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
