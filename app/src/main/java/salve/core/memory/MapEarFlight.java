package salve.core.memory;

/** Single explicit map-ear request. A cancelled request never revives or admits a late callback. */
public final class MapEarFlight {
    public enum Phase { PREPARING, CAPTURING, READY, DECODING, CANCELLED, TERMINATED }
    public enum Terminal { ALREADY, CANCELLED, NO_RESULT, RESULT }
    private Phase phase = Phase.PREPARING;
    private boolean finishRequested;

    public synchronized Phase phase() { return phase; }
    public synchronized boolean startCapture() {
        if (phase != Phase.PREPARING) return false;
        phase = Phase.CAPTURING; return true;
    }
    public synchronized boolean captureReady() {
        if (phase != Phase.CAPTURING) return false;
        phase = Phase.READY; return true;
    }
    /** A finish click before actual PCM readiness cannot submit an empty clip. */
    public synchronized boolean requestFinish() {
        if (phase != Phase.READY || finishRequested) return false;
        finishRequested = true; return true;
    }
    public synchronized boolean startDecode() {
        if (phase != Phase.READY) return false;
        phase = Phase.DECODING; return true;
    }
    public synchronized boolean allowsResult() { return phase == Phase.DECODING; }
    public synchronized boolean stopped() { return phase == Phase.CANCELLED || phase == Phase.TERMINATED; }
    public synchronized void cancel() {
        if (phase != Phase.TERMINATED) phase = Phase.CANCELLED;
    }
    /** Release the external lease exactly once, only after the actual worker has ended. */
    public synchronized Terminal finish() {
        if (phase == Phase.TERMINATED) return Terminal.ALREADY;
        Phase previous = phase;
        phase = Phase.TERMINATED;
        if (previous == Phase.CANCELLED) return Terminal.CANCELLED;
        return previous == Phase.DECODING ? Terminal.RESULT : Terminal.NO_RESULT;
    }
    public synchronized boolean terminate() { return finish() != Terminal.ALREADY; }
}
