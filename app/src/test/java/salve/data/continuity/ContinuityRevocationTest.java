package salve.data.continuity;

import org.junit.Test;
import static org.junit.Assert.*;

public class ContinuityRevocationTest {
    @Test public void everyCleanupAttemptRunsEvenWhenKeyRemovalFails() {
        int[] attempted = {0};
        assertFalse(ContinuityRevocation.attempt(
                () -> { attempted[0]++; throw new IllegalStateException("synthetic"); },
                () -> { attempted[0]++; return true; },
                () -> { attempted[0]++; return false; }));
        assertEquals(3, attempted[0]);
        assertTrue(ContinuityRevocation.attempt(() -> true, () -> true));
    }
}
