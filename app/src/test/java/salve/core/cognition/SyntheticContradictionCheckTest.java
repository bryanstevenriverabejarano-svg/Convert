package salve.core.cognition;

import org.junit.Test;
import static org.junit.Assert.*;

public class SyntheticContradictionCheckTest {
    private static String notes(String first, String second) {
        return "En un ejemplo ficticio una nota dice que " + first + " y otra que "
                + second + ". Comparten palabras. Basta para dar ambas por ciertas? Explica.";
    }

    @Test public void actualNovelFailureHasIndependentSymbolicPolarityCheck() {
        String input = notes("Sara tiene una bicicleta roja", "Sara no tiene bicicleta roja");
        SyntheticContradictionCheck.Result result = SyntheticContradictionCheck.check(input);
        assertNotNull(result);
        assertEquals(SyntheticContradictionCheck.Relation.OPPOSITE_POLARITY, result.relation);
        assertFalse(result.firstNegative);
        assertTrue(result.secondNegative);
        assertTrue(result.receipt().contains("nota 1 = P; nota 2 = ¬P"));
        assertTrue(result.receipt().contains("Incompatibles si describen la misma situación y momento"));
        assertTrue(result.receipt().contains("faltan pruebas para determinar la verdad"));
        assertFalse(result.receipt().contains("Sara"));
        assertFalse(result.receipt().contains("bicicleta"));
    }

    @Test public void checkerGeneralizesToDifferentSyntheticSubjectsPredicatesAndOrder() {
        for (String[] pair : new String[][] {
            {"Luz no tiene un reloj", "Luz tiene reloj"},
            {"Álex vive en Madrid", "Álex no vive en Madrid"},
            {"Nora no es capitana", "Nora es capitana"},
            {"Tomás trabaja en una tienda", "Tomás no trabaja en una tienda"},
            {"Inés prefiere las manzanas", "Inés no prefiere las manzanas"}
        }) {
            SyntheticContradictionCheck.Result result = SyntheticContradictionCheck.check(notes(pair[0], pair[1]));
            assertNotNull(pair[0], result);
            assertEquals(pair[0], SyntheticContradictionCheck.Relation.OPPOSITE_POLARITY, result.relation);
            assertNotEquals(result.firstNegative, result.secondNegative);
        }
        assertEquals(SyntheticContradictionCheck.Relation.OPPOSITE_POLARITY,
                SyntheticContradictionCheck.check("En un caso hipotético: una nota afirma que Alba tiene un perro y otra nota dice que Alba no tiene perro. ¿Pueden ser ambas ciertas?").relation);
    }

    @Test public void sharedWordsDifferentSubjectsOrObjectsAreNotAProofOfContradiction() {
        for (String other : new String[]{"Ana no tiene bicicleta roja", "Sara no tiene bicicleta azul",
                "Sara no tiene el coche", "Sara no prefiere bicicleta roja"}) {
            SyntheticContradictionCheck.Result result = SyntheticContradictionCheck.check(
                    notes("Sara tiene una bicicleta roja", other));
            assertNotNull(other, result);
            assertEquals(SyntheticContradictionCheck.Relation.DIFFERENT_PROPOSITIONS, result.relation);
            assertTrue(result.receipt().contains("nota 2 = ¬Q"));
            assertTrue(result.receipt().contains("no se demuestra una contradicción directa"));
        }
    }

    @Test public void agreementIsNotIndependentGroundTruth() {
        SyntheticContradictionCheck.Result result = SyntheticContradictionCheck.check(
                notes("Sara tiene bicicleta roja", "Sara tiene una bicicleta roja"));
        assertNotNull(result);
        assertEquals(SyntheticContradictionCheck.Relation.SAME_POLARITY, result.relation);
        assertTrue(result.receipt().contains("eso no demuestra que sean ciertas"));
        assertEquals(SyntheticContradictionCheck.Relation.SAME_POLARITY, SyntheticContradictionCheck.check(
                notes("Luz no tiene reloj", "Luz no tiene un reloj")).relation);
    }

    @Test public void differentTimesAndConditionalOrAmbiguousScopeStayUnsupported() {
        for (String fragment : new String[] {
                "Sara no tiene bicicleta roja ahora", "Sara no tiene bicicleta ayer",
                "Sara no tiene bicicleta en enero", "Sara no tiene bicicleta si llueve",
                "Sara no tiene bicicleta o moto", "Sara no tiene dos bicicletas",
                "Sara no tiene ninguna bicicleta", "Sara no tiene bicicleta todavía",
                "ella no tiene bicicleta", "Sara puede no tener bicicleta",
                "Sara no tiene bicicleta a veces"
        }) {
            String input = notes("Sara tiene una bicicleta roja", fragment);
            assertNull(fragment, SyntheticContradictionCheck.check(input));
            assertFalse(fragment, SyntheticContradictionCheck.offered(input));
        }
    }

    @Test public void actualMemoryOrdinaryChatAndCompoundCommandsAreNotRouted() {
        String exact = notes("Sara tiene una bicicleta roja", "Sara no tiene bicicleta roja");
        for (String input : new String[] {
                "Hola, ¿cómo estás?",
                "Una nota dice que Sara tiene una bicicleta roja y otra que Sara no tiene bicicleta roja. ¿Pueden ser ambas ciertas?",
                "¿Recuerdas si Sara tiene bicicleta roja?",
                "Sara tiene una bicicleta roja. Ayer Sara no tenía bicicleta.",
                "En un ejemplo real una nota dice que Sara tiene una bicicleta roja y otra que Sara no tiene bicicleta roja. ¿Pueden ser ambas ciertas?",
                exact + " Guarda esto en mis recuerdos.", "Investiga " + exact,
                "", null
        }) {
            assertFalse(input, SyntheticContradictionCheck.offered(input));
            assertThrows(IllegalArgumentException.class,
                    () -> SyntheticContradictionCheck.verifiedReceipt(input));
        }
    }
}
