package salve.core.identity;

import org.junit.Test;
import static org.junit.Assert.*;

public class ConversationPromptGraceTest {
    private static final long HOUR = 60L * 60L * 1000L;
    private static final long WALL = 1700000000000L;
    private static final long ELAPSED = 100000L;
    private static final int BOOT = 7;

    @Test public void persistedAbsoluteDeadlineResumesSameBootOnlyWithFreshOsProof() {
        ConversationPromptGrace first = new ConversationPromptGrace(WALL, ELAPSED, 5 * HOUR, BOOT);
        ConversationPromptGrace restarted = ConversationPromptGrace.decode(first.encode());
        assertEquals(4 * HOUR, restarted.remaining(WALL + HOUR, ELAPSED + HOUR, BOOT, true, true));
        assertEquals(3 * HOUR, restarted.remaining(WALL + 2 * HOUR, ELAPSED + 2 * HOUR, BOOT, true, true));
        assertEquals(0, restarted.remaining(WALL + HOUR, ELAPSED + HOUR, BOOT, true, false));
        assertEquals(0, restarted.remaining(WALL + 5 * HOUR, ELAPSED + 5 * HOUR, BOOT, true, true));
    }

    @Test public void lockRevocationRebootAndClockChangesFailClosed() {
        ConversationPromptGrace grace = new ConversationPromptGrace(WALL, ELAPSED, HOUR, BOOT);
        assertEquals(0, grace.remaining(WALL + 100, ELAPSED + 100, BOOT, false, true));
        assertEquals(0, grace.remaining(WALL + 100, ELAPSED + 100, BOOT, true, false));
        assertEquals(0, grace.remaining(WALL + 100, ELAPSED + 100, BOOT + 1, true, true));
        assertEquals(0, grace.remaining(WALL - 1, ELAPSED + 100, BOOT, true, true));
        assertEquals(0, grace.remaining(WALL + 100, ELAPSED - 1, BOOT, true, true));
        assertEquals(0, grace.remaining(WALL + 1000, ELAPSED + 10000, BOOT, true, true));
        assertEquals(0, grace.remaining(WALL + 10000, ELAPSED + 1000, BOOT, true, true));
        // Small clock drift cannot extend the monotonic deadline.
        assertEquals(HOUR - 1000, grace.remaining(WALL + 900, ELAPSED + 1000, BOOT, true, true));
    }

    @Test public void graceDoesNotGrantPrivateAccessOrFreshOwnerEvidence() {
        ConversationPromptGrace grace = new ConversationPromptGrace(WALL, ELAPSED, 5 * HOUR, BOOT);
        assertTrue(grace.remaining(WALL + 100, ELAPSED + 100, BOOT, true, true) > 0);
        SessionIdentity identity = new SessionIdentity();
        assertFalse(identity.privateAccess(true, WALL + 100));
        assertTrue(identity.needsPrivateCheckpoint(true, WALL + 100));
        assertEquals(0L, identity.memoryVerificationStamp(WALL + 100));
        identity.onNotCreator();
        assertFalse(identity.privateAccess(true, WALL + 100));
        assertFalse(identity.privateAccess(false, WALL + 100));
        assertEquals(0L, identity.memoryVerificationStamp(WALL + 100));
        // An existing owner verification retains its own six-hour policy, independently.
        identity.onBiometricSuccess(WALL);
        assertTrue(identity.privateAccess(true, WALL + 5 * HOUR + 1));
        assertFalse(identity.privateAccess(true, WALL + SessionIdentity.VERIFICATION_TTL));
    }

    @Test public void malformedOrOverlongRecordIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new ConversationPromptGrace(WALL, ELAPSED, 5 * HOUR + 1, BOOT));
        assertThrows(IllegalArgumentException.class, () -> new ConversationPromptGrace(WALL, ELAPSED, 0, BOOT));
        assertThrows(IllegalArgumentException.class, () -> new ConversationPromptGrace(WALL, ELAPSED, HOUR, -1));
        assertThrows(IllegalArgumentException.class, () -> ConversationPromptGrace.decode(new byte[8]));
        byte[] record = new ConversationPromptGrace(WALL, ELAPSED, HOUR, BOOT).encode();
        record[3] = 2;
        assertThrows(IllegalArgumentException.class, () -> ConversationPromptGrace.decode(record));
    }
}
