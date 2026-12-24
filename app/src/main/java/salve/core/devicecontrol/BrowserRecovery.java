package salve.core.devicecontrol;

/** Recovery of the initial search GET only; no replay of forms, clicks, or device actions. */
public final class BrowserRecovery {
    public enum State { IDLE, LOADING, WAITING_NETWORK, READY, PAUSED, FAILED }
    public static final int MAX_RETRIES = 2;
    public static final long ATTEMPT_TIMEOUT_MS = 25000;
    public static final long SESSION_TIMEOUT_MS = 120000;
    private State state = State.IDLE;
    private String url = "";
    private boolean retryable;
    private int retries;
    private long started, attemptStarted, generation;
    private String destination = "";
    public synchronized long generation() { return generation; }
    public synchronized void begin(String url, boolean network, long now) {
        generation++; retries=0;
        if (url==null || url.trim().isEmpty() || now<0) { this.url=""; destination=""; retryable=false; state=State.FAILED; return; }
        this.url = url; destination = url; retryable = true; started = now; attemptStarted = now;
        state = network ? State.LOADING : State.WAITING_NETWORK;
    }
    public synchronized void userInteraction() {
        retryable = false;
        // A later manual navigation can display progress, without reviving automatic recovery.
        if (state == State.FAILED || state == State.PAUSED || state == State.WAITING_NETWORK) state = State.IDLE;
    }
    public synchronized void navigation(String method, String destination) {
        if (!"GET".equals(method) || !url.equals(destination)) retryable = false;
    }
    public synchronized void started(long attempt, String url) {
        if (attempt == generation && url != null) destination = url;
    }
    public synchronized boolean ready(long attempt, String url) {
        if (attempt != generation || !destination.equals(url) || state == State.PAUSED || state == State.FAILED
                || state == State.WAITING_NETWORK) return false;
        if (state == State.LOADING) state = State.READY;
        return true;
    }
    /** For non-network pure tests that have no separate callback identity. */
    @Deprecated public synchronized void ready() { ready(generation, destination); }
    public synchronized boolean current(long attempt, String url) {
        return attempt == generation && destination.equals(url);
    }
    public synchronized void failed(boolean transientFailure) {
        if (state != State.LOADING) return;
        state = transientFailure && retryable && retries < MAX_RETRIES ? State.WAITING_NETWORK : State.FAILED;
    }
    public synchronized void pause() { generation++; state = State.PAUSED; retryable = false; }
    public synchronized boolean retry(boolean network, long now) {
        if (state != State.WAITING_NETWORK) return false;
        if (!retryable || retries >= MAX_RETRIES || started < 0 || now < started || now - started >= SESSION_TIMEOUT_MS) {
            state = State.FAILED; return false;
        }
        if (!network) return false;
        retries++; generation++; destination = url; attemptStarted = now; state = State.LOADING; return true;
    }
    public synchronized boolean timedOut(long now) {
        return state == State.LOADING && (now < attemptStarted || now - attemptStarted >= ATTEMPT_TIMEOUT_MS || now - started >= SESSION_TIMEOUT_MS);
    }
    public synchronized State state() { return state; }
    public synchronized String url() { return url; }
    public synchronized int retries() { return retries; }
}
