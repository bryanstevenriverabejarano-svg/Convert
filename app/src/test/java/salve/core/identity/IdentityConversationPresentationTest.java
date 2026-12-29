package salve.core.identity;

import org.junit.Test;
import static org.junit.Assert.*;

public class IdentityConversationPresentationTest {
    @Test public void warmthDoesNotTurnPresumptionIntoVerification() {
        SessionIdentity identity = new SessionIdentity();
        String reply = IdentityConversationPresentation.presumedCreator("Alex");
        assertTrue(reply.contains("Creo que eres Alex"));
        assertTrue(reply.contains("supongo por el teléfono"));
        assertFalse(reply.contains("declaración no demuestra"));
        assertFalse(identity.privateAccess(true, 1000));
        assertEquals(SessionIdentity.State.PRESUMED_CREATOR, identity.state());
        assertEquals(0L, identity.memoryVerificationStamp(1000));
    }
    @Test public void declaredNameIsNotAConfirmationOrARequestForCredentials() {
        SessionIdentity identity = new SessionIdentity();
        identity.onVoiceSession(1000);
        identity.onDeclaredName("Alex", "Alex", java.util.Collections.emptyList(), 1000);
        String reply = IdentityConversationPresentation.uncertainCreator("Alex", true);
        assertTrue(reply.contains("Me dices que eres Alex"));
        assertTrue(reply.contains("no sé con certeza"));
        assertFalse(reply.contains("verifícame"));
        assertFalse(identity.privateAccess(true, 1000));
        assertEquals(SessionIdentity.State.UNCERTAIN, identity.state());
        assertFalse(IdentityConversationPresentation.uncertainCreator("Alex", false).contains("Alex"));
    }
}
