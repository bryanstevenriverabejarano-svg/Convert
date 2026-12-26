package salve.avatar;

/** One entrance per stage view. Monotonic time, bounded loading and an immediate escape. */
final class AvatarManifestationTimeline {
    static final long LOAD_LIMIT_MS = 850L;
    static final long END_MS = 2600L;
    static final class Frame {
        final float platform, reveal, energy, progress;
        Frame(float platform, float reveal, float energy, float progress) {
            this.platform = platform; this.reveal = reveal; this.energy = energy; this.progress = progress;
        }
    }
    private static final Frame EMPTY = new Frame(0, 0, 0, 0);
    private long waitAt = -1, startAt = -1;
    private boolean finished;
    boolean finished() { return finished; }
    boolean started() { return startAt >= 0 && !finished; }
    void cancel() { finished = true; }

    /** null means normal interactive rendering, not a delayed or missing portrait. */
    Frame advance(long now, boolean eligible, boolean ready) {
        if (finished) return null;
        if (!eligible) { cancel(); return null; }
        if (waitAt < 0) waitAt = now;
        if (startAt < 0) {
            if (now - waitAt >= LOAD_LIMIT_MS) { cancel(); return null; }
            if (!ready) return EMPTY;
            startAt = now;
        } else if (!ready) { cancel(); return null; }
        long elapsed = Math.max(0L, now - startAt);
        if (elapsed >= END_MS) { cancel(); return null; }
        return sample(elapsed);
    }
    static Frame sample(long elapsed) {
        float platform = ease(elapsed, 100, 650) * (1f - ease(elapsed, 2050, END_MS));
        float reveal = ease(elapsed, 650, 2000);
        float energy = ease(elapsed, 200, 650) * (1f - ease(elapsed, 2000, END_MS));
        return new Frame(platform, reveal, energy, clamp(elapsed / (float) END_MS));
    }
    private static float ease(long elapsed, long from, long to) {
        float t = clamp((elapsed - from) / (float) (to - from));
        return t * t * (3f - 2f * t);
    }
    private static float clamp(float value) { return Math.max(0f, Math.min(1f, value)); }
}
