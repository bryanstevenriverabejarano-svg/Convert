package salve.core.memory;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class MemoryWritePolicyTest {
    @Test
    public void storesStableFirstPersonFacts() {
        assertTrue(MemoryWritePolicy.shouldPersist("Mi nombre es Bryan"));
        assertTrue(MemoryWritePolicy.shouldPersist("Prefiero respuestas cortas"));
        assertTrue(MemoryWritePolicy.shouldPersist("Vivo en Vitoria-Gasteiz"));
    }

    @Test
    public void skipsQuestionsAndCasualMessages() {
        assertFalse(MemoryWritePolicy.shouldPersist("¿Cómo estás?"));
        assertFalse(MemoryWritePolicy.shouldPersist("Cuéntame algo interesante"));
        assertFalse(MemoryWritePolicy.shouldPersist("Prefiero café?"));
    }

    @Test
    public void extractsStructuredProfileFact() {
        MemoryProfileFact fact = MemoryWritePolicy.extractProfileFact("Vivo en Vitoria-Gasteiz");

        assertEquals("residence", fact.getCategory());
        assertEquals("Vivo en Vitoria-Gasteiz", fact.getStatement());
    }
    @Test public void inventedOrQuotedNamesNeverBecomePersonalFacts() {
        for (String input : new String[] {"Imagina un personaje ficticio llamado Luna que dice Soy Luna. Explica sus memorias",
                "Salve, imagina que me llamo Luna", "Me llamo Luna en una historia ficticia",
                "La frase es «Me llamo Luna»", "Supongamos que me llamo Luna", "Me llamo Luna hipotéticamente"}) {
            assertTrue(input, MemoryWritePolicy.nonFactualNarrative(input));
            assertFalse(input, MemoryWritePolicy.shouldPersist(input));
            org.junit.Assert.assertNull(MemoryWritePolicy.extractProfileFact(input));
        }
    }

    @Test public void genuineExplicitNameAndCorrectionRemainStructuredFacts() {
        assertTrue(MemoryWritePolicy.shouldPersist("Mi nombre completo es Bryan Steven Rivera Bejarano"));
        assertEquals("name", MemoryWritePolicy.extractProfileFact("Mi nombre completo es Bryan Steven Rivera Bejarano").getCategory());
        assertEquals("name", MemoryWritePolicy.extractProfileFact("Corrijo mi nombre: me llamo Bryan Steven").getCategory());
    }
}
