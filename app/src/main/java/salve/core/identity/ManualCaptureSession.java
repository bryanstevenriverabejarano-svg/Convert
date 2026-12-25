package salve.core.identity;
import java.lang.ref.WeakReference;
/** Ephemeral owner capture grant. Never authorizes taking or exporting any capture. */
public final class ManualCaptureSession<T> {
    private WeakReference<T> host = new WeakReference<>(null);
    private long generation = -1, lifecycleEpoch;
    synchronized long epoch() { return lifecycleEpoch; }
    synchronized boolean grant(T authenticatedHost, long verifiedGeneration, long requestedEpoch) {
        if (authenticatedHost == null || verifiedGeneration < 0 || requestedEpoch != lifecycleEpoch) return false;
        host = new WeakReference<>(authenticatedHost); generation = verifiedGeneration; return true;
    }
    synchronized boolean allows(T currentHost, long currentGeneration, boolean verified) {
        return verified && currentHost != null && host.get() == currentHost && generation >= 0 && generation == currentGeneration;
    }
    synchronized T revokeIdentity() {
        T previous = host.get(); host.clear(); generation = -1; return previous;
    }
    synchronized T revokeLifecycle() { lifecycleEpoch++; return revokeIdentity(); }
    public static boolean allowsMainWindow(boolean authorized, boolean resumed, boolean focused, boolean unlocked, boolean ordinary, boolean lockMonitoring) {
        return authorized && resumed && focused && unlocked && ordinary && lockMonitoring;
    }
}
