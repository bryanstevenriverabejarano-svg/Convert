package salve.core.voice;

import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import salve.core.ModelResult;

/** Admission for an explicitly requested audio probe, not audio/identity verification. */
public final class DirectAudioReadiness {
    private DirectAudioReadiness() {}
    public static final long PREPARATION_LIMIT_MS = 90_000L;

    /** Identity is pinned at the user's click and rechecked at capture and inference. Paths stay in RAM. */
    public static final class Request {
        private final String model, companion;
        private final long selection, started;
        private final boolean legacyComparison;
        public Request(String model, String companion, long selection, long started) {
            this(model,companion,selection,started,false);
        }
        public Request(String model,String companion,long selection,long started,boolean legacyComparison) {
            this.legacyComparison=legacyComparison;
            this.model = model;
            this.companion = companion;
            this.selection = selection;
            this.started = started;
        }
        public boolean legacyComparison() { return legacyComparison; }
        public boolean matches(String model, String companion, long selection) {
            return this.model != null && this.companion != null
                    && Objects.equals(this.model, model) && Objects.equals(this.companion, companion)
                    && this.selection == selection;
        }
        public boolean expired(long now) { return now - started >= PREPARATION_LIMIT_MS; }
        private long elapsed(long now) { return Math.max(0L, now - started); }
    }

    /** Snapshot of the local runtime and resources, taken under the same engine lock as load/infer. */
    public static final class State {
        public final String model, companion;
        public final long selection;
        public final boolean available, resident, busy, resources;
        public State(String model, String companion, long selection, boolean available,
                     boolean resident, boolean busy, boolean resources) {
            this.model = model;
            this.companion = companion;
            this.selection = selection;
            this.available = available;
            this.resident = resident;
            this.busy = busy;
            this.resources = resources;
        }
    }

    @FunctionalInterface public interface Loader { void load() throws Exception; }

    /** Success is model readiness only. Never feed audio here, and never choose a fallback model. */
    public static ModelResult prepare(Request request, LongSupplier now, BooleanSupplier cancelled,
                                      Supplier<State> state, Loader loader) {
        ModelResult stopped = stopped(request, now, cancelled);
        if (stopped != null) return stopped;
        try {
            State before = state.get();
            ModelResult rejection = reject(request, before, now);
            if (rejection != null) return rejection;
            stopped = stopped(request, now, cancelled);
            if (stopped != null) return stopped;
            if (!before.resident) loader.load();
            stopped = stopped(request, now, cancelled);
            if (stopped != null) return stopped;
            State after = state.get();
            rejection = reject(request, after, now);
            if (rejection != null) return rejection;
            if (!after.resident) return failure(request, now, ModelResult.Status.UNAVAILABLE,
                    "No se pudo confirmar la carga del modelo local.");
            stopped = stopped(request, now, cancelled);
            return stopped != null ? stopped : ModelResult.success("Modelo local cargado; archivo de oidos presente.",
                    request.elapsed(now.getAsLong()));
        } catch (Exception | LinkageError | OutOfMemoryError error) {
            stopped = stopped(request, now, cancelled);
            if (stopped != null) return stopped;
            if (error instanceof CancellationException) return failure(request, now, ModelResult.Status.CANCELLED,
                    "Preparacion detenida por cancelacion o recursos.");
            return failure(request, now, ModelResult.Status.ERROR,
                    "No se pudo preparar el modelo local; revisa su registro y la RAM.");
        }
    }

    private static ModelResult reject(Request request, State state, LongSupplier now) {
        if (!request.matches(state.model, state.companion, state.selection) || !state.available)
            return failure(request, now, ModelResult.Status.UNAVAILABLE,
                    "El modelo seleccionado o su archivo local de oidos no estan disponibles.");
        if (state.busy || !state.resources) return failure(request, now, ModelResult.Status.UNAVAILABLE,
                "Espera a que termine la carga y haya RAM y temperatura adecuadas.");
        return null;
    }

    private static ModelResult stopped(Request request, LongSupplier now, BooleanSupplier cancelled) {
        if (cancelled.getAsBoolean()) return failure(request, now, ModelResult.Status.CANCELLED,
                "Preparacion cancelada.");
        if (request.expired(now.getAsLong())) return failure(request, now, ModelResult.Status.TIMEOUT,
                "Limite de preparacion alcanzado; no se activo el microfono.");
        return null;
    }

    private static ModelResult failure(Request request, LongSupplier now, ModelResult.Status status, String error) {
        return ModelResult.failure(status, error, request.elapsed(now.getAsLong()));
    }
}
