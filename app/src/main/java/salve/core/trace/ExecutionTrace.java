package salve.core.trace;

import android.content.Context;
import java.io.File;

/** One trace per conversation worker turn. Unrelated/background threads cannot inherit its notes. */
public final class ExecutionTrace {
    private static ExecutionJournal journal;
    private static File journalPath;
    private static final class Handle {
        final ExecutionJournal owner; final String id;
        Handle(ExecutionJournal owner, String id) { this.owner = owner; this.id = id; }
    }
    private static final ThreadLocal<Handle> current = new ThreadLocal<>();
    // Sidecar for timing only; a drawing or research task can still start its own journal.
    private static final ThreadLocal<Handle> conversationMetrics = new ThreadLocal<>();
    private ExecutionTrace() { }
    public static synchronized ExecutionJournal journal(Context context) {
        File expected = new File(context.getApplicationContext().getNoBackupFilesDir(), "execution-trace");
        // Test/application contexts can change over the lifetime of a process.
        // Never expose the previous context's journal from a static singleton.
        if (journal == null || journalPath == null || !journalPath.equals(expected)) {
            journal = new ExecutionJournal(expected);
            journalPath = expected;
        }
        return journal;
    }
    public static void begin(Context context, String type, String request) {
        if (current.get() != null) return;
        ExecutionJournal owner = journal(context);
        String id = owner.begin(type, request);
        if (id != null) current.set(new Handle(owner, id));
    }
    /**
     * Starts a private performance record on the conversation worker thread, without changing
     * the current drawing/research trace. Repeated calls within one turn are idempotent.
     * No message, answer, prompt, memory or tool argument is written to this record.
     */
    public static void beginConversationMetrics(Context context) {
        if (conversationMetrics.get() != null || current.get() != null) return;
        ExecutionJournal owner = journal(context);
        String id = owner.begin("Conversación · rendimiento",
                "Métricas técnicas del turno, sin guardar mensajes ni respuestas.");
        if (id != null) conversationMetrics.set(new Handle(owner, id));
    }
    private static boolean isPerformanceNote(String kind) {
        return "VELOCIDAD".equals(kind) || "RENDIMIENTO DEL MODELO".equals(kind)
                || "TIEMPO DEL TURNO".equals(kind);
    }
    public static void note(String kind, String text) {
        Handle task = current.get();
        if (task != null) task.owner.append(task.id, kind, text);
        Handle metric = conversationMetrics.get();
        if (metric != null && isPerformanceNote(kind)) {
            String safe = PerformanceMetric.metricText(kind, text);
            if (safe != null) metric.owner.append(metric.id, kind, safe);
        }
    }
    public static boolean active() { return current.get() != null; }
    public static void finish(String status) {
        Handle task = current.get(); current.remove();
        Handle metric = conversationMetrics.get(); conversationMetrics.remove();
        if (task != null) task.owner.finish(task.id, status);
        if (metric != null) metric.owner.finish(metric.id, status);
    }
}
