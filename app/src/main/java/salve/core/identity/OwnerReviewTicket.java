package salve.core.identity;

/** Fresh native verification, short lifetime and one-shot explicit acceptance. Never stored on disk. */
public final class OwnerReviewTicket {
    public static final long TTL_MS = 60_000L;
    private final long requested, original;
    private long verified;
    private boolean authenticated, done;
    public OwnerReviewTicket(long requested, long generation) {
        this.requested = requested; this.original = generation;
    }
    private boolean live(long now) { return !done && now >= requested && now - requested < TTL_MS; }
    public synchronized boolean authenticate(boolean nativeSuccess, boolean owner, long generation, long now) {
        if (!live(now) || authenticated || !nativeSuccess || !owner || generation != original + 1) {
            done = true; return false;
        }
        authenticated = true; verified = generation; return true;
    }
    public synchronized boolean consume(boolean accepted, boolean owner, long generation, long now) {
        boolean result = live(now) && authenticated && accepted && owner && generation == verified;
        done = true;
        return result;
    }
    public synchronized void cancel() { done = true; }
}
