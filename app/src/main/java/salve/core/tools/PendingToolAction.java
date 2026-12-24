package salve.core.tools;

/** Acción de herramienta preparada por el modelo y pendiente de aprobación humana. */
public final class PendingToolAction {
    public enum Type { TAP, TAP_NODE, WRITE_TEXT, DEPLOY_WEB,
        /** Tocar lo que Bryan nombró («Clásicos», «el play»): Salve lo localiza y lo señala con el puntero. */
        TAP_TARGET,
        /** Escribir en el campo que Bryan nombró (o en el único campo visible). */
        WRITE_TARGET }

    private static final int MAX_TEXT_CHARS = 2_000;
    private static final int MAX_HTML_CHARS = 100_000;
    private static final int MAX_TARGET_CHARS = 160;

    private final Type type;
    private final int firstNumber;
    private final int secondNumber;
    private final String payload;
    private final long createdAtMillis;
    private final String target;
    private boolean expired;

    private PendingToolAction(Type type, int firstNumber, int secondNumber,
                              String payload, long createdAtMillis) {
        this(type, firstNumber, secondNumber, payload, "", createdAtMillis);
    }

    private PendingToolAction(Type type, int firstNumber, int secondNumber,
                              String payload, String target, long createdAtMillis) {
        if(target!=null && target.codePoints().anyMatch(c->Character.isISOControl(c)||Character.getType(c)==Character.FORMAT))
            throw new IllegalArgumentException("Etiqueta no válida");
        this.target = target == null ? "" : target.trim();
        this.type = type;
        this.firstNumber = firstNumber;
        this.secondNumber = secondNumber;
        this.payload = payload == null ? "" : payload;
        this.createdAtMillis = createdAtMillis;
    }

    public static PendingToolAction tap(int x, int y, long now) {
        return new PendingToolAction(Type.TAP, coordinate(x), coordinate(y), "", now);
    }

    public static PendingToolAction tapNode(int nodeId, long now) {
        if (nodeId <= 0) throw new IllegalArgumentException("Elemento no válido");
        return new PendingToolAction(Type.TAP_NODE, nodeId, 0, "", now);
    }

    public static PendingToolAction writeText(String text, long now) {
        return new PendingToolAction(Type.WRITE_TEXT, 0, 0, limit(text, MAX_TEXT_CHARS), now);
    }

    public static PendingToolAction deployWeb(String html, long now) {
        return new PendingToolAction(Type.DEPLOY_WEB, 0, 0, limit(html, MAX_HTML_CHARS), now);
    }

    /** {@code target}: el elemento tal como lo nombró Bryan. */
    public static PendingToolAction tapTarget(String target, long now) {
        if (target == null || target.trim().isEmpty()) throw new IllegalArgumentException("Falta objetivo");
        return new PendingToolAction(Type.TAP_TARGET, 0, 0, "", limit(target, MAX_TARGET_CHARS), now);
    }

    /** {@code field} puede estar vacío: entonces vale el único campo de texto visible. */
    public static PendingToolAction writeInto(String field, String text, long now) {
        return new PendingToolAction(Type.WRITE_TARGET, 0, 0, limit(text, MAX_TEXT_CHARS),
                limit(field, MAX_TARGET_CHARS), now);
    }

    private static int coordinate(int value) {
        if (value < 0 || value > 10_000) throw new IllegalArgumentException("Coordenada fuera de límites");
        return value;
    }

    private static String limit(String value, int maxChars) {
        if (value == null) return "";
        if (value.length() > maxChars || value.indexOf('\0') >= 0)
            throw new IllegalArgumentException("Contenido fuera de límites; no se ha recortado");
        return value;
    }

    public synchronized boolean isExpired(long now, long ttlMillis) {
        expired = expired || ttlMillis < 0 || createdAtMillis < 0 || now < createdAtMillis || now - createdAtMillis > ttlMillis;
        return expired;
    }

    public String describe() {
        switch (type) {
            case TAP: return "tocar la pantalla en X:" + firstNumber + " Y:" + secondNumber;
            case TAP_NODE: return "tocar el elemento de pantalla " + firstNumber;
            case WRITE_TEXT: return "escribir " + payload.length() + " caracteres en la aplicación actual";
            case TAP_TARGET: return "tocar «" + target + "»";
            case WRITE_TARGET: return "escribir " + payload.length() + " caracteres en "
                    + (target.isEmpty() ? "el campo de texto" : "«" + target + "»");
            case DEPLOY_WEB: return "guardar un borrador HTML local de " + payload.length() + " caracteres";
            default: return "usar una herramienta";
        }
    }

    public Type getType() { return type; }
    public int getFirstNumber() { return firstNumber; }
    public int getSecondNumber() { return secondNumber; }
    public String getPayload() { return payload; }
    public String getTarget() { return target; }
    public long getCreatedAtMillis() { return createdAtMillis; }
}
