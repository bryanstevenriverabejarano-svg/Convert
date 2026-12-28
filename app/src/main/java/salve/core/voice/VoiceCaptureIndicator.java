package salve.core.voice;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Process-local, ephemeral evidence of a user's foreground/conversation capture.
 * A lease is created pending; only a valid PCM frame or Android's
 * onReadyForSpeech callback may activate it. Closing it is terminal, even if a
 * stale readiness callback arrives later. It is not a recognition receipt,
 * permission check, or substitute for Android's microphone indicator.
 */
public final class VoiceCaptureIndicator {
    private static final VoiceCaptureIndicator CURRENT = new VoiceCaptureIndicator();
    private final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();
    private int active;

    public static VoiceCaptureIndicator current() { return CURRENT; }
    public synchronized boolean isActive() { return active > 0; }
    public Lease open() { return new Lease(this); }

    public void addListener(Runnable listener) { listeners.addIfAbsent(listener); }
    public void removeListener(Runnable listener) { listeners.remove(listener); }

    private void changed() {
        // Observers may run on a PCM worker. They read the current value on their
        // own UI thread; a delayed notification cannot re-enable a closed lease.
        for (Runnable listener : listeners) {
            try { listener.run(); } catch (RuntimeException ignored) { }
        }
    }

    public static final class Lease implements AutoCloseable {
        private final VoiceCaptureIndicator owner;
        private boolean ready, closed;
        private Lease(VoiceCaptureIndicator owner) { this.owner = owner; }

        public void ready() {
            boolean notify;
            synchronized (owner) {
                if (closed || ready) return;
                ready = true;
                notify = owner.active++ == 0;
            }
            if (notify) owner.changed();
        }

        @Override public void close() {
            boolean notify = false;
            synchronized (owner) {
                if (closed) return;
                closed = true;
                if (ready) notify = --owner.active == 0;
            }
            if (notify) owner.changed();
        }
    }
}
