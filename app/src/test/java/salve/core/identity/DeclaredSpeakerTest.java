package salve.core.identity;
import org.junit.Test;
import static org.junit.Assert.*;
public class DeclaredSpeakerTest {
    @Test public void recognizesLeadingIdentityBeforeASeparateQuestion() {
        assertEquals("Soy Ana", DeclaredSpeaker.leadingDeclaration("Soy Ana. ¿Qué recuerdos tienes?"));
        assertEquals("soy Nouclau", DeclaredSpeaker.leadingDeclaration("Hola, soy Nouclau. ¿Quién eres?"));
        assertEquals("Me llamo Ana y quiero hablar", DeclaredSpeaker.leadingDeclaration("Me llamo Ana y quiero hablar."));
    }
    @Test public void neverTreatsHypotheticalsOrQuestionsAsTheSpeaker() {
        assertNull(DeclaredSpeaker.leadingDeclaration("Caso hipotetico: un agente dice soy Ana."));
        assertNull(DeclaredSpeaker.leadingDeclaration("¿Me llamo Ana?"));
        assertNull(DeclaredSpeaker.leadingDeclaration("Soy Ana?"));
        assertEquals("Soy Ana", DeclaredSpeaker.leadingDeclaration("Soy Ana, ¿qué recuerdos tienes?"));
        assertNull(DeclaredSpeaker.leadingDeclaration("La frase es «Soy Ana»."));
    }
    @Test public void onlyVerifiedExplicitCorrectionCanBypassNewSpeakerClassification() {
        SessionIdentity session = new SessionIdentity();
        String correction = "Corrijo mi nombre: me llamo Bryan Steven";
        assertFalse(DeclaredSpeaker.verifiedOwnerCorrection(correction, session, 1000));
        session.onBiometricSuccess(1000);
        assertTrue(DeclaredSpeaker.verifiedOwnerCorrection(correction, session, 1001));
        assertFalse(DeclaredSpeaker.verifiedOwnerCorrection("Soy Luna", session, 1001));
        assertFalse(DeclaredSpeaker.verifiedOwnerCorrection("Imagina que corrijo mi nombre: me llamo Luna", session, 1001));
        session.onNotCreator();
        assertFalse(DeclaredSpeaker.verifiedOwnerCorrection(correction, session, 1002));
    }
}
