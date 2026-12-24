package salve.core;

import java.util.Locale;

/**
 * One-shot state for the explicit conversation reset. No text from an LLM
 * (or from a remembered conversation) constitutes device authentication.
 * Times are monotonic; the owner must review the exact operation on screen.
 */
final class CortexSeguridad {
    static final long TTL_MS = 60_000L;
    private long serial;
    private long active;
    private long start;
    private long authenticatedGeneration;
    private long initialGeneration;
    private boolean authenticated;
    private boolean reviewed;

    static boolean resetRequested(String input) {
        return "reinicia tu mente".equals(normalize(input));
    }
    static boolean broadForgetRequested(String input) {
        return "olvida todo".equals(normalize(input));
    }
    static boolean cancelRequested(String input) {
        String text = normalize(input);
        return "cancelar reinicio".equals(text) || "cancela el reinicio".equals(text)
                || "cancelar".equals(text);
    }
    private static String normalize(String input) {
        if (input == null) return "";
        return input.trim().toLowerCase(Locale.ROOT).replaceFirst("^salve[ ,]+", "")
                .replaceFirst("[.!]+$", "").trim().replaceAll("\\s+", " ");
    }

    synchronized long begin(long now, long generation) {
        active = ++serial;
        start = now;
        initialGeneration = generation;
        authenticated = false;
        reviewed = false;
        return active;
    }
    synchronized boolean authenticated(long token, long now, long generation) {
        if (!valid(token, now) || authenticated || generation != initialGeneration + 1) return false;
        authenticated = true;
        authenticatedGeneration = generation;
        return true;
    }
    synchronized boolean confirm(long token, long now, long generation, boolean accepted) {
        if (!valid(token, now) || !authenticated || reviewed || generation != authenticatedGeneration) return false;
        if (!accepted) { cancel(); return false; }
        reviewed = true;
        return true;
    }
    synchronized boolean consume(long token, long now, long generation) {
        if (!valid(token, now) || !authenticated || !reviewed || generation != authenticatedGeneration) return false;
        cancel();
        return true;
    }
    synchronized boolean pending(long token, long now) { return valid(token, now); }
    private boolean valid(long token, long now) {
        return active != 0 && active == token && now >= start && now - start < TTL_MS;
    }
    synchronized boolean cancel() {
        boolean hadPending = active != 0;
        active = 0;
        authenticated = false;
        reviewed = false;
        return hadPending;
    }
    synchronized void cancel(long token) {
        if (active == token) cancel();
    }
}
