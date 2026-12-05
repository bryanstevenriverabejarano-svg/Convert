package salve.core;

/** Resultado tipado de una inferencia; evita tratar mensajes de error como respuestas. */
public final class ModelResult {
    public enum Status { SUCCESS, UNAVAILABLE, TIMEOUT, CANCELLED, ERROR }

    private final Status status;
    private final String text;
    private final String error;
    private final long latencyMillis;
    private final String provider;
    private final boolean phoneFallback;

    private ModelResult(Status status, String text, String error, long latencyMillis) {
        this(status, text, error, latencyMillis, null, false);
    }

    private ModelResult(Status status, String text, String error, long latencyMillis, String provider, boolean phoneFallback) {
        this.provider = provider;
        this.phoneFallback = phoneFallback;
        this.status = status;
        this.text = text;
        this.error = error;
        this.latencyMillis = Math.max(0L, latencyMillis);
    }

    public static ModelResult success(String text, long latencyMillis) {
        return new ModelResult(Status.SUCCESS, text == null ? "" : text, null, latencyMillis);
    }

    public static ModelResult failure(Status status, String error, long latencyMillis) {
        if (status == Status.SUCCESS) throw new IllegalArgumentException("SUCCESS requiere texto");
        return new ModelResult(status, null, error, latencyMillis);
    }

    public ModelResult withProvider(String name) { return new ModelResult(status, text, error, latencyMillis, name, phoneFallback); }
    /** Keep routing evidence when structured output is converted to display text. */
    public ModelResult withDisplayText(String displayText) {
        if (!isSuccess()) throw new IllegalStateException("No hay respuesta para mostrar");
        return new ModelResult(status, displayText, null, latencyMillis, provider, phoneFallback);
    }

    public ModelResult withPhoneFallback() {
        return isSuccess() ? new ModelResult(status, text, error, latencyMillis, provider, true) : this;
    }

    public String responseOrigin() {
        if (!isSuccess()) return null;
        if (phoneFallback) return "Móvil (nodo no disponible)";
        if (provider == null || provider.isEmpty()) return null;
        if (provider.startsWith("Nodo ") || provider.startsWith("Gemini ")) return provider;
        return "Móvil";
    }

    public String getProvider() { return provider; }

    public boolean isSuccess() { return status == Status.SUCCESS; }
    public Status getStatus() { return status; }
    public String getText() { return text; }
    public String getError() { return error; }
    public long getLatencyMillis() { return latencyMillis; }
}
