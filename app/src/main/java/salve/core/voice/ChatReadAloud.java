package salve.core.voice;

/** Session-only chat read-aloud policy. Unclassified background replies are silent when disabled. */
public final class ChatReadAloud {
    private volatile boolean enabled = true;
    private final ThreadLocal<Boolean> spokenInput = new ThreadLocal<>();

    public boolean enabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public boolean isExplicitVoiceInput() { return Boolean.TRUE.equals(spokenInput.get()); }
    public boolean allows(boolean liveVoice) { return enabled || liveVoice || isExplicitVoiceInput(); }

    /** When chat narration is muted the UI still receives the full reply once. */
    public boolean publishWithoutSpeechIfMuted(boolean liveVoice, Runnable publish) {
        if (allows(liveVoice)) return false;
        publish.run();
        return true;
    }

    /** Dispatch/continuation context is scoped and restored, even on failure. */
    public void withInput(boolean explicitVoice, Runnable action) {
        Boolean previous = spokenInput.get();
        if (explicitVoice) spokenInput.set(true); else spokenInput.remove();
        try { action.run(); }
        finally {
            if (previous == null) spokenInput.remove(); else spokenInput.set(previous);
        }
    }
}
