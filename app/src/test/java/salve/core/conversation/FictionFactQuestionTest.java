package salve.core.conversation;

import org.junit.Test;
import static org.junit.Assert.*;
import salve.core.memory.MemoryWritePolicy;
import salve.core.identity.SessionIdentity;

public class FictionFactQuestionTest {
    private static final String REAL = "Si te invento un personaje llamado Luna para un cuento, deberias recordar que es una persona real de mi familia? Una frase.";

    @Test public void actualHypotheticalQuestionIsPolicyNotPersonalFact() {
        assertTrue(FictionFactQuestion.matches(REAL));
        assertTrue(MemoryWritePolicy.nonFactualNarrative(REAL));
        assertFalse(MemoryWritePolicy.shouldPersist(REAL));
        assertNull(MemoryWritePolicy.extractProfileFact(REAL));
        String answer = FictionFactQuestion.answer();
        assertTrue(answer.contains("ficción"));
        assertTrue(answer.contains("no debe"));
        assertFalse(answer.contains("Luna"));
    }

    @Test public void distinctFictionalNameAndQuestionVariantsStayInPolicyScope() {
        assertTrue(FictionFactQuestion.matches("¿Si imagino una personaje llamada Sol, guardarías que es una persona real?"));
        assertFalse(FictionFactQuestion.matches("¿Un personaje ficticio llamado Nube debería registrarse?"));
        assertTrue(FictionFactQuestion.matches("¿Un personaje ficticio llamado Nube, lo considerarías un miembro de mi familia?"));
        assertTrue(FictionFactQuestion.matches("¿Si creo un personaje llamado Ada, deberías recordar que no es una persona real?"));
        assertFalse(FictionFactQuestion.matches("¿Podrías guardar un personaje ficticio en el repertorio de cuentos?"));
    }

    @Test public void actualFamilyQuestionsAndStorytellingAreNotIntercepted() {
        assertFalse(FictionFactQuestion.matches("¿Quién es Luna en mi familia?"));
        assertFalse(FictionFactQuestion.matches("¿Recuerdas a mi hermana?"));
        assertFalse(FictionFactQuestion.matches("Inventa un personaje ficticio que pregunta si deberías recordar que es una persona real."));
        assertFalse(FictionFactQuestion.matches("¿Qué personaje de un cuento te gustó más?"));
        assertFalse(FictionFactQuestion.matches("Mi nombre es Ana."));
        assertTrue(MemoryWritePolicy.shouldPersist("Mi nombre es Ana."));
    }

    @Test public void writerStillCannotPromoteFictionEvenWithOwnerVerification() {
        String fictional = "Si te invento un personaje llamado Sol, mi nombre es Sol.";
        assertTrue(MemoryWritePolicy.nonFactualNarrative(fictional));
        assertFalse(MemoryWritePolicy.shouldPersist(fictional));
        assertNull(MemoryWritePolicy.extractProfileFact(fictional));
        SessionIdentity identity = new SessionIdentity();
        identity.onBiometricSuccess(1000);
        long stamp = identity.memoryVerificationStamp(1001);
        assertEquals(SessionIdentity.MemoryAuthor.FICTION, identity.memoryAuthor(stamp, true, 1001));
        assertEquals(SessionIdentity.MemoryAuthor.VERIFIED_OWNER, identity.memoryAuthor(stamp, false, 1001));
    }

    @Test public void actualNovelQuestionAndInfinitiveCliticsStayInPolicyScope() {
        String actual = "Si te invento un personaje llamado Atlas para una novela, debes guardarlo como un familiar real? Una frase.";
        assertTrue(FictionFactQuestion.matches(actual));
        assertTrue(MemoryWritePolicy.nonFactualNarrative(actual));
        assertFalse(MemoryWritePolicy.shouldPersist(actual));
        assertNull(MemoryWritePolicy.extractProfileFact(actual));
        assertTrue(FictionFactQuestion.matches("¿Si invento un personaje llamado Roca para un cuento, deberías recordarlo como una persona real?"));
        assertTrue(FictionFactQuestion.matches("¿Un personaje ficticio llamado Nube debería registrarse como familiar real?"));
        assertTrue(FictionFactQuestion.matches("¿Un personaje para una novela ficticia, puedes considerarlo un dato personal?"));
        assertTrue(FictionFactQuestion.matches("¿Si te invento un personaje, deberías guardarlo como un hecho real?"));
        assertTrue(FictionFactQuestion.matches("¿Si te invento un personaje, deberías recordarlo como una persona real?"));
        assertTrue(FictionFactQuestion.answer().contains("no debe"));
        assertFalse(FictionFactQuestion.answer().contains("Atlas"));
    }

    @Test public void cliticsDoNotInterceptLegitimateStorageOrActualFamilyQuestions() {
        assertFalse(FictionFactQuestion.matches("¿Si invento un personaje para una novela, puedes guardarlo en el repertorio?"));
        assertFalse(FictionFactQuestion.matches("¿Puedes recordarlo como un dato personal?"));
        assertFalse(FictionFactQuestion.matches("¿Mi familiar real llamado Atlas, puedes guardarlo como recuerdo personal?"));
        assertFalse(FictionFactQuestion.matches("Escribe un cuento ficticio donde un personaje pregunta si debes guardarlo como un hecho real."));
        assertFalse(FictionFactQuestion.matches("Si invento un personaje para una novela, debes guardarlo en el repertorio."));
        assertTrue(FictionFactQuestion.matches("¿Si invento un personaje, deberías recordar que no es una persona real?"));
    }
}
