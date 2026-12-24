package salve.core.voice;

/** One pending interruption only after capture releases; revocation wins over a delayed callback. */
final class BargeInDelivery {
    private int owner;
    private boolean pending, released;
    synchronized void begin(int generation) { owner=generation; pending=false; released=false; }
    synchronized void revoke() { pending=false; released=false; owner=0; }
    synchronized boolean released(int generation, boolean detected) {
        if (owner!=generation || generation<=0 || released) return false;
        released=true; pending=detected; return pending;
    }
    synchronized boolean consume(int generation) {
        if (owner!=generation || !pending) return false;
        pending=false; return true;
    }
}
