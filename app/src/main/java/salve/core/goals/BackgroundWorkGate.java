package salve.core.goals;

/** Shared app-process arbitration; journals and durable per-task leases remain authoritative. */
public final class BackgroundWorkGate {
    private int conversations;
    private boolean background;
    public synchronized void beginConversation() { conversations++; }
    public synchronized void endConversation() { if (conversations > 0) conversations--; }
    public synchronized boolean conversationActive() { return conversations > 0; }
    public synchronized boolean tryBackground() {
        if (background || conversations > 0) return false;
        background = true; return true;
    }
    public synchronized void endBackground() { background = false; }
}
