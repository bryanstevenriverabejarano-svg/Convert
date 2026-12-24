package salve.presentation.ui;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import salve.core.agent.AgentEngine;
import salve.core.agent.AgentRun;
import salve.core.agent.AgentPlanTransfer;
import salve.core.agent.AgentRuntime;

/** A view of the durable agent journal. All Room/scheduler operations run off the main thread. */
public class AgentPlansActivity extends androidx.fragment.app.FragmentActivity {
    private static final int EXPORT_TRANSFER = 705, IMPORT_TRANSFER = 706;
    public static final String EXTRA_PLAN_ID = "salve.plan_id";
    private static final int INK = Color.rgb(233, 241, 247), MUTED = Color.rgb(170, 190, 201);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Backend backend;
    private boolean visible, loading, submitting, changing;
    private String selected = "", requestId = UUID.randomUUID().toString(), requestGoal = "", signature = "";
    private byte[] transferToSave;
    private EditText goal;
    private Button create, pause;
    private TextView notice, summary;
    private LinearLayout list, detail;
    private ScrollView scroll;
    private final Runnable poll = () -> { if (visible) refresh(); };

    /** Small seam for lifecycle tests; production always uses the same app-scoped runtime as chat. */
    protected interface Backend {
        List<AgentRun> recent();
        boolean paused();
        AgentRun create(String id, String goal);
        boolean cancel(String id);
        boolean resume(String id);
        void pause(boolean paused);
    }
    protected Backend createBackend() {
        android.content.Context app = getApplicationContext();
        return new Backend() {
            private AgentRuntime runtime() { return AgentRuntime.get(app); }
            public List<AgentRun> recent() { return runtime().recentPlans(); }
            public boolean paused() { return runtime().paused(); }
            public AgentRun create(String id, String goal) { return runtime().createPlan(id, goal); }
            public boolean cancel(String id) { return runtime().cancelPlan(id); }
            public boolean resume(String id) { return runtime().resumePlan(id); }
            public void pause(boolean value) {
                salve.core.tasks.ResearchTaskRuntime.get(app).pause(value);
                runtime().pause(value);
            }
        };
    }
    protected boolean ownerAccess() { return salve.core.identity.IdentityManager.get(this).privateAccess(); }
    private boolean guard() {
        if (ownerAccess()) { if (goal != null) goal.setVisibility(View.VISIBLE); return true; }
        if (goal != null) goal.setVisibility(View.INVISIBLE);
        if (notice != null) notice.setText("");
        if (list != null) list.removeAllViews();
        if (detail != null) detail.removeAllViews();
        signature = "";
        if (summary != null) summary.setText("Planes privados: verifica tu identidad.");
        return false;
    }
    protected Executor workExecutor() { return worker; }
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        backend = createBackend();
        if (saved != null) {
            selected = saved.getString("selected", "");
            requestId = saved.getString("request", requestId);
            requestGoal = saved.getString("requestGoal", "");
            transferToSave = saved.getByteArray("transferToSave");
        }
        scroll = new ScrollView(this); scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.rgb(13, 24, 34));
        LinearLayout page = column(); page.setPadding(dp(20), dp(16), dp(20), dp(28));
        scroll.addView(page); setContentView(scroll);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(scroll, (v, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()
                    | androidx.core.view.WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom); return insets;
        });
        button(page, "Volver a Salve", this::finish);
        text(page, "Planes y resultados", 28, INK);
        text(page, "Dale un objetivo concreto. Salve conserva sus intentos, resultados y fuentes para que puedas retomarlos.", 16, MUTED);
        summary = text(page, "Cargando planes…", 15, MUTED);
        goal = new EditText(this); goal.setTextColor(INK); goal.setHintTextColor(MUTED);
        goal.setHint("Ej.: consulta mis recuerdos sobre el origen de Salve y resume lo que encuentres");
        goal.setMinLines(3); goal.setMaxLines(6); goal.setGravity(android.view.Gravity.TOP);
        goal.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        goal.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2048)});
        goal.setContentDescription("Objetivo del nuevo plan"); page.addView(goal);
        if (saved != null) goal.setText(saved.getString("draft", ""));
        create = button(page, "Crear plan", this::submit);
        text(page, "Usa el modelo local. Para buscar información pública, escribe «busca en internet: tema público». Android puede aplazar el trabajo.", 14, MUTED);
        notice = text(page, "", 15, INK); notice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        pause = button(page, "Pausar planes y búsquedas", () -> {}); pause.setEnabled(false);
        text(page, "Para estudiar: «Enséñame desde cero: tema» consulta la memoria. «Clase con internet: tema» busca fuentes públicas.", 14, MUTED);
        button(page, "Exportar historial…", () -> { if (!guard()) return; new android.app.AlertDialog.Builder(this)
                .setTitle("Exportar planes e investigaciones")
                .setMessage("Incluye objetivos, respuestas y lecturas que pueden ser privadas. Se guardará una copia sin cifrar en el destino que elijas. No borra los originales.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Elegir destino", (dialog, which) -> {
                    if (!guard()) return;
                    Intent pick = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                            .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, "Salve-historial.jsonl");
                    try { startActivityForResult(pick, 704); }
                    catch (android.content.ActivityNotFoundException missing) { notice.setText("No hay selector de archivos disponible."); }
                }).show(); });
        button(page, "Verificar propietario", () -> {
            salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(this);
            identity.attach(this); identity.requestVerification("Planes y resultados privados", ok -> { if (ok) refresh(); });
        });
        button(page, "Abrir plan de otro móvil…", () -> chooseTransfer(false));
        detail = column(); page.addView(detail);
        text(page, "Planes recientes", 22, INK);
        list = column(); page.addView(list);
        if (!requestGoal.isEmpty()) { goal.setText(requestGoal); submit(); }
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (!guard()) { transferToSave = null; return; }
        if (request == EXPORT_TRANSFER || request == IMPORT_TRANSFER) {
            byte[] toSave = request == EXPORT_TRANSFER ? transferToSave : null;
            if (request == EXPORT_TRANSFER) transferToSave = null;
            if (result == RESULT_OK && data != null && data.getData() != null)
                transferFile(request, data.getData(), toSave);
            return;
        }
        if (request != 704 || result != RESULT_OK || data == null || data.getData() == null) return;
        android.net.Uri uri = data.getData();
        if (!"content".equals(uri.getScheme())) { notice.setText("Destino no compatible."); return; }
        notice.setText("Exportando historial…");
        workExecutor().execute(() -> {
            try {
                int count;
                try (java.io.OutputStream stream = getContentResolver().openOutputStream(uri, "wt")) {
                    if (stream == null) throw new java.io.IOException();
                    try (java.io.Writer out = new java.io.BufferedWriter(new java.io.OutputStreamWriter(
                            stream, java.nio.charset.StandardCharsets.UTF_8))) {
                        count = AgentRuntime.get(getApplicationContext()).exportHistory(out);
                    }
                }
                main.post(() -> notice.setText("Exportación terminada: " + count + " registros."));
            } catch (Exception failed) {
                main.post(() -> notice.setText("Exportación incompleta. Descarta la copia y vuelve a intentarlo."));
            }
        });
    }
    private void chooseTransfer(boolean save) {
        if (!guard()) return;
        Intent pick = new Intent(save ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType(save ? "application/json" : "*/*");
        if (save) pick.putExtra(Intent.EXTRA_TITLE, "Salve-plan.json");
        try { startActivityForResult(pick, save ? EXPORT_TRANSFER : IMPORT_TRANSFER); }
        catch (android.content.ActivityNotFoundException missing) {
            if (save) transferToSave = null;
            notice.setText("No hay selector de archivos disponible.");
        }
    }

    private void exportTransfer(AgentRun run) {
        if (!guard()) return;
        new android.app.AlertDialog.Builder(this).setTitle("Guardar una ficha del plan")
                .setMessage("La copia no está cifrada. Incluye el objetivo y el esquema, que pueden ser privados. "
                        + "No incluye permisos ni permite que otro móvil ejecute este plan automáticamente.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Elegir destino", (dialog, which) -> {
                    if (!guard()) return;
                    try {
                        transferToSave = AgentPlanTransfer.encode(run);
                        chooseTransfer(true);
                    } catch (IllegalArgumentException invalid) {
                        notice.setText("Este plan no se puede guardar en una ficha.");
                    }
                }).show();
    }

    private void transferFile(int request, android.net.Uri uri, byte[] toSave) {
        if (!"content".equals(uri.getScheme())) { notice.setText("Archivo no compatible."); return; }
        if (request == EXPORT_TRANSFER && toSave == null) {
            notice.setText("Se perdió la selección. Vuelve a elegir el plan para guardar.");
            return;
        }
        workExecutor().execute(() -> {
            try {
                if (request == EXPORT_TRANSFER) {
                    try (java.io.OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                        if (out == null) throw new java.io.IOException();
                        out.write(toSave);
                    }
                    deliver(() -> notice.setText("Ficha del plan guardada. No se modificó el plan original."));
                } else {
                    AgentPlanTransfer incoming;
                    try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
                        if (in == null) throw new java.io.IOException();
                        incoming = AgentPlanTransfer.read(in);
                    }
                    deliver(() -> showTransferPreview(incoming));
                }
            } catch (Exception failed) {
                deliver(() -> notice.setText(request == EXPORT_TRANSFER
                        ? "No pude guardar la ficha. Descarta cualquier copia incompleta."
                        : "No pude abrir la ficha. No se importó ni se ejecutó nada."));
            }
        });
    }

    void showTransferPreview(AgentPlanTransfer incoming) {
        String message = "Objetivo: " + incoming.goal + "\n\nÚltimo estado: " + status(incoming.status)
                + "\nPasos con resultado: " + incoming.usefulSteps + " de " + incoming.savedSteps + " registrados";
        if (!incoming.outline.isEmpty()) message += "\n\nEsquema anterior:\n• " + String.join("\n• ", incoming.outline);
        new android.app.AlertDialog.Builder(this).setTitle("Ficha de otro móvil")
                .setMessage(message + "\n\nRevisa estos datos. Poner el objetivo en el editor no inicia nada. "
                        + "Si creas un plan nuevo, Salve volverá a verificar sus fuentes. Pausa el original si no quieres duplicar trabajo.")
                .setNegativeButton("Cerrar", null)
                .setPositiveButton("Poner objetivo en el editor", (dialog, which) -> {
                    if (submitting) { notice.setText("Termina de guardar el plan actual antes de cambiar el borrador."); return; }
                    requestId = UUID.randomUUID().toString();
                    requestGoal = "";
                    goal.setText(incoming.goal);
                    scroll.smoothScrollTo(0, goal.getTop());
                    notice.setText("Objetivo en el editor. Revisa o ajusta el texto antes de crear un plan nuevo.");
                }).show();
    }

    @Override protected void onResume() { super.onResume(); visible = true; refresh(); }
    @Override protected void onPause() { visible = false; main.removeCallbacks(poll); list.removeAllViews(); detail.removeAllViews(); signature = ""; super.onPause(); }
    @Override protected void onDestroy() { main.removeCallbacks(poll); salve.core.identity.IdentityManager.get(this).detach(this); worker.shutdown(); super.onDestroy(); }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("selected", selected); state.putString("draft", goal.getText().toString());
        state.putString("request", requestId); state.putString("requestGoal", requestGoal);
        state.putByteArray("transferToSave", transferToSave);
        super.onSaveInstanceState(state);
    }
    private void deliver(Runnable action) {
        main.post(() -> { if (!isFinishing() && !isDestroyed()) action.run(); });
    }
    private void submit() {
        if (submitting || !guard()) return;
        String value = goal.getText().toString().trim();
        if (value.isEmpty()) { goal.setError("Escribe el objetivo que quieres resolver."); return; }
        if (!requestGoal.isEmpty() && !requestGoal.equals(value)) requestId = UUID.randomUUID().toString();
        requestGoal = value; String id = requestId;
        submitting = true; create.setEnabled(false); goal.setEnabled(false); notice.setText("Guardando objetivo…");
        workExecutor().execute(() -> {
            try {
                AgentRun run = backend.create(id, value);
                deliver(() -> {
                    submitting = false; create.setEnabled(true); goal.setEnabled(true); goal.setText("");
                    requestId = UUID.randomUUID().toString(); requestGoal = ""; selected = run.id; signature = "";
                    notice.setText("Plan guardado. Su estado se actualiza aquí."); refresh();
                });
            } catch (RuntimeException error) {
                deliver(() -> {
                    submitting = false; create.setEnabled(true); goal.setEnabled(true);
                    notice.setText(error instanceof IllegalArgumentException ? error.getMessage()
                            : "No pude confirmar el guardado. Puedes reintentar el mismo objetivo sin duplicarlo.");
                });
            }
        });
    }
    private void refresh() {
        main.removeCallbacks(poll);
        if (loading || isFinishing() || isDestroyed()) return;
        if (!guard()) { if (visible) main.postDelayed(poll, 2000); return; }
        loading = true;
        workExecutor().execute(() -> {
            try {
                List<AgentRun> runs = backend.recent(); boolean paused = backend.paused();
                deliver(() -> {
                    loading = false; render(runs, paused);
                    if (visible) main.postDelayed(poll, 2000);
                });
            } catch (RuntimeException error) {
                deliver(() -> {
                    loading = false; summary.setText("No pude cargar los planes. Volveré a intentarlo.");
                    if (visible) main.postDelayed(poll, 4000);
                });
            }
        });
    }
    private void render(List<AgentRun> runs, boolean paused) {
        if (!visible || !guard()) return;
        long pending = runs.stream().filter(r -> !r.terminal()).count();
        summary.setText((paused ? "Planes y búsquedas en pausa" : "Trabajo en segundo plano habilitado")
                + " · " + pending + " planes pendientes");
        pause.setText(paused ? "Reanudar planes y búsquedas" : "Pausar planes y búsquedas");
        pause.setEnabled(!changing);
        pause.setOnClickListener(v -> change(() -> { backend.pause(!paused); return true; },
                paused ? "Planes y búsquedas reanudados." : "Planes y búsquedas pausados; conservan su progreso."));
        StringBuilder fingerprint = new StringBuilder(selected).append(paused);
        AgentRun chosen = null;
        for (AgentRun run : runs) {
            fingerprint.append(run.id).append(run.status).append(run.updatedAt).append(run.modelCalls).append(run.observations.size());
            if (run.id.equals(selected)) { chosen = run; fingerprint.append(run.encode()); }
        }
        String next = fingerprint.toString(); if (signature.equals(next)) return; signature = next;
        list.removeAllViews(); detail.removeAllViews();
        if (chosen != null) renderDetail(chosen);
        else if (!selected.isEmpty()) text(detail, "Este plan ya no está en el historial reciente.", 16, MUTED);
        if (runs.isEmpty()) text(list, "Aún no hay planes. Crea el primero arriba o di: «trabaja en este objetivo: …».", 16, MUTED);
        for (AgentRun run : runs) button(list, status(run.displayStatus()) + " · " + run.id.substring(0, 8) + "\n" + run.goal,
                () -> { selected = run.id; signature = ""; render(runs, paused); scroll.post(() -> scroll.smoothScrollTo(0, detail.getTop())); });
    }
    private void renderDetail(AgentRun run) {
        text(detail, "Tu objetivo", 22, INK);
        text(detail, run.goal, 18, INK);
        if (run.journalUnavailable) { text(detail, run.error, 16, MUTED); return; }
        text(detail, status(run.displayStatus()) + " · " + run.id.substring(0, 8), 16, MUTED);
        text(detail, "Etapa " + (run.stage + 1) + "/" + AgentRun.MAX_STAGES + " · " + run.stageObservations() + "/" + AgentEngine.MAX_STEPS + " intentos de herramientas · "
                + run.stageModelCalls() + "/" + AgentEngine.MAX_MODEL_CALLS + " consultas al modelo", 14, MUTED);
        if (run.skippedRepeats > 0) text(detail, "Llamadas repetidas evitadas: " + run.skippedRepeats, 15, MUTED);
        if (!run.experience.isEmpty()) text(detail, salve.core.agent.AgentExperience.describe(run.experience), 15, MUTED);
        if (run.pending != null) text(detail, "Pendiente: " + run.pending.tool, 16, MUTED);
        if (!run.outline.isEmpty()) text(detail, "Pasos propuestos\n• " + String.join("\n• ", run.outline), 16, INK);
        if (!run.answer.isEmpty()) {
            String resultLabel = !run.status.equals("SUCCEEDED") ? "Respuesta disponible · revisión incompleta"
                    : "VERIFIED".equals(run.goalVerification) ? "Resultado con comprobación independiente"
                    : "Resultado revisado por el modelo";
            text(detail, resultLabel, 18, INK);
            text(detail, run.answer, 16, INK).setTextIsSelectable(true);
        }
        if (!run.error.isEmpty()) text(detail, run.error, 16, Color.rgb(255, 205, 145));
        for (AgentRun.Observation observation : run.observations) {
            text(detail, observation.tool + " · " + status(observation.status), 16, INK);
            text(detail, observation.text, 15, MUTED).setTextIsSelectable(true);
            if (!observation.sources.isEmpty()) text(detail, "Fuentes consultadas\n" + String.join("\n", observation.sources), 14, MUTED).setTextIsSelectable(true);
        }
        if (!run.providers.isEmpty()) text(detail, "Motor y respuesta de cada consulta\n" + String.join("\n", run.providers), 14, MUTED);
        if (!run.answer.isEmpty()) button(detail, "Llevar resultado al chat", () -> {
            if (!guard()) return;
            setResult(RESULT_OK, new Intent().putExtra(EXTRA_PLAN_ID, run.id)); finish();
        });
        button(detail, "Guardar ficha para otro móvil…", () -> exportTransfer(run));
        if (!run.terminal() || run.status.equals("BLOCKED")) button(detail, "Cancelar este plan",
                () -> change(() -> backend.cancel(run.id), "Plan cancelado. Su historial se conserva."));
        if (run.canResume())
            button(detail, "Continuar este plan", () -> change(() -> backend.resume(run.id), "Plan preparado para continuar; si hay una pausa, reanuda arriba."));
    }
    private interface Change { boolean apply(); }
    private void change(Change action, String success) {
        if (changing || !guard()) return; changing = true; pause.setEnabled(false);
        workExecutor().execute(() -> {
            String result;
            try { result = action.apply() ? success : "El estado del plan cambió. Revisa el resultado actualizado."; }
            catch (RuntimeException error) { result = "No pude aplicar el cambio. Puedes volver a intentarlo."; }
            String message = result;
            deliver(() -> { changing = false; signature = ""; notice.setText(message); refresh(); });
        });
    }
    private LinearLayout column() { LinearLayout layout = new LinearLayout(this); layout.setOrientation(LinearLayout.VERTICAL); return layout; }
    private TextView text(LinearLayout parent, String value, int size, int color) {
        TextView view = new TextView(this); view.setText(value); view.setTextSize(size); view.setTextColor(color);
        view.setPadding(0, dp(10), 0, dp(6)); parent.addView(view); return view;
    }
    private Button button(LinearLayout parent, String value, Runnable action) {
        Button view = new Button(this); view.setText(value); view.setAllCaps(false); view.setMinHeight(dp(48));
        view.setTextColor(INK); view.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(37, 68, 78)));
        view.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2); params.topMargin = dp(8);
        parent.addView(view, params); return view;
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    static String status(String status) {
        switch (status) {
            case "QUEUED": return "En espera";
            case "RUNNING": return "En ejecución";
            case "SUCCEEDED": return "Completado";
            case "SUCCESS": return "Resultado obtenido";
            case "PARTIAL": return "Resultado parcial";
            case "BLOCKED": return "Necesita atención";
            case "CANCELLED": return "Cancelado";
            case "ERROR": return "Error";
            default: return status;
        }
    }
}
