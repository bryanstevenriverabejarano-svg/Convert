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
}
