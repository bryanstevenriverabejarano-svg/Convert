package salve.core.memory;

import org.junit.Test;
import salve.core.identity.SessionIdentity;
import salve.core.conversation.StoryMode;
import static org.junit.Assert.*;

public class LocalMemoryOwnerReadTest {
    private static final long NOW = 1234567L;
    private static final String NERAL = "Busca en tus recuerdos duraderos el faro ficticio de Neral. Dime que fuente local has recuperado. No guardes nada nuevo.";

    @Test public void actualFictionalSubjectIsNotFictionalSpeaker() {
        SessionIdentity owner = new SessionIdentity();
        owner.onBiometricSuccess(NOW);
        long stamp = owner.memoryVerificationStamp(NOW);
        assertNotNull(LocalMemoryInspection.parse(NERAL));
        assertTrue(MemoryWritePolicy.nonFactualNarrative(NERAL));
        boolean story = StoryMode.fictionalTurn(new StoryMode.State(), "", NOW);
        assertFalse(story);
        assertEquals(SessionIdentity.MemoryAuthor.FICTION, owner.memoryAuthor(stamp, true, NOW));
        assertTrue(LocalMemoryInspection.verifiedOwnerForRead(owner, owner, stamp, story, NOW));
        assertNotNull(LocalMemoryInspection.parse("Busca en tus recuerdos \"la historia ficticia de Neral\"."));
        assertTrue(LocalMemoryInspection.verifiedOwnerForRead(owner, owner, stamp, false, NOW));
    }

    @Test public void ownerProofCannotBeBorrowedOrRefreshedAfterDispatch() {
        SessionIdentity owner = new SessionIdentity();
        long absent = owner.memoryVerificationStamp(NOW);
        assertFalse(LocalMemoryInspection.verifiedOwnerForRead(owner, owner, absent, false, NOW));
        owner.onBiometricSuccess(NOW + 1);
        assertFalse(LocalMemoryInspection.verifiedOwnerForRead(owner, owner, absent, false, NOW + 1));
        long stamp = owner.memoryVerificationStamp(NOW + 1);
        SessionIdentity foreign = new SessionIdentity();
        foreign.onBiometricSuccess(NOW + 1);
        assertEquals(stamp, foreign.memoryVerificationStamp(NOW + 1));
        assertFalse(LocalMemoryInspection.verifiedOwnerForRead(owner, foreign, stamp, false, NOW + 1));
        assertEquals(LocalMemoryInspection.OwnerReadStatus.SESSION_CHANGED,
                LocalMemoryInspection.ownerReadStatus(owner, foreign, stamp, false, NOW + 1));
        assertEquals(LocalMemoryInspection.OwnerReadStatus.NO_DISPATCH_PROOF,
                LocalMemoryInspection.ownerReadStatus(owner, owner, 0, false, NOW + 1));
        assertEquals(LocalMemoryInspection.OwnerReadStatus.ACTIVE_STORY,
                LocalMemoryInspection.ownerReadStatus(owner, owner, stamp, true, NOW + 1));
        assertEquals(LocalMemoryInspection.OwnerReadStatus.PROOF_EXPIRED_OR_REVOKED,
                LocalMemoryInspection.ownerReadStatus(owner, owner, stamp, false, NOW + 1 + SessionIdentity.VERIFICATION_TTL));
        assertFalse(LocalMemoryInspection.verifiedOwnerForRead(owner, owner, stamp, true, NOW + 1));
        assertFalse(LocalMemoryInspection.verifiedOwnerForRead(owner, owner, stamp, false, NOW + 1 + SessionIdentity.VERIFICATION_TTL));
        owner.onDeclaredGuest(SessionIdentity.DeclaredMedium.DIGITAL_CLAIM);
        assertFalse(LocalMemoryInspection.verifiedOwnerForRead(owner, owner, stamp, false, NOW + 2));
        owner.onBiometricSuccess(NOW + 3);
        assertFalse(LocalMemoryInspection.verifiedOwnerForRead(owner, owner, stamp, false, NOW + 3));
    }

    @Test public void activeStoryRemainsIneligible() {
        SessionIdentity owner = new SessionIdentity();
        owner.onBiometricSuccess(NOW);
        StoryMode.State state = new StoryMode.State();
        assertTrue(StoryMode.enter(state, "Juguemos una historia interactiva", NOW));
        assertTrue(StoryMode.fictionalTurn(state, "", NOW + 1));
        assertFalse(LocalMemoryInspection.verifiedOwnerForRead(owner, owner,
                owner.memoryVerificationStamp(NOW), true, NOW + 1));
    }
}
