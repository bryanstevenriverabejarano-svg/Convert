package salve.avatar;

/** One entrance sound only. If decoding is late, skip rather than desynchronize it. */
final class AvatarManifestationAudioGate {
    private static final float MAX_START_PROGRESS = .07f;
    private boolean consumed;
    boolean claim(boolean started, float progress, boolean ready) {
        if (consumed || !started) return false;
        if (!Float.isFinite(progress) || progress < 0f || progress > MAX_START_PROGRESS) {
            consumed = true;
            return false;
        }
        if (!ready) return false;
        consumed = true;
        return true;
    }
    void cancel() { consumed = true; }
}
