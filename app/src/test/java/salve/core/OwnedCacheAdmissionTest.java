package salve.core;

import org.junit.Test;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

public class OwnedCacheAdmissionTest {
    @Test public void fitsWithoutReclaiming() {
        assertTrue(OwnedCacheAdmission.admit(() -> true, () -> true,
                () -> { throw new AssertionError("unnecessary eviction"); }));
    }
    @Test public void observedReclaimMayAdmitAfterRealRemeasurement() {
        AtomicInteger available = new AtomicInteger(2087);
        AtomicInteger releases = new AtomicInteger();
        assertTrue(OwnedCacheAdmission.admit(() -> true, () -> available.get() >= 2304,
                () -> { releases.incrementAndGet(); available.addAndGet(394); },
                () -> { throw new AssertionError("second reclaim unnecessary"); }));
        assertEquals(1, releases.get());
        assertEquals(2481, available.get());
    }
    @Test public void neverAssumesReleaseMadeRoom() {
        AtomicInteger actions = new AtomicInteger();
        assertFalse(OwnedCacheAdmission.admit(() -> true, () -> false,
                actions::incrementAndGet, actions::incrementAndGet));
        assertEquals(2,actions.get());
    }
    @Test public void rechecksChangedGuardBeforeAllocating() {
        AtomicBoolean valid = new AtomicBoolean(true);
        AtomicBoolean fits = new AtomicBoolean(false);
        assertFalse(OwnedCacheAdmission.admit(valid::get, fits::get, () -> {
            fits.set(true); valid.set(false);
        }, () -> { throw new AssertionError("invalid state"); }));
    }
    @Test public void noReclaimWhenCallerCannotProceed() {
        assertFalse(OwnedCacheAdmission.admit(() -> false, () -> true,
                () -> { throw new AssertionError("not authorized/current"); }));
    }
    @Test public void callbackFailureDoesNotAdmit() {
        assertFalse(OwnedCacheAdmission.admit(() -> true, () -> false, () -> {
            throw new IllegalStateException("release failed");
        }));
    }
    @Test(expected = IllegalArgumentException.class)
    public void capIsTwoReclaimActions() {
        OwnedCacheAdmission.admit(() -> true, () -> true, () -> {}, () -> {}, () -> {});
    }
}
