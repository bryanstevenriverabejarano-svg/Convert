package salve.core.memory;

/** Solicitud de borrado pendiente de confirmación humana. */
public final class PendingMemoryDeletion {
    private final MemoryForgetRequest request;
    private final long requestedAtMillis, generation;
    private boolean expired;

    public PendingMemoryDeletion(MemoryForgetRequest request, long requestedAtMillis) {
        this(request, requestedAtMillis, -1);
    }
    public PendingMemoryDeletion(MemoryForgetRequest request, long requestedAtMillis, long generation) {
        if (request == null) throw new IllegalArgumentException("request no puede ser null");
        this.request = request;
        this.requestedAtMillis = requestedAtMillis;
        this.generation = generation;
    }

    public boolean sameSession(long value) { return generation == value; }

    public MemoryForgetRequest getRequest() {
        return request;
    }

    public synchronized boolean isExpired(long nowMillis, long ttlMillis) {
        if (requestedAtMillis < 0 || ttlMillis < 0 || nowMillis < requestedAtMillis
                || nowMillis - requestedAtMillis > ttlMillis) expired = true;
        return expired;
    }
}
