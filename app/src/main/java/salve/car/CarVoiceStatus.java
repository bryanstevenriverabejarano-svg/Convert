package salve.car;

import java.util.concurrent.CopyOnWriteArrayList;
import salve.core.text.FastText;

/** Generic public state only: never the contents of a conversation. */
public final class CarVoiceStatus {
    public interface Listener { void onChanged(); }
    private static volatile String session, state;
    private static final CopyOnWriteArrayList<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private CarVoiceStatus() { }
    public static synchronized void set(String id, String value) {
        if (id == null) return;
        String next = generic(value);
        if (id.equals(session) && next.equals(state)) return;
        session = id; state = next; changed();
    }
    public static synchronized void clear(String id) {
        if (id == null || !id.equals(session)) return;
        session = null; state = null; changed();
    }
    /** Kept for older callers/tests: arbitrary text is never published. */
    public static synchronized void set(String value) {
        if (value == null) { session = null; state = null; changed(); }
        else { state = generic(value); changed(); }
    }
    public static String generic(String text) {
        if (text == null) return "Conversación por voz activa";
        String n = FastText.fold(text);
        if (n.equals("escuchando") || n.startsWith("te escucho") || n.startsWith("preparando el microfono")) return "Escuchando";
        if (n.equals("procesando") || n.startsWith("preparando respuesta") || n.startsWith("pensando")) return "Procesando";
        if (n.equals("respondiendo") || n.startsWith("salve esta hablando") || n.startsWith("hablando")) return "Respondiendo";
        return "Conversación por voz activa";
    }
    /** No private reply is retained, even while active. */
    public static void reply(String ignored) { }
    public static String lastReply() { return null; }
    static final int REPLY_MAX = 120;
    /** Unicode-safe truncation helper, never used to publish private text. */
    static String shorten(String text) {
        if (text == null) return null;
        String clean = FastText.collapseSpaces(text).trim();
        if (clean.isEmpty()) return null;
        if (clean.codePointCount(0, clean.length()) <= REPLY_MAX) return clean;
        int limit = clean.offsetByCodePoints(0, REPLY_MAX - 1);
        int space = clean.lastIndexOf(' ', limit);
        return clean.substring(0, space > limit / 2 ? space : limit).trim() + "…";
    }
    public static boolean active() { return session != null && state != null; }
    public static String sessionId() { return session; }
    public static String line() { return active() ? state : "Conversación de voz inactiva"; }
    public static String hint() { return active() ? "Puedes terminar la conversación vigente." : "Inicia la conversación explícitamente en el móvil, estacionado."; }
    private static void changed() {
        for (Listener listener : LISTENERS) try { listener.onChanged(); } catch (RuntimeException ignored) { }
    }
    public static void addListener(Listener l) { if (l != null) LISTENERS.addIfAbsent(l); }
    public static void removeListener(Listener l) { LISTENERS.remove(l); }
}
