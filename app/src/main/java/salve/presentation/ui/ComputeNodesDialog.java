package salve.presentation.ui;

import android.app.Activity;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import androidx.appcompat.app.AlertDialog;
import java.util.*;
import java.util.concurrent.*;
import salve.core.SalveLLM;
import salve.core.compute.*;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning;

/** Owner-controlled registry; nothing in a generated reply can add or enable a node. */
public final class ComputeNodesDialog {
    private static final ExecutorService CHECKS = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "salve-node-check"); thread.setDaemon(true); return thread;
    });
    private ComputeNodesDialog() { }
    public static void show(Activity activity) {
        OwnerSettingsGate.ensure(activity, "Abrir nodos privados", () -> showAuthorized(activity));
    }
    private static void showAuthorized(Activity activity) {
        ComputeNodeStore store = new ComputeNodeStore(activity);
        SalveLLM engine = SalveLLM.getInstance(activity);
        if (!store.registryReadable()) {
            new AlertDialog.Builder(activity).setTitle("Registro de nodos inaccesible")
                    .setMessage("Se conservó el registro cifrado. No se puede editar hasta recuperar el acceso.")
                    .setPositiveButton("Cerrar", null).show();
            return;
        }
        List<ComputeNode> nodes = store.load();
        List<String> labels = new ArrayList<>();
        labels.add(engine.isDistributedEnabled() ? "Desactivar: usar solo el móvil" : "Activar nodos propios");
        labels.add("Añadir un nodo");
        labels.add("Ver constelación de nodos");
        labels.add("Conexión segura (perfiles y ubicación)");
        for (ComputeNode n : nodes) labels.add(n.name + " · " + n.endpoint + (store.nodeEnabled(n.id) ? "" : " (desactivado)"));
        new AlertDialog.Builder(activity).setTitle("Nodos de cómputo")
                .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                    if (which == 0) {
                        if (engine.isDistributedEnabled()) { engine.setDistributedEnabled(false); show(activity); }
                        else if (nodes.isEmpty()) add(activity);
                        else {
                            List<ComputeNode> active;
                            try { active = store.loadActive(); }
                            catch (RuntimeException unavailable) { message(activity, "Registro de nodos inaccesible."); return; }
                            if (active.isEmpty()) { message(activity, "Activa explícitamente un nodo autorizado desde su ficha."); return; }
                            long revision = store.revision();
                            StringBuilder destinations = new StringBuilder();
                            for (ComputeNode n : active) destinations.append("\n").append(n.name).append(" · ").append(n.endpoint);
                            OwnerSettingsGate.confirm(activity, "Activar cómputo en estos nodos",
                                    "Los nodos activos recibirán tareas de texto y pueden recibir contexto de la tarea. " +
                                            "Confirma que administras estos destinos y aceptas el envío:" + destinations,
                                    () -> store.revision() == revision && !engine.isDistributedEnabled(),
                                    () -> { try { engine.setDistributedEnabled(true); show(activity); }
                                        catch (RuntimeException error) { message(activity, "No se pudo confirmar la activación."); } });
                        }
                    } else if (which == 1) add(activity);
                    else if (which == 2) activity.startActivity(new android.content.Intent(activity, NodeConstellationActivity.class));
                    else if (which == 3) activity.startActivity(new android.content.Intent(activity, PrivateFamilyActivity.class));
                    else inspect(activity, nodes.get(which - 4));
                }).setNeutralButton("Estado", (d, w) -> checkAll(activity, nodes, engine))
                .setNegativeButton("Cerrar", null).show();
    }
    private static void add(Activity activity) { add(activity, null); }

    static void add(Activity activity, NodePairing advert) {
        OwnerSettingsGate.ensure(activity, "Vincular nodo autorizado", () -> addAuthorized(activity, advert));
    }
    private static void addAuthorized(Activity activity, NodePairing advert) {
        LinearLayout form = new LinearLayout(activity); form.setOrientation(LinearLayout.VERTICAL);
        int pad = (int)(20 * activity.getResources().getDisplayMetrics().density); form.setPadding(pad, pad, pad, pad);
        TextView explanation = new TextView(activity);
        explanation.setText("Escanea el QR que muestra Salve Nodo en tu PC: trae la dirección local, la remota, el token y el certificado del móvil para la conexión con TLS mutuo. Añadirlo no activa los envíos automáticos."); form.addView(explanation);
        Button scan = button(activity, form, "Escanear QR del PC");
        Button guide = button(activity, form, "Enviar script a mi PC");
        EditText name = field(activity, form, "Nombre: mi PC");
        EditText url = field(activity, form, "https://192.168.1.20:8443");
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        EditText token = field(activity, form, "Token del nodo");
        token.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        token.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        salve.core.privatefamily.NodeProfile[] profile = {null};
        if (advert != null) explanation.setText("Detectado: " + advert.endpoint + ". Escanea el QR del equipo para confirmar su identidad. Solo se usarán los datos del QR.");
        scan.setOnClickListener(v -> scanQr(activity, name, url, token, profile));
        guide.setOnClickListener(v -> NodeSetupShare.share(activity));
        ScrollView scroll = new ScrollView(activity); scroll.addView(form);
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle("Añadir nodo autorizado").setView(scroll)
                .setPositiveButton("Guardar", null).setNegativeButton("Cancelar", null).create();
        OwnerSettingsGate.protect(dialog);
        dialog.setOnDismissListener(d -> { profile[0] = null; token.setText(""); });
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                if (advert != null && (profile[0] == null || !advert.endpoint.equals(profile[0].local)
                        || !advert.endpoint.equals(url.getText().toString()) || !profile[0].token.equals(token.getText().toString())))
                    throw new IllegalArgumentException("Escanea el QR seguro del nodo detectado con esa misma dirección local");
                final String reviewedName = name.getText().toString().trim();
                final String reviewedEndpoint = ComputeNode.endpoint(url.getText().toString());
                final String reviewedToken = token.getText().toString().trim();
                final salve.core.privatefamily.NodeProfile scanned = profile[0];
                // A modified QR must not silently become a legacy connection.
                if (scanned != null && (!scanned.local.equalsIgnoreCase(reviewedEndpoint) || !scanned.token.equals(reviewedToken)))
                    throw new IllegalArgumentException("El perfil escaneado cambió. Vuelve a escanearlo.");
                new ComputeNode("draft", reviewedName, reviewedEndpoint, reviewedToken);
                ComputeNodeStore store = new ComputeNodeStore(activity);
                long revision = store.revision();
                OwnerSettingsGate.confirm(activity, "Registrar nodo (en pausa)",
                        reviewedName + "\n" + reviewedEndpoint + (scanned == null ? "\nHTTPS sin perfil mutuo. No se habilitarán envíos."
                                : "\nPerfil TLS mutuo" + (scanned.remote.isEmpty() ? "" : "\nDestino alternativo: " + scanned.remote))
                                + "\nConfirma que administras este equipo. Quedará en pausa hasta que lo actives por separado.",
                        () -> dialog.isShowing() && store.revision() == revision &&
                                reviewedName.equals(name.getText().toString().trim()) &&
                                reviewedEndpoint.equals(ComputeNode.endpoint(url.getText().toString())) &&
                                reviewedToken.equals(token.getText().toString().trim()) && scanned == profile[0],
                        () -> {
                            try {
                                ComputeNode saved = store.addPaused(reviewedName, reviewedEndpoint, reviewedToken, scanned != null);
                                if (scanned != null) {
                                    try { new salve.core.privatefamily.FamilyVault(activity).edit(data -> data.credentials.put(saved.id, scanned.credential())); }
                                    catch (RuntimeException failure) {
                                        // The new record is paused and profile-required even if cleanup fails.
                                        try { store.remove(saved.id); } catch (RuntimeException ignored) { }
                                        throw failure;
                                    }
                                }
                                dialog.dismiss(); show(activity);
                            } catch (RuntimeException failure) { token.setError("No se pudo guardar el nodo. No se habilitaron envíos."); }
                        });
            } catch (RuntimeException invalid) { token.setError(invalid.getMessage()); }
        })); dialog.show();
    }
    /** Rellena el formulario; guardar sigue siendo una decisión explícita del dueño. */
    private static void fill(NodePairing node, EditText name, EditText url, EditText token) {
        name.setText(node.name); url.setText(node.endpoint); url.setError(null);
        if (!node.token.isEmpty()) { token.setText(node.token); token.setError(null); }
        else { token.setText(""); token.requestFocus(); token.setError("Anunciado en tu red: comprueba que es tuyo y escribe su token o escanea su QR"); }
    }
    private static void scanQr(Activity activity, EditText name, EditText url, EditText token,
                               salve.core.privatefamily.NodeProfile[] profile) {
        GmsBarcodeScannerOptions options = new GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build();
        GmsBarcodeScanning.getClient(activity, options).startScan()
                .addOnSuccessListener(code -> {
                    if (!OwnerSettingsGate.owner(activity) || !name.isAttachedToWindow()) return;
                    try {
                        String raw = code.getRawValue();
                        if (salve.core.privatefamily.NodeProfile.looksLikeProfile(raw)) {
                            salve.core.privatefamily.NodeProfile scanned = salve.core.privatefamily.NodeProfile.parse(raw);
                            profile[0] = scanned;
                            name.setText(scanned.name); url.setText(scanned.local); token.setText(scanned.token);
                            url.setError(null); token.setError(null);
                        } else { profile[0] = null; fill(NodePairing.fromQr(raw), name, url, token); }
                    }
                    catch (IllegalArgumentException invalid) { profile[0] = null; url.setError(invalid.getMessage()); }
                })
                .addOnFailureListener(error -> message(activity, "No se pudo abrir el lector de QR. Necesita Google Play Services actualizado."));
    }
    private static Button button(Activity activity, LinearLayout parent, String text) {
        Button button = new Button(activity); button.setText(text); button.setAllCaps(false); parent.addView(button); return button;
    }
    private static EditText field(Activity activity, LinearLayout parent, String hint) {
        EditText field = new EditText(activity); field.setHint(hint); field.setSingleLine(true); field.setSaveEnabled(false);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO); parent.addView(field); return field;
    }
    private static void inspect(Activity activity, ComputeNode node) {
        new AlertDialog.Builder(activity).setTitle(node.name).setMessage(node.endpoint)
                .setPositiveButton("Probar", (d, w) -> probe(activity, node))
                .setNeutralButton("Retirar", (d, w) -> {
                    ComputeNodeStore store = new ComputeNodeStore(activity); long revision = store.revision();
                    OwnerSettingsGate.confirm(activity, "Retirar nodo", node.name + "\n" + node.endpoint
                            + "\nSe cancela su autorización local. No se modifica el equipo remoto.",
                            () -> store.revision() == revision, () -> {
                                try {
                                    store.remove(node.id);
                                    ComputeHttpTransport.forget(node.id);
                                    try { new salve.core.privatefamily.FamilyVault(activity).edit(data -> {
                                        data.credentials.remove(node.id); data.locations.remove(node.id);
                                        data.versions.remove(node.id); data.receivedAt.remove(node.id); }); }
                                    catch (RuntimeException unavailable) { message(activity, "Nodo retirado, pero no se confirmó la limpieza de su perfil local."); return; }
                                    if (store.load().isEmpty()) SalveLLM.getInstance(activity).setDistributedEnabled(false);
                                    show(activity);
                                } catch (RuntimeException error) { message(activity, "No se pudo confirmar la retirada."); }
                            });
                }).setNegativeButton("Cerrar", null).show();
    }
    /** Comprueba ahora todos los nodos (solo al pulsar Estado; no hay sondeo en segundo plano). */
    private static void checkAll(Activity activity, List<ComputeNode> nodes, SalveLLM engine) {
        ComputeNodeStore store = new ComputeNodeStore(activity); long revision = store.revision();
        StringBuilder destinations = new StringBuilder();
        for (ComputeNode n : nodes) destinations.append("\n").append(n.name).append(" · ").append(n.endpoint);
        OwnerSettingsGate.confirm(activity, "Consultar estado de nodos",
                "Se realizará una comprobación puntual de estos destinos registrados:" + destinations,
                () -> store.revision() == revision, () -> checkAuthorized(activity, nodes, engine));
    }
    private static void checkAuthorized(Activity activity, List<ComputeNode> nodes, SalveLLM engine) {
        String mode = engine.isDistributedEnabled() ? "Envíos a nodos: activados." : "Envíos a nodos: desactivados (solo el móvil).";
        if (nodes.isEmpty()) {
            message(activity, mode + "\nNo hay nodos registrados. Usa «Añadir un nodo» y escanea el QR de tu PC.");
            return;
        }
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle("Estado de mis nodos")
                .setMessage("Comprobando " + nodes.size() + (nodes.size() == 1 ? " nodo…" : " nodos…"))
                .setNegativeButton("Cerrar", null).show();
        ComputeNodeStore store = new ComputeNodeStore(activity); long revision = store.revision();
        long generation = OwnerSettingsGate.generation(activity);
        Future<?> pending = CHECKS.submit(() -> {
            java.util.function.BooleanSupplier stopped = () -> Thread.currentThread().isInterrupted() || store.revision() != revision
                    || !OwnerSettingsGate.sameOwner(activity, generation);
            List<NodeStatusCheck.Result> results = NodeStatusCheck.run(nodes, new ComputeHttpTransport(activity), stopped,
                    () -> System.nanoTime() / 1_000_000L);
            String text = mode + "\n" + NodeStatusCheck.summary(results) + "\n\nÚltima tarea: " + engine.getComputeStatus() + ".";
            activity.runOnUiThread(() -> { if (OwnerSettingsGate.sameOwner(activity, generation) && dialog.isShowing()) dialog.setMessage(text); });
        });
        dialog.setOnDismissListener(d -> pending.cancel(true));
    }
    static void probe(Activity activity, ComputeNode node) {
        ComputeNodeStore store = new ComputeNodeStore(activity); long revision = store.revision();
        OwnerSettingsGate.confirm(activity, "Probar nodo", node.name + "\n" + node.endpoint
                + "\nSolo se enviará una prueba de texto ficticia, no recuerdos.",
                () -> store.revision() == revision, () -> probeAuthorized(activity, node));
    }
    private static void probeAuthorized(Activity activity, ComputeNode node) {
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle("Probar " + node.name)
                .setMessage("Comprobando conexión y una respuesta breve…").setNegativeButton("Cerrar", null).show();
        ComputeNodeStore store = new ComputeNodeStore(activity); long revision = store.revision();
        long generation = OwnerSettingsGate.generation(activity);
        Future<?> pending = CHECKS.submit(() -> {
            String result;
            try {
                ComputeHttpTransport client = new ComputeHttpTransport(activity);
                java.util.function.BooleanSupplier stopped = () -> Thread.currentThread().isInterrupted() || store.revision() != revision
                    || !OwnerSettingsGate.sameOwner(activity, generation);
                ComputeRouter.Health health = client.health(node, stopped);
                if (health.freeSlots == 0) result = "Conectado, pero ocupado. Modelo: " + health.model;
                else {
                    String text = client.generate(node, health, UUID.randomUUID().toString(), "CONVERSACIONAL", "Responde únicamente con un saludo breve en español.", stopped);
                    result = text == null || text.trim().isEmpty() ? "El nodo no devolvió texto." : "Respuesta comprobada · " + health.model + "\n\n" + text;
                }
            } catch (Exception unavailable) { result = "No se pudo verificar el nodo. Revisa el servicio, HTTPS, el token y el modelo."; }
            String message = result;
            activity.runOnUiThread(() -> { if (OwnerSettingsGate.sameOwner(activity, generation) && dialog.isShowing()) dialog.setMessage(message); });
        });
        dialog.setOnDismissListener(d -> pending.cancel(true));
    }
    private static void message(Activity activity, String text) {
        new AlertDialog.Builder(activity).setTitle("Cómputo de Salve").setMessage(text).setPositiveButton("Cerrar", null).show();
    }
}
