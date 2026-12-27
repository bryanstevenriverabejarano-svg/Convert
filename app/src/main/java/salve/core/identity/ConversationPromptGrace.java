package salve.core.identity;

/** Absolute, prompt-only grace duration. This class has no ability to authorize anything. */
public final class ConversationPromptGrace {
    public static final long MAX_DURATION_MS = 5L * 60L * 60L * 1000L;
    private static final long CLOCK_TOLERANCE_MS = 1000L;
    private static final int RECORD_VERSION = 1;
    private static final int RECORD_BYTES = 4 + 8 + 8 + 8 + 4;
    public final long wallStart, elapsedStart, duration;
    public final int bootCount;

    public ConversationPromptGrace(long wallStart, long elapsedStart, long duration, int bootCount) {
        if (wallStart <= 0 || elapsedStart < 0 || duration <= 0 || duration > MAX_DURATION_MS || bootCount < 0)
            throw new IllegalArgumentException("Invalid conversation prompt grace");
        this.wallStart = wallStart;
        this.elapsedStart = elapsedStart;
        this.duration = duration;
        this.bootCount = bootCount;
    }

    /** The result is only permission to omit an automatic opening prompt, never private access.
     * Both clocks and the boot marker must agree. Neither a clock change nor replay can extend it. */
    public long remaining(long wallNow, long elapsedNow, int bootNow, boolean unlocked, boolean osProofValid) {
        if (!unlocked || !osProofValid || bootNow != bootCount
                || wallNow < wallStart || elapsedNow < elapsedStart) return 0L;
        long wallDelta = wallNow - wallStart, elapsedDelta = elapsedNow - elapsedStart;
        if (wallDelta >= duration || elapsedDelta >= duration) return 0L;
        if (Math.abs(wallDelta - elapsedDelta) > CLOCK_TOLERANCE_MS) return 0L;
        return duration - Math.max(wallDelta, elapsedDelta);
    }

    /** Fixed-size local record, before OS-backed authenticated encryption. No identity or password. */
    public byte[] encode() {
        return java.nio.ByteBuffer.allocate(RECORD_BYTES).putInt(RECORD_VERSION)
                .putLong(wallStart).putLong(elapsedStart).putLong(duration).putInt(bootCount).array();
    }

    public static ConversationPromptGrace decode(byte[] record) {
        if (record == null || record.length != RECORD_BYTES) throw new IllegalArgumentException("Invalid grace record");
        java.nio.ByteBuffer data = java.nio.ByteBuffer.wrap(record);
        if (data.getInt() != RECORD_VERSION) throw new IllegalArgumentException("Unknown grace record version");
        return new ConversationPromptGrace(data.getLong(), data.getLong(), data.getLong(), data.getInt());
    }
}
