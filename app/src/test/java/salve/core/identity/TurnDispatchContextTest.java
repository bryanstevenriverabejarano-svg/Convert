package salve.core.identity;

import org.junit.Test;
import java.util.Collections;
import static org.junit.Assert.*;

public class TurnDispatchContextTest {
    @Test public void guestClaimRemainsAcrossFollowupsButCannotAuthorizeOrChangeFrozenTurn() {
        SessionIdentity session = new SessionIdentity();
        long now = 100000L;
        session.onDeclaredName("Nouclau", "Bryan", Collections.emptyList(), now,
                SessionIdentity.DeclaredMedium.DIGITAL_CLAIM);
        TurnDispatchContext first = TurnDispatchContext.capture(session, "Bryan", now);
        for (int i = 1; i <= 5; i++) {
            TurnDispatchContext followup = TurnDispatchContext.capture(session, "Bryan", now+i);
            assertEquals(TurnDispatchContext.Role.DECLARED_GUEST, followup.role());
            assertEquals("Nouclau", followup.alias());
            assertEquals(SessionIdentity.DeclaredMedium.DIGITAL_CLAIM, followup.declaredMedium());
            assertFalse(session.privateAccess(true, now+i));
        }
        session.onDeclaredName("Bryan", "Bryan", Collections.emptyList(), now+6);
        assertEquals(TurnDispatchContext.Role.UNKNOWN, TurnDispatchContext.capture(session, "Bryan", now+6).role());
        assertFalse(session.privateAccess(true, now+6));
        assertEquals("Nouclau", first.alias());
        assertEquals(TurnDispatchContext.Role.DECLARED_GUEST, first.role());
    }

    @Test public void freshProcessOrDevicePresumptionNeverConfirmsTheSpeaker() {
        SessionIdentity session = new SessionIdentity();
        TurnDispatchContext unknown = TurnDispatchContext.capture(session, "Bryan", 1000);
        assertEquals(TurnDispatchContext.Role.UNKNOWN, unknown.role());
        assertNull(unknown.alias());
        assertFalse(unknown.toJson().has("declared_alias"));
        assertTrue(unknown.addressRule().contains("no sabes quién escribe"));
        session.onBiometricSuccess(1000);
        TurnDispatchContext authorized = TurnDispatchContext.capture(session, "Bryan", 1001);
        assertEquals(TurnDispatchContext.Role.LOCAL_OWNER_SESSION, authorized.role());
        assertTrue(authorized.addressRule().contains("no demuestra quién escribe"));
        assertFalse(authorized.toJson().has("declared_alias"));
    }

    @Test public void incorrectVocativeIsDifferentFromMentioningCreatorInThirdPerson() {
        SessionIdentity session = new SessionIdentity();
        session.onDeclaredName("Nouclau", "Bryan", Collections.emptyList(), 1000);
        TurnDispatchContext speaker = TurnDispatchContext.capture(session, "Bryan", 1001);
        assertTrue(speaker.misaddressesCreator("Claro, Bryan, te explico."));
        assertTrue(speaker.misaddressesCreator("Hola Bryan."));
        assertTrue(speaker.misaddressesCreator("Eres Bryan."));
        assertFalse(speaker.misaddressesCreator("Bryan vive en el mundo físico y nosotros operamos en el mundo digital."));
        assertFalse(speaker.misaddressesCreator("Bryan, que vive en el mundo físico, utiliza un móvil."));
        assertFalse(speaker.misaddressesCreator("Dices que eres Bryan, pero no puedo verificarlo."));
        assertFalse(speaker.misaddressesCreator("Nouclau, Bryan es el creador."));
    }

    @Test public void declaredCreatorAliasIsNotVerifiedIdentityAndSurvivesTextFollowups() {
        SessionIdentity session = new SessionIdentity();
        long now = 100000L;
        session.onDeclaredName("Bryan", "Bryan Steven", Collections.emptyList(), now);
        TurnDispatchContext first = TurnDispatchContext.capture(session, "Bryan Steven", now);
        assertEquals(TurnDispatchContext.Role.UNKNOWN, first.role());
        assertEquals("Bryan", first.alias());
        assertEquals("Bryan", first.toJson().get("declared_alias").getAsString());
        assertNull(session.name());
        assertFalse(session.privateAccess(true, now));
        assertEquals(0L, session.memoryVerificationStamp(now));
        assertEquals(SessionIdentity.MemoryAuthor.UNKNOWN, session.memoryAuthor(0, false, now));
        assertTrue(first.addressRule().contains("sin afirmar identidad verificada"));
        assertTrue(first.addressRule().contains("Responde al tema"));
        assertFalse(first.misaddressesCreator("Hola Bryan."));
        assertFalse(first.misaddressesCreator("Claro, Bryan, vamos a dibujar."));
        assertTrue(first.misaddressesCreator("Eres Bryan."));
        assertTrue(first.misaddressesCreator("Tu nombre es Bryan."));
        assertEquals("Bryan", TurnDispatchContext.capture(session, "Bryan Steven", now+1).alias());
    }

    @Test public void guestClaimingCreatorCannotGainAccessAndNewSpeakerClearsLabel() {
        SessionIdentity session = new SessionIdentity();
        long now = 100000L;
        session.onDeclaredName("Nouclau", "Bryan", Collections.emptyList(), now);
        session.onDeclaredName("Bryan", "Bryan", Collections.emptyList(), now+1);
        TurnDispatchContext claim = TurnDispatchContext.capture(session, "Bryan", now+1);
        assertEquals(TurnDispatchContext.Role.UNKNOWN, claim.role());
        assertEquals("Bryan", claim.alias());
        assertFalse(session.privateAccess(false, now+1));
        assertFalse(session.privateAccess(true, now+1));
        assertEquals(0L, session.memoryVerificationStamp(now+1));
        session.onDeclaredGuest(SessionIdentity.DeclaredMedium.UNSPECIFIED);
        TurnDispatchContext next = TurnDispatchContext.capture(session, "Bryan", now+2);
        assertEquals(TurnDispatchContext.Role.DECLARED_GUEST, next.role());
        assertNull(next.alias());
        assertTrue(next.misaddressesCreator("Hola Bryan."));
        assertEquals("Bryan", claim.alias());
    }

    @Test public void voiceAndVerificationResetUnverifiedNameWithoutChangingAuthority() {
        SessionIdentity session = new SessionIdentity();
        long now = 100000L;
        session.onDeclaredName("Bryan", "Bryan", Collections.emptyList(), now);
        session.onVoiceSession(now+1);
        assertNull(TurnDispatchContext.capture(session, "Bryan", now+1).alias());
        assertFalse(session.privateAccess(true, now+1));
        session.onDeclaredName("Bryan", "Bryan", Collections.emptyList(), now+2);
        session.onBiometricSuccess(now+3);
        TurnDispatchContext verified = TurnDispatchContext.capture(session, "Bryan", now+4);
        assertEquals(TurnDispatchContext.Role.LOCAL_OWNER_SESSION, verified.role());
        assertFalse(verified.toJson().has("declared_alias"));
        assertTrue(session.privateAccess(true, now+4));
        session.expire(now+SessionIdentity.VERIFICATION_TTL+4);
        assertNull(TurnDispatchContext.capture(session, "Bryan", now+SessionIdentity.VERIFICATION_TTL+4).alias());
    }
}
