package salve.core;

/** Resultado tipado de una inferencia; evita tratar mensajes de error como respuestas. */
public final class ModelResult {
    public enum Status { SUCCESS, PARTIAL, UNAVAILABLE, TIMEOUT, CANCELLED, ERROR, EMPTY, PENDING }

    private final Status status;
    private final String text;
    private final String error;
    private final long latencyMillis;
    private final long inferenceMillis;
    private final String provider;
    private final boolean phoneFallback;

    private ModelResult(Status status, String text, String error, long latencyMillis) {
        this(status, text, error, latencyMillis, null, false, latencyMillis);
    }

    private ModelResult(Status status, String text, String error, long latencyMillis, String provider, boolean phoneFallback, long inferenceMillis) {
        this.provider = provider;
        this.phoneFallback = phoneFallback;
        this.status = status;
        this.text = text;
        this.error = error;
        this.latencyMillis = Math.max(0L, latencyMillis);
        this.inferenceMillis = Math.max(0L, Math.min(this.latencyMillis,inferenceMillis));
    }

    private static boolean hasVisibleText(String text) {
        return text!=null&&text.codePoints().anyMatch(c->!Character.isWhitespace(c)&&!Character.isSpaceChar(c)&&!Character.isISOControl(c)&&Character.getType(c)!=Character.FORMAT&&Character.getType(c)!=Character.SURROGATE&&c!=0x034f);
    }

    public static ModelResult success(String text, long latencyMillis) {
        if (!hasVisibleText(text)) return failure(Status.EMPTY, "El modelo no devolvió texto público", latencyMillis);
        return new ModelResult(Status.SUCCESS, text, null, latencyMillis);
    }

    /** A controller has handed the action to the approval or result UI, not completed it. */
    public static ModelResult pending(long latencyMillis) {
        return new ModelResult(Status.PENDING, null, null, latencyMillis);
    }

    public static ModelResult partial(String text, String reason, long latencyMillis) {
        return new ModelResult(Status.PARTIAL, text == null ? "" : text, reason, latencyMillis);
    }
    /** Internal typed signal from a runtime; never classified as a broken accelerator. */
    public static final class Incomplete extends RuntimeException {
        public final String partialText;
        public Incomplete(String text, String reason) { super(reason); partialText = text; }
    }

    public static ModelResult failure(Status status, String error, long latencyMillis) {
        if (status == null || status == Status.SUCCESS) throw new IllegalArgumentException("SUCCESS requiere texto");
        return new ModelResult(status, null, error, latencyMillis);
    }

    public ModelResult withProvider(String name) { return new ModelResult(status, text, error, latencyMillis, name, phoneFallback, inferenceMillis); }
    /** Keep routing evidence when structured output is converted to display text. */
    public ModelResult withDisplayText(String displayText) {
        if (!isSuccess()) throw new IllegalStateException("No hay respuesta para mostrar");
        if (!hasVisibleText(displayText))
            return new ModelResult(Status.EMPTY, null, "La respuesta pública quedó vacía", latencyMillis, provider, phoneFallback, inferenceMillis);
        return new ModelResult(status, displayText, null, latencyMillis, provider, phoneFallback, inferenceMillis);
    }

    private ModelResult withRoute(boolean fallback) {
        return new ModelResult(status, text, error, latencyMillis, provider, fallback, inferenceMillis);
    }
    public ModelResult withEndToEndLatency(long millis) {
        return new ModelResult(status, text, error, Math.max(latencyMillis, millis), provider, phoneFallback, inferenceMillis);
    }
    public ModelResult withPhoneFallback() {
        return isSuccess() ? new ModelResult(status, text, error, latencyMillis, provider, true, inferenceMillis) : this;
    }

    public String responseOrigin() {
        if (!isSuccess()) return null;
        if (phoneFallback) return "Móvil (nodo no disponible)";
        if (provider == null || provider.isEmpty() || provider.length()>160 || provider.codePoints().anyMatch(c->Character.isISOControl(c)||Character.getType(c)==Character.FORMAT||Character.getType(c)==Character.SURROGATE||Character.getType(c)==Character.LINE_SEPARATOR||Character.getType(c)==Character.PARAGRAPH_SEPARATOR)) return null;
        if (provider.startsWith("Nodo ") || provider.startsWith("Gemini ")) return provider;
        if (java.util.Arrays.asList("Gemma","Gemma local","Gemma 4 E2B","Gemma 4 E4B","Gemma 4 E4B sin censura","Gemma 4 E2B sin censura","Dolphin 3.0 Llama 3.1 8B","Dolphin 3.0 Llama 3.2 3B","Modelo importado").contains(provider))return "Móvil";
        return null;
    }

    public String getProvider() { return provider; }

    public boolean isSuccess() { return status == Status.SUCCESS; }
    public Status getStatus() { return status; }
    public String getText() { return text; }
    public String getError() { return error; }
    public long getLatencyMillis() { return latencyMillis; }
    public long getInferenceMillis() { return inferenceMillis; }
    public long getRoutingMillis() { return latencyMillis - inferenceMillis; }
}
