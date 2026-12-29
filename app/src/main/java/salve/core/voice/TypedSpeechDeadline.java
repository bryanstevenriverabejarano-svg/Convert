package salve.core.voice;

/**
 * An accepted typed reply without a terminal Android callback is not success.
 * After a generous duration, two confirmed idle readings are needed before
 * recording unconfirmed playback. A long or actively speaking reply is not cut.
 */
public final class TypedSpeechDeadline {
    public static final long PROBE_MS=5_000L;
    public enum State { SPEAKING, IDLE, UNKNOWN }
    private final long notBefore;
    private long firstIdle=-1L;
    private boolean reported;

    public TypedSpeechDeadline(int chars,long now) {
        notBefore=now+Math.max(150_000L,Math.max(0,chars)*300L);
    }
    public long delay(long now){return Math.max(1L,notBefore-now);}

    /** One terminal signal only; false readings before the deadline are ignored. */
    public boolean observe(long now,State state){
        if(reported||now<notBefore)return false;
        if(state!=State.IDLE){firstIdle=-1L;return false;}
        if(firstIdle<0L){firstIdle=now;return false;}
        if(now-firstIdle<PROBE_MS)return false;
        reported=true;
        return true;
    }
}
