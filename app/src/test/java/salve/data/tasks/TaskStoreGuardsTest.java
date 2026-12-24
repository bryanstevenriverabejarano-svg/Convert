package salve.data.tasks;

import org.junit.Test;
import static org.junit.Assert.*;

public class TaskStoreGuardsTest {
    @Test public void invalidTokensAndClockCannotWriteOrRenewLease() {
        for (String token : new String[]{null, "", " ", "worker\n", "worker\u200B", "a b", "x".repeat(129)})
            assertFalse(TaskStoreGuards.leaseInput(token, 1000, 100));
        assertFalse(TaskStoreGuards.leaseInput("fixture", 0, 100));
        assertFalse(TaskStoreGuards.leaseInput("fixture", Long.MAX_VALUE, 100));
        assertFalse(TaskStoreGuards.leaseInput("fixture", 1000, 0));
        assertTrue(TaskStoreGuards.leaseInput("fixture", 1000, 100));
    }
    @Test public void onlyCanonicalTurnIdentifierCanBeUsedAsReceiptTag() {
        assertTrue(TaskStoreGuards.canonicalTurn("00000000-0000-0000-0000-000000000001"));
        for (String alias : new String[]{null, "0-0-0-0-1", "AAAAAAAA-AAAA-AAAA-AAAA-AAAAAAAAAAAA", "unrelated"})
            assertFalse(TaskStoreGuards.canonicalTurn(alias));
    }
}
