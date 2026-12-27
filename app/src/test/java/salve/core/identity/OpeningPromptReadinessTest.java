package salve.core.identity;

import org.junit.Test;
import static org.junit.Assert.*;

public class OpeningPromptReadinessTest {
    @Test public void allOriginalGuardsAreRequired() {
        for (int mask = 0; mask < 32; mask++) {
            OpeningPromptReadiness ready = OpeningPromptReadiness.evaluate((mask & 1) != 0,
                    (mask & 2) != 0, (mask & 4) != 0, (mask & 8) != 0, (mask & 16) != 0);
            assertEquals(mask == 31, ready.canChooseDuration());
            assertFalse(ready.explanation().isEmpty());
        }
    }

    @Test public void eachUnavailableConditionIsDistinguishedWithoutSensitiveValues() {
        assertEquals(OpeningPromptReadiness.LOCK_OBSERVER_UNAVAILABLE, OpeningPromptReadiness.evaluate(false,true,true,true,true));
        assertEquals(OpeningPromptReadiness.ANDROID_UNSUPPORTED, OpeningPromptReadiness.evaluate(true,false,true,true,true));
        assertEquals(OpeningPromptReadiness.BOOT_MARKER_UNAVAILABLE, OpeningPromptReadiness.evaluate(true,true,false,true,true));
        assertEquals(OpeningPromptReadiness.DEVICE_NOT_READY, OpeningPromptReadiness.evaluate(true,true,true,false,true));
        assertEquals(OpeningPromptReadiness.AUTHENTICATION_UNAVAILABLE, OpeningPromptReadiness.evaluate(true,true,true,true,false));
        assertEquals(OpeningPromptReadiness.READY, OpeningPromptReadiness.evaluate(true,true,true,true,true));
    }

    @Test public void refreshedReadinessCanOpenChooserButNeverVerifyOwner() {
        SessionIdentity identity = new SessionIdentity();
        long now = 1700000000000L;
        assertFalse(OpeningPromptReadiness.evaluate(true,true,true,false,true).canChooseDuration());
        assertTrue(OpeningPromptReadiness.evaluate(true,true,true,true,true).canChooseDuration());
        assertFalse(identity.privateAccess(true, now));
        assertEquals(0L, identity.memoryVerificationStamp(now));
        assertFalse(OpeningPromptReadiness.evaluate(true,true,true,true,false).canChooseDuration());
    }
}
