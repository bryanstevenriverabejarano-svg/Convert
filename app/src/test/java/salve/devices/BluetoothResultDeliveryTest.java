package salve.devices;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.*;

public class BluetoothResultDeliveryTest {
    @Test public void revocationBeforeOrDuringReleaseDropsAllResultsAndReleasesOnce() {
        for (boolean revokeDuringRelease : new boolean[]{false, true}) {
            AtomicBoolean allowed = new AtomicBoolean(revokeDuringRelease);
            AtomicInteger releases = new AtomicInteger(), published = new AtomicInteger();
            assertFalse(BluetoothResultDelivery.complete(allowed::get, () -> {
                releases.incrementAndGet(); allowed.set(false);
            }, allowed::get, published::incrementAndGet));
            assertEquals(1, releases.get());
            assertEquals(0, published.get());
        }
    }

    @Test public void onlyCurrentAuthorizedResultIsPublished() {
        AtomicInteger releases = new AtomicInteger(), published = new AtomicInteger();
        assertTrue(BluetoothResultDelivery.complete(() -> true, releases::incrementAndGet,
                () -> true, published::incrementAndGet));
        assertEquals(1, releases.get()); assertEquals(1, published.get());
    }
}
