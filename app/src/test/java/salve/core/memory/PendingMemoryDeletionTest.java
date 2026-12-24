package salve.core.memory;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PendingMemoryDeletionTest {
    @Test
    public void expiresAfterApprovalWindow() {
        MemoryForgetRequest request = MemoryForgetRequest.parse("Olvida mi nombre");
        PendingMemoryDeletion pending = new PendingMemoryDeletion(request, 1_000L);

        assertFalse(pending.isExpired(120_000L, 120_000L));
        assertTrue(pending.isExpired(121_001L, 120_000L));
    }

    @Test public void expiredOrRetrogradeRequestCannotRevive() {
        MemoryForgetRequest request = MemoryForgetRequest.parse("Olvida mi nombre");
        PendingMemoryDeletion pending = new PendingMemoryDeletion(request, 1000, 9);
        assertTrue(pending.isExpired(999, 120000));
        assertTrue(pending.isExpired(1001, 120000));
        pending = new PendingMemoryDeletion(request, 1000, 9);
        assertTrue(pending.isExpired(121001, 120000));
        assertTrue(pending.isExpired(1001, 120000));
        assertTrue(new PendingMemoryDeletion(request, Long.MIN_VALUE, 9).isExpired(1001, 120000));
    }

}
