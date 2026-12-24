package salve.services;

/** One non-reusable lease per explicitly initiated voice session. */
public final class VoiceSessionLease {
    private String id;
    private Runnable end;
    private boolean running;
    public synchronized String begin(Runnable callback) {
        if (id != null || callback == null) return null;
        id = java.util.UUID.randomUUID().toString();
        end = callback; running = false; return id;
    }
    public synchronized boolean owns(String expected) { return expected != null && expected.equals(id); }
    public synchronized boolean running(String expected) { return owns(expected) && running; }
    public synchronized boolean markRunning(String expected) {
        if (!owns(expected)) return false;
        running = true; return true;
    }
    public synchronized boolean revoke(String expected) {
        if (!owns(expected)) return false;
        id = null; end = null; running = false; return true;
    }
    public synchronized void endIfCurrent(String expected) {
        if (!running(expected) || end == null) return;
        Runnable call = end; end = null; // duplicate callbacks are no-ops
        call.run();
    }
    public synchronized String current() { return id; }
}
