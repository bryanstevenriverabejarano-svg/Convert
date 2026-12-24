package salve.presentation.ui;

/** An imported preview is tied to the verified owner generation, has a short lifetime and is consumed once. */
final class PrivateUiReview {
    private static final long TTL_MS=120_000L;
    private final long generation,created;
    private boolean done;
    PrivateUiReview(long generation,long now){this.generation=generation;this.created=now;}
    synchronized boolean current(long generationNow,long now){
        return !done&&generation>=0&&generation==generationNow&&now>=created&&now-created<=TTL_MS;
    }
    synchronized boolean consume(long generationNow,long now){
        if(!current(generationNow,now)){done=true;return false;}done=true;return true;
    }
    synchronized void cancel(){done=true;}
}
