package salve.core.compute;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import salve.core.ModelResult;

/** Bounded whole-task offload. No executable tasks, provisioning, weights or memory replication. */
public final class ComputeRouter {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[^\\p{Cntrl}]{1,120}");

    public static final int MAX_NODES = 4, MAX_PROMPT_CHARS = 48000, MAX_OUTPUT_TOKENS = 2048;
    public static final Set<String> ROLES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "CONVERSACIONAL", "REFLEXION", "SISTEMA", "PLANIFICADOR", "OBSERVADOR", "SINTETIZADOR",
            "EVALUADOR", "CREADOR", "CURIOSO", "NARRADOR", "SALVENTE")));
    public static final class Health {
        public final String model;
        public final int freeSlots, maxPromptChars, maxOutputTokens;
        public Health(String model, int freeSlots, int maxPromptChars, int maxOutputTokens) {
            if (model == null || !REGEX_1.matcher(model).matches() || freeSlots < 0 || freeSlots > 32
                    || maxPromptChars < 1 || maxPromptChars > MAX_PROMPT_CHARS
                    || maxOutputTokens < 1 || maxOutputTokens > MAX_OUTPUT_TOKENS)
                throw new IllegalArgumentException("Capacidad inválida");
            this.model = model; this.freeSlots = freeSlots;
            this.maxPromptChars = maxPromptChars; this.maxOutputTokens = maxOutputTokens;
        }
        /** Telemetría opcional del nodo (vacía si no la informa): GPU, VRAM y roles. */
        public String gpu = ""; public double vramUsedGb = Double.NaN, vramTotalGb = Double.NaN; public int gpuLoad = -1;
        public java.util.List<String> roles = java.util.Collections.emptyList();
        /** «RTX 4070 · 6,2 / 12,0 GB de VRAM · 35 %»; vacío si no hay datos. */
        public String telemetry() {
            if (gpu.isEmpty()) return "";
            StringBuilder out = new StringBuilder(gpu);
            if (!Double.isNaN(vramUsedGb) && !Double.isNaN(vramTotalGb))
                out.append(String.format(java.util.Locale.forLanguageTag("es"), " · %.1f / %.1f GB de VRAM", vramUsedGb, vramTotalGb));
            if (gpuLoad >= 0) out.append(" · ").append(gpuLoad).append(" %");
            return out.toString();
        }
    }
    public interface Transport {
        Health health(ComputeNode node, BooleanSupplier stopped) throws IOException;
        String generate(ComputeNode node, Health health, String id, String role, String prompt,
                        BooleanSupplier stopped) throws IOException;
    }
    private final Transport transport;
    private final LongSupplier clock;
    private final Map<String, Long> retryAfter = new HashMap<>();
    private final Map<String, Long> measured = new HashMap<>();
    private static final long PROBE_BUDGET_MS = 6_000;
    private volatile String status = "Nodos: sin tareas delegadas";
    public ComputeRouter(Transport transport, LongSupplier clock) { this.transport = transport; this.clock = clock; }
    public String status() { return status; }
    public static boolean heavy(String role, int promptChars) {
        return promptChars >= 6000 || Arrays.asList("NARRADOR", "REFLEXION", "SINTETIZADOR", "EVALUADOR", "CREADOR", "SALVENTE").contains(role);
    }
    public synchronized ModelResult generate(List<ComputeNode> nodes, boolean enabled, String role, String prompt,
            BooleanSupplier stopped, Supplier<ModelResult> local) {
        return generate(nodes, enabled, role, prompt, stopped, local, false);
    }

    /**
     * Para trabajos que quien llama quiere en un nodo aunque el prompt sea corto (p. ej. escribir un parche
     * de su propio código): se salta la regla de «tarea pesada». Todo lo demás es igual: mismos límites,
     * un solo nodo y, si no hay ninguno utilizable, {@code local}.
     */
    public synchronized ModelResult generateOnNode(List<ComputeNode> nodes, String role, String prompt,
            BooleanSupplier stopped, Supplier<ModelResult> local) {
        return generate(nodes, true, role, prompt, stopped, local, true);
    }

    private ModelResult generate(List<ComputeNode> nodes, boolean enabled, String role, String prompt,
            BooleanSupplier stopped, Supplier<ModelResult> local, boolean wanted) {
        long start = clock.getAsLong();
        if (stopped.getAsBoolean() || Thread.currentThread().isInterrupted()) return cancelled();
        if (!enabled || !ROLES.contains(role) || prompt == null || prompt.trim().isEmpty()
                || !(wanted || heavy(role, prompt.length())) || prompt.length() > MAX_PROMPT_CHARS) return local.get();
        retryAfter.keySet().retainAll(nodeIds(nodes));
        measured.keySet().removeIf(k -> !nodeIds(nodes).contains(k.split("/",2)[0]));
        final long probeDeadline = start + PROBE_BUDGET_MS;
        ComputeNode selected = null; Health selectedHealth = null;
        java.util.concurrent.atomic.AtomicBoolean deadlineExpired = new java.util.concurrent.atomic.AtomicBoolean();
        try {
            int visited = 0;
            for (ComputeNode node : nodes) {
                if (stopped.getAsBoolean()) throw new CancellationException();
                if (++visited > MAX_NODES || clock.getAsLong() >= probeDeadline) break;
                if (retryAfter.getOrDefault(node.id, 0L) > clock.getAsLong()) continue;
                try {
                    Health health = transport.health(node, () -> stopped.getAsBoolean() || clock.getAsLong() >= probeDeadline);
                    Long current = measured.get(node.id + "/" + role);
                    Long incumbent = selected == null ? null : measured.get(selected.id + "/" + role);
                    boolean preferred = selectedHealth == null || (current != null && incumbent != null
                            ? current < incumbent : health.freeSlots > selectedHealth.freeSlots);
                    if (health.freeSlots > 0 && prompt.length() <= health.maxPromptChars && preferred) {
                        selected = node; selectedHealth = health;
                    }
                } catch (CancellationException budget) {
                    if (stopped.getAsBoolean() || Thread.currentThread().isInterrupted()) throw budget;
                    if (clock.getAsLong() >= probeDeadline) break;
                    throw budget;
                } catch (IOException | IllegalArgumentException unavailable) {
                    retryAfter.put(node.id, clock.getAsLong() + 60_000);
                }
            }
            if (selected != null) {
                if (stopped.getAsBoolean()) throw new CancellationException();
                status = "Nodo: " + selected.name + " · procesando";
                long inferenceStart = clock.getAsLong();
                final long responseDeadline = inferenceStart + 50_000;
                String text = transport.generate(selected, selectedHealth, UUID.randomUUID().toString(), role, prompt,
                        () -> {
                            if (stopped.getAsBoolean()) return true;
                            if (clock.getAsLong() >= responseDeadline) { deadlineExpired.set(true); return true; }
                            return false;
                        });
                measured.put(selected.id + "/" + role, Math.max(0, clock.getAsLong()-inferenceStart));
                if (clock.getAsLong() >= responseDeadline) deadlineExpired.set(true);
                if (stopped.getAsBoolean() || deadlineExpired.get()) throw new CancellationException();
                text = salve.core.ThinkingFilter.strip(text);
                if (text == null || text.trim().isEmpty() || text.length() > 64000) throw new IOException("Respuesta inválida");
                status = "Nodo: " + selected.name + " · respuesta recibida";
                return ModelResult.success(text, clock.getAsLong() - inferenceStart)
                        .withEndToEndLatency(clock.getAsLong() - start).withProvider("Nodo " + selected.name + " / " + selectedHealth.model);
            }
        } catch (CancellationException cancelled) {
            if (!deadlineExpired.get() || stopped.getAsBoolean() || Thread.currentThread().isInterrupted()) { status = "Nodos: tarea cancelada"; return cancelled(); }
            // Deadline expiry: no second remote attempt.
            if (selected != null) retryAfter.put(selected.id, clock.getAsLong() + 60_000);
        }
        catch (IOException | IllegalArgumentException failure) {
            if (selected != null) retryAfter.put(selected.id, clock.getAsLong() + 60_000);
            // No second inference on another node: a timed-out request might still be finishing.
        }
        if (stopped.getAsBoolean() || Thread.currentThread().isInterrupted()) return cancelled();
        status = "Nodos: sin resultado disponible · respaldo en el móvil";
        ModelResult fallback = local.get().withEndToEndLatency(clock.getAsLong() - start);
        return wanted || nodes.isEmpty() ? fallback : fallback.withPhoneFallback();
    }
    private static Set<String> nodeIds(List<ComputeNode> nodes) {
        Set<String> ids = new HashSet<>(); for (ComputeNode node : nodes) ids.add(node.id); return ids;
    }
    private static ModelResult cancelled() { return ModelResult.failure(ModelResult.Status.CANCELLED, "Tarea cancelada", 0); }
}
