package salve.core.reasoning;

import org.junit.Test;
import static org.junit.Assert.*;

public class GroupedInventoryMissingNaturalTest {
    private static final String ACTUAL="Ejercicio ficticio independiente: hay cinco bandejas con ocho vasos cada una y perdemos algunos vasos, cuantos quedan exactamente? No supongas cantidades que no aparecen.";
    @Test public void actualUnknownQuantityHasOnlyComputedInitialAndNeverFinal(){
        assertNull(GroupedInventoryGrounding.parse(ACTUAL));
        GroupedInventoryGrounding.MissingProof p=GroupedInventoryGrounding.missing(ACTUAL);
        assertNotNull(p);assertEquals(40,p.initial);
        assertTrue(MathGrounding.promptBlock(ACTUAL).contains("CALCULO_INDETERMINADO"));
        String bad="Quedan 32 vasos exactamente.";
        assertNotNull(MathGrounding.problem(ACTUAL,bad));
        assertTrue(p.claimsExactFinal("Quedan exactamente treinta vasos."));
        assertFalse(p.claimsExactFinal("Si retiramos 8 vasos, quedarían 32 vasos."));
        assertFalse(p.claimsExactFinal("Había 40 vasos. No se sabe cuántos quedan."));
        String answer=MathGrounding.ensureResult(ACTUAL,bad);
        assertTrue(answer.contains("inicialmente había 40 vasos"));
        assertTrue(answer.contains("falta saber cuántos se retiraron"));
        assertFalse(answer.contains("32"));
        String receipt=MathGrounding.weightedReceipt(ACTUAL,bad);
        assertTrue(receipt.contains("5 × 8 = 40"));
        assertTrue(receipt.contains("Total final: indeterminado"));
        assertTrue(receipt.contains("Borrador: afirmó un total exacto no derivable"));
        assertFalse(receipt.contains("vasos"));
    }
    @Test public void novelFramesAndPassiveSeparateSentenceRemainUnknown(){
        assertEquals(24,GroupedInventoryGrounding.missing("Otro ejercicio ficticio: hay cuatro bolsas con seis fichas cada una y perdemos varias fichas, cuantas fichas quedan exactamente?").initial);
        assertEquals(21,GroupedInventoryGrounding.missing("Hay tres filas con siete tarjetas cada una. Si se pierden algunas tarjetas, cuantas tarjetas quedan exactamente?").initial);
        assertEquals(12,GroupedInventoryGrounding.missing("Ejercicio de aritmética: si hay tres cajas con cuatro piezas cada una y retiramos unas cuantas piezas en total, cuantas quedan? No inventes cantidades.").initial);
    }
    @Test public void exactVagueCreativeAndMismatchedTasksDoNotActivateUnknownRoute(){
        String exact="Hay cuatro cajas con seis tornillos cada una. Si se pierden siete tornillos, cuantos tornillos quedan?";
        assertNull(GroupedInventoryGrounding.missing(exact));
        assertEquals(17,GroupedInventoryGrounding.parse(exact).total);
        for(String q:new String[]{
            "Ejercicio ficticio independiente: hay cinco bandejas con ocho vasos cada una y perdemos algunos platos, cuantos quedan exactamente?",
            "Ejercicio ficticio independiente: hay cinco bandejas con ocho vasos cada una y perdemos algunos vasos de cada bandeja, cuantos quedan exactamente?",
            "Ejercicio ficticio independiente: hay cinco bandejas con ocho vasos cada una y perdemos algunos vasos y añadimos uno, cuantos quedan?",
            "Inventa un cuento: hay cinco bandejas con ocho vasos cada una y perdemos algunos vasos, cuantos quedan exactamente?",
            "Ejercicio ficticio independiente: hay una bandeja con dos vasos cada una y perdemos algunos vasos, cuantos quedan exactamente?",
            "Ejercicio ficticio independiente: hay cinco bandejas con ocho vasos cada una y perdemos algunos vasos, cuantas bandejas quedan exactamente?"
        })assertNull(q,GroupedInventoryGrounding.missing(q));
    }
}
