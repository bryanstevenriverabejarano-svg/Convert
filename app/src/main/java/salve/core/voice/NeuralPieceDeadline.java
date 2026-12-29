package salve.core.voice;

/**
 * One lease per synchronous native synthesis call. Expiry is irreversible in
 * this worker process: never start another native call after a hung call.
 * The clock is supplied by the adapter, so the race can be tested without
 * sleeping or terminating a real process.
 */
public final class NeuralPieceDeadline {
    public static final long TIMEOUT_MS = 120_000L;
    public static final class Lease {
        private final long deadline;
        private Lease(long deadline) { this.deadline=deadline; }
    }
    private Lease active;
    private boolean poisoned;

    public synchronized Lease begin(long now){
        if(poisoned||active!=null)return null;
        active=new Lease(now+TIMEOUT_MS);
        return active;
    }

    /** True only when this call returned before another thread claimed expiry. */
    public synchronized boolean complete(Lease lease){
        if(lease==null||lease!=active||poisoned)return false;
        active=null;
        return true;
    }

    /** A stale or early timer cannot poison a new piece. */
    public synchronized boolean expire(Lease lease,long now){
        if(lease==null||lease!=active||poisoned||now<lease.deadline)return false;
        poisoned=true;
        return true;
    }

    /** Re-arm an early timer; zero means due, negative means inactive. */
    public synchronized long remaining(Lease lease,long now){
        return lease==null||lease!=active||poisoned?-1L:Math.max(0L,lease.deadline-now);
    }

    public synchronized boolean poisoned(){return poisoned;}
}
