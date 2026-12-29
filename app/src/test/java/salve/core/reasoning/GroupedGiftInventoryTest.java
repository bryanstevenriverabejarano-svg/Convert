package salve.core.reasoning;

import org.junit.Test;
import static org.junit.Assert.*;

public class GroupedGiftInventoryTest {
    private static final String ACTUAL="Si tengo tres cajas con dos lapices cada una y regalo uno, cuantos me quedan?";
    private static final String NAMED="Si tengo tres cajas con dos lapices cada una y regalo un lapiz, cuantos me quedan?";
    @Test public void actualVerbalFormsUseVerifiedArithmetic(){
        for(String q:new String[]{ACTUAL,NAMED,
                "Si tengo 3 cajas con 2 lapices cada una y regalo 1 lapiz, cuantos me quedan?",
                "Si tengo tres cajas con dos lapices cada una y regalo un lapiz en total, cuantos lapices me quedan?"}){
            GroupedInventoryGrounding.Proof p=GroupedInventoryGrounding.parse(q);
            assertNotNull(q,p);assertEquals(5,p.total);assertEquals("3 × 2 − 1",p.expression());
            assertTrue(MathGrounding.promptBlock(q).contains("= 5"));
            assertTrue(MathGrounding.ensureResult(q,"Te quedan cuatro o cinco.").contains("Quedan 5 lapices"));
            assertTrue(MathGrounding.weightedReceipt(q,"Quedan 4 lapices.").contains("no coincide"));
            assertFalse(MathGrounding.weightedReceipt(q,"Quedan 4 lapices.").contains("lapices"));
        }
    }

    @Test public void inferredSingleObjectStatesAgreementRatherThanAHiddenAssumption(){
        assertTrue(GroupedInventoryGrounding.parse(ACTUAL).answer().contains("concordancia"));
        assertFalse(GroupedInventoryGrounding.parse(NAMED).answer().contains("concordancia"));
    }

    @Test public void unseenItemsAndCountsRemainGeneric(){
        assertEquals(11,GroupedInventoryGrounding.parse("Tengo tres paquetes con cuatro fichas cada uno y regalo una ficha, cuantas me quedan?").total);
        assertEquals(11,GroupedInventoryGrounding.parse("Tengo tres paquetes con cuatro fichas cada uno y regalo una, cuantas me quedan?").total);
        assertEquals(13,GroupedInventoryGrounding.parse("Tengo cuatro lotes con cuatro flores cada uno y regalo tres flores, cuantas flores quedan?").total);
        assertEquals(7,GroupedInventoryGrounding.parse("Tengo dos cajas con cuatro papeles cada una y regalo un papel, cuantos me quedan?").total);
        assertEquals(5,GroupedInventoryGrounding.parse("Tengo dos cajas con tres peces cada una y regalo un pez, cuantos peces me quedan?").total);
    }

    @Test public void uncertaintyWrongObjectsAndMixedOperationsNeverBecomeProof(){
        for(String q:new String[]{
                "Tengo tres cajas con dos lapices cada una y regalo una, cuantos me quedan?",
                "Tengo tres cajas con dos lapices cada una y regalo 1, cuantos me quedan?",
                "Tengo tres cajas con dos lapices cada una y regalo un lapiz, cuantas me quedan?",
                "Tengo tres cajas con dos lapices cada una y regalo un lapiz, cuantas cajas me quedan?",
                "Tengo tres paquetes con dos lapices cada uno y regalo uno, cuantos lapices quedan?",
                "Tengo tres cajas con dos fichas cada una y regalo una ficha, cuantas me quedan?",
                "Tengo tres cajas con dos lapices cada una y regalo algunas, cuantos me quedan?",
                "Tengo tres cajas con dos lapices cada una y regalo una caja, cuantos lapices quedan?",
                "Tengo tres cajas con dos lapices cada una y regalo una goma, cuantos lapices quedan?",
                "Tengo tres cajas con dos lapices cada una y regalo siete lapices, cuantos lapices quedan?",
                "Tengo tres cajas con dos lapices cada una y regalo un lapiz de cada una, cuantos lapices quedan?",
                "Tengo tres cajas con dos lapices cada una y regalo un lapiz y compro dos, cuantos quedan?",
                "Inventa un cuento: tengo tres cajas con dos lapices cada una y regalo un lapiz, cuantos me quedan?"
        })assertNull(q,GroupedInventoryGrounding.parse(q));
    }
}
