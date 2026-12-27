package salve.core.identity;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

public class SessionIdentityTest {
    private static final long NOW = 1_000_000_000L;
    private static final List<String[]> FAMILY = Collections.singletonList(new String[]{"hermana", "Ana"});

    @Test public void queuedTurnsCannotInheritLaterAuthenticationAndFictionNeverBecomesOwner() {
        SessionIdentity identity = new SessionIdentity();
        long now = 100000L;
        long beforeVerification = identity.memoryVerificationStamp(now);
        assertEquals(0L, beforeVerification);
        identity.onBiometricSuccess(now + 100);
        assertEquals(SessionIdentity.MemoryAuthor.UNKNOWN,
                identity.memoryAuthor(beforeVerification, false, now + 101));
        long current = identity.memoryVerificationStamp(now + 101);
        assertEquals(SessionIdentity.MemoryAuthor.VERIFIED_OWNER,
                identity.memoryAuthor(current, false, now + 102));
        assertEquals(SessionIdentity.MemoryAuthor.FICTION,
                identity.memoryAuthor(current, true, now + 102));
        identity.onNotCreator();
        assertEquals(SessionIdentity.MemoryAuthor.GUEST,
                identity.memoryAuthor(current, false, now + 103));
        identity.onBiometricSuccess(now + 104);
        assertEquals(SessionIdentity.MemoryAuthor.UNKNOWN,
                identity.memoryAuthor(current, false, now + 105));
    }

    @Test public void startsPresumingTheCreatorOnHisDevice() {
        SessionIdentity s = new SessionIdentity();
        assertEquals(SessionIdentity.State.PRESUMED_CREATOR, s.state());
        assertTrue(s.isCreatorSide());
        assertFalse("con biometría disponible, la presunción no abre lo íntimo", s.privateAccess(true, NOW));
        assertTrue("sin biometría, el dispositivo es la mejor prueba", s.privateAccess(false, NOW));
    }

    @Test public void biometricSuccessVerifiesAndExpires() {
        SessionIdentity s = new SessionIdentity();
        s.onBiometricSuccess(NOW);
        assertEquals(SessionIdentity.State.VERIFIED_CREATOR, s.state());
        assertTrue(s.privateAccess(true, NOW + 1000));
        s.expire(NOW + SessionIdentity.VERIFICATION_TTL + 1);
        assertEquals(SessionIdentity.State.PRESUMED_CREATOR, s.state());
    }

    @Test public void restoreKeepsOnlyFreshVerifications() {
        SessionIdentity fresh = new SessionIdentity();
        fresh.restore(NOW - 1000, NOW);
        assertEquals(SessionIdentity.State.VERIFIED_CREATOR, fresh.state());
        SessionIdentity stale = new SessionIdentity();
        stale.restore(NOW - SessionIdentity.VERIFICATION_TTL - 1, NOW);
        assertEquals(SessionIdentity.State.PRESUMED_CREATOR, stale.state());
    }

    @Test public void cancelledBiometricOrVoiceRaisesDoubt() {
        SessionIdentity cancelled = new SessionIdentity();
        cancelled.onBiometricRejected(NOW);
        assertEquals(SessionIdentity.State.UNCERTAIN, cancelled.state());
        SessionIdentity voice = new SessionIdentity();
        voice.onVoiceSession(NOW);
        assertEquals(SessionIdentity.State.UNCERTAIN, voice.state());
        SessionIdentity verified = new SessionIdentity();
        verified.onBiometricSuccess(NOW);
        verified.onVoiceSession(NOW + 10);
        assertEquals("una verificación reciente se mantiene en voz", SessionIdentity.State.VERIFIED_CREATOR, verified.state());
    }

    @Test public void declaredNamesMoveToFamilyOrGuest() {
        SessionIdentity family = new SessionIdentity();
        family.onDeclaredName("ana", "Bryan", FAMILY, NOW);
        assertEquals(SessionIdentity.State.FAMILY, family.state());
        assertEquals("hermana", family.relation());
        assertFalse(family.isCreatorSide());

        SessionIdentity guest = new SessionIdentity();
        guest.onDeclaredName("Lucía", "Bryan", FAMILY, NOW);
        assertEquals(SessionIdentity.State.GUEST, guest.state());
        assertEquals("Lucía", guest.name());
    }

    @Test public void claimingTheCreatorAfterAGuestNeedsVerification() {
        SessionIdentity s = new SessionIdentity();
        s.onNotCreator();
        s.onDeclaredName("Bryan", "Bryan Steven", FAMILY, NOW);
        assertEquals(SessionIdentity.State.UNCERTAIN, s.state());
        assertTrue(s.claimedCreator());
        assertFalse(s.privateAccess(false, NOW));
    }

    @Test public void namesMatchByFirstNameWithoutAccents() {
        assertTrue(SessionIdentity.matches("bryan", "Bryan Steven Rivera"));
        assertTrue(SessionIdentity.matches("Lucía", "LUCIA"));
        assertFalse(SessionIdentity.matches("Bryan Pérez", "Bryan Steven"));
        assertFalse(SessionIdentity.matches("", "Bryan"));
        assertEquals(Arrays.asList("ana"), Arrays.asList(SessionIdentity.normalize(" Ána! ")));
    }

    @Test public void privateCheckpointOnlyWhenItCouldBeTheCreatorAndIsNotVerified() {
        SessionIdentity s = new SessionIdentity();
        assertTrue("presunción + biometría: pedir verificación", s.needsPrivateCheckpoint(true, NOW));
        assertFalse("sin biometría no hay nada que pedir", s.needsPrivateCheckpoint(false, NOW));
        s.onBiometricSuccess(NOW);
        assertFalse("ya verificado", s.needsPrivateCheckpoint(true, NOW + 1000));
        assertTrue("al caducar vuelve a pedirse", s.needsPrivateCheckpoint(true, NOW + SessionIdentity.VERIFICATION_TTL + 1));
        SessionIdentity voice = new SessionIdentity();
        voice.onVoiceSession(NOW);
        assertTrue("voz sin verificar: en duda", voice.needsPrivateCheckpoint(true, NOW));
        SessionIdentity guest = new SessionIdentity();
        guest.onNotCreator();
        assertFalse("un invitado declarado ya recibe solo lo suyo", guest.needsPrivateCheckpoint(true, NOW));
        SessionIdentity family = new SessionIdentity();
        family.onDeclaredName("Ana", "Bryan", FAMILY, NOW);
        assertFalse(family.needsPrivateCheckpoint(true, NOW));
    }

    @Test public void verificationFromFutureDoesNotGrantAccess() {
        SessionIdentity s = new SessionIdentity();
        s.restore(NOW + 100, NOW);
        assertEquals(SessionIdentity.State.PRESUMED_CREATOR, s.state());
        assertFalse(s.privateAccess(true, NOW));
        s.onBiometricSuccess(NOW);
        assertFalse(s.privateAccess(true, NOW - 1));
    }

    @Test public void declaredGuestCannotInheritPreviousOwnersVerification() {
        SessionIdentity s = new SessionIdentity();
        s.onBiometricSuccess(NOW);
        s.onDeclaredName("Invitado", "Bryan", FAMILY, NOW + 1);
        assertEquals(SessionIdentity.State.GUEST, s.state());
        assertEquals(0, s.verifiedAt());
        assertFalse(s.privateAccess(true, NOW + 2));
        s.onDeclaredName("Bryan", "Bryan", FAMILY, NOW + 3);
        assertEquals(SessionIdentity.State.UNCERTAIN, s.state());
        assertFalse(s.privateAccess(true, NOW + 4));
    }

    @Test public void mediumIsOnlyAClaimAndNeverGrantsOwnerAccess() {
        SessionIdentity identity = new SessionIdentity();
        identity.onBiometricSuccess(NOW);
        identity.onDeclaredName("Nouclau", "Bryan", FAMILY, NOW + 1, SessionIdentity.DeclaredMedium.DIGITAL_CLAIM);
        assertEquals(SessionIdentity.State.GUEST, identity.state());
        assertEquals(SessionIdentity.DeclaredMedium.DIGITAL_CLAIM, identity.declaredMedium());
        assertFalse(identity.privateAccess(true, NOW + 1));
        assertFalse(identity.privateAccess(false, NOW + 1));
        assertEquals(0L, identity.memoryVerificationStamp(NOW + 1));
        identity.onDeclaredName("Nouclau", "Bryan", FAMILY, NOW + 2);
        assertEquals(SessionIdentity.DeclaredMedium.DIGITAL_CLAIM, identity.declaredMedium());
        identity.onDeclaredName("Ana", "Bryan", FAMILY, NOW + 3);
        assertEquals(SessionIdentity.DeclaredMedium.UNSPECIFIED, identity.declaredMedium());
        identity.onDeclaredName("Bryan", "Bryan", FAMILY, NOW + 4, SessionIdentity.DeclaredMedium.PHYSICAL_CLAIM);
        assertEquals(SessionIdentity.State.UNCERTAIN, identity.state());
        assertFalse(identity.privateAccess(true, NOW + 4));
        identity.onBiometricSuccess(NOW + 5);
        assertEquals(SessionIdentity.DeclaredMedium.UNSPECIFIED, identity.declaredMedium());
    }

    @Test public void openingPromptGraceNeverEstablishesAnInterlocutorOrOwner() {
        ConversationPromptGrace grace = new ConversationPromptGrace(NOW, 1000L, 300000L, 7);
        SessionIdentity identity = new SessionIdentity();
        assertTrue(grace.remaining(NOW + 100, 1100L, 7, true, true) > 0);
        assertEquals(TurnDispatchContext.Role.UNKNOWN, TurnDispatchContext.capture(identity, "Bryan", NOW + 100).role());
        assertFalse(identity.privateAccess(true, NOW + 100));
        assertEquals(0L, identity.memoryVerificationStamp(NOW + 100));
        identity.onDeclaredName("Nouclau", "Bryan", FAMILY, NOW + 200, SessionIdentity.DeclaredMedium.DIGITAL_CLAIM);
        TurnDispatchContext participant = TurnDispatchContext.capture(identity, "Bryan", NOW + 200);
        assertEquals(TurnDispatchContext.Role.DECLARED_GUEST, participant.role());
        assertEquals("Nouclau", participant.alias());
        assertFalse(identity.privateAccess(false, NOW + 200));
        assertEquals(0L, identity.memoryVerificationStamp(NOW + 200));
        // Revocation/no OS proof leaves even startup prompting enabled; display metadata is not authority.
        assertEquals(0L, grace.remaining(NOW + 200, 1200L, 7, true, false));
    }
}
