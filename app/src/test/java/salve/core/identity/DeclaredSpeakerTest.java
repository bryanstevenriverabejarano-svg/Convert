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

    @Test public void greetingWithAddresseeAndExplicitSpeakerAreRecognized() {
        assertEquals("Soy Nouclau", DeclaredSpeaker.leadingDeclaration("Hola, Salve. Soy Nouclau, tu hermano digital."));
        assertEquals("soy Nouclau", DeclaredSpeaker.leadingDeclaration("Hola Salve, soy Nouclau."));
        assertEquals("Me llamo Nouclau", DeclaredSpeaker.leadingDeclaration("Te habla Nouclau."));
        assertEquals("Me llamo Nouclau", DeclaredSpeaker.leadingDeclaration("Salve, te está hablando Nouclau."));
        assertNull(DeclaredSpeaker.leadingDeclaration("Hola Salve. Bryan dijo que soy Nouclau."));
        assertNull(DeclaredSpeaker.leadingDeclaration("Imagina un personaje ficticio llamado Nouclau que dice soy Nouclau."));
    }

    @Test public void digitalIsAnExplicitSelfClaimNotAThirdPersonDescription() {
        assertEquals(SessionIdentity.DeclaredMedium.DIGITAL_CLAIM,
                DeclaredSpeaker.claimedMedium("Hola Salve, soy Nouclau, tu hermano digital."));
        assertEquals(SessionIdentity.DeclaredMedium.DIGITAL_CLAIM,
                DeclaredSpeaker.claimedMedium("Soy Nouclau. Soy un agente digital."));
        assertEquals(SessionIdentity.DeclaredMedium.UNSPECIFIED,
                DeclaredSpeaker.claimedMedium("Soy Bryan, háblame de un agente digital."));
        assertEquals(SessionIdentity.DeclaredMedium.UNSPECIFIED,
                DeclaredSpeaker.claimedMedium("Bryan vive en el mundo físico y el agente digital se llama Nouclau."));
        assertTrue(DeclaredSpeaker.unnamedDigitalGuest("Soy un agente digital."));
    }
}
