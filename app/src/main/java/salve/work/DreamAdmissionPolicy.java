package salve.work;

/** Bounded, non-invasive admission for a manual consolidation request. */
public final class DreamAdmissionPolicy {
    private DreamAdmissionPolicy() { }
    public static final int MAX_RETRIES = 4;
    public enum Decision { SKIP_PERIODIC, RETRY, PAUSED, EXHAUSTED }

    public static Decision onDeferred(boolean explicitlyRequested, boolean paused, int attempt) {
        if (!explicitlyRequested) return Decision.SKIP_PERIODIC;
        if (paused) return Decision.PAUSED;
        return attempt >= 0 && attempt < MAX_RETRIES ? Decision.RETRY : Decision.EXHAUSTED;
    }
}
