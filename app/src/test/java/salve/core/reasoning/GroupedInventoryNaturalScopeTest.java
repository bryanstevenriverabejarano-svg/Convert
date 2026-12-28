package salve.core.reasoning;

import org.junit.Test;
import static org.junit.Assert.*;

public class GroupedInventoryNaturalScopeTest {
    private static final String FRAMED="Salve, ejercicio ficticio independiente: para explicar una regla general, si hay cuatro cajas con seis tornillos cada una y perdemos siete, cuantos quedan? Explica como comprobar tu resultado.";
    private static final String SEGMENTED="Hay cuatro cajas con seis tornillos cada una. Si se pierden siete tornillos, cuantos tornillos quedan?";
    private static final String STRICT="Tengo cuatro cajas con seis tornillos cada una y retiro siete tornillos en total. Cuantos tornillos quedan?";
    private static final String CONTRADICTORY="Quedan tres tornillos. 4×6=24, 24−7=17.";

    @Test public void actualNaturalFormsResolveOnlyWithValidPhysicalScope(){
        for(String q:new String[]{FRAMED,SEGMENTED,STRICT}){
            GroupedInventoryGrounding.Proof p=GroupedInventoryGrounding.parse(q);
            assertNotNull(q,p);
            assertEquals(17,p.total);
            assertTrue(MathGrounding.promptBlock(q).contains("= 17"));
            assertNotNull(MathGrounding.problem(q,CONTRADICTORY));
            String receipt=MathGrounding.weightedReceipt(q,CONTRADICTORY);
            assertTrue(receipt.contains("no coincide"));
            assertTrue(receipt.contains("contradice"));
            assertFalse(receipt.contains("tornillos"));
            String answer=MathGrounding.ensureResult(q,CONTRADICTORY);
            assertTrue(answer.contains("Quedan 17 tornillos"));
            assertFalse(answer.contains("Quedan tres"));
        }
        String withExplanation=MathGrounding.ensureResult(FRAMED,CONTRADICTORY);
        assertTrue(withExplanation.contains("17 + 7 = 24"));
        assertTrue(withExplanation.contains("supera tanto el número de grupos"));
        assertEquals("Comprobación local: 4 × 6 − 7 = 17. Quedan 17 tornillos.",
                MathGrounding.ensureResult(STRICT,CONTRADICTORY));
    }

    @Test public void genericNewItemsAndVerbalNumbersAreNotFixtureSpecific(){
        assertEquals(22,GroupedInventoryGrounding.parse(
                "Otro ejercicio ficticio: si hay cinco bolsas con seis canicas cada una y perdemos ocho, cuantas canicas quedan?").total);
        assertEquals(13,GroupedInventoryGrounding.parse(
                "Hay 3 filas con 7 fichas cada una. Si se quitan 8 fichas, ¿Cuantas quedan?").total);
        assertNull(GroupedInventoryGrounding.parse(
                "Ejercicio de aritmética: si hay cuatro paquetes con cinco cartas cada uno y retiramos una carta en total, cuantas quedan?"));
        // Same label must be used; do not silently singularize or translate unit labels.
        assertEquals(18,GroupedInventoryGrounding.parse(
                "Ejercicio de aritmética: si hay cuatro paquetes con cinco cartas cada uno y retiramos dos cartas en total, cuantas quedan?").total);
    }

    @Test public void incompleteAmbiguousCreativeOrImpossibleTasksAreNotConverted(){
        for(String q:new String[]{
                "Otro ejercicio ficticio: si hay cuatro cajas con seis tornillos cada una y perdemos dos, cuantos quedan?",
                "Otro ejercicio ficticio: si hay ocho cajas con tres tornillos cada una y perdemos cinco, cuantos quedan?",
                "Otro ejercicio ficticio: si hay tres cajas con ocho tornillos cada una y perdemos cinco, cuantos quedan?",
                "Hay cuatro cajas con seis tornillos cada una. Si se pierden dos tornillos, cuantos tornillos quedan?",
                "Hay cuatro cajas con seis tornillos cada una. Si se pierden siete cajas, cuantos tornillos quedan?",
                "Hay cuatro cajas con seis tornillos cada una. Si se pierden veinticinco tornillos, cuantos quedan?",
                "Otro ejercicio ficticio: si hay cuatro cajas con seis tornillos cada una y se pierden siete tornillos de cada caja, cuantos quedan?",
                "Otro ejercicio ficticio: escribe un cuento sobre cuatro cajas con seis tornillos cada una y perdemos siete, cuantos quedan?",
                "Inventa un cuento: hay cuatro cajas con seis tornillos cada una. Si se pierden siete tornillos, cuantos quedan?",
                "Tengo cuatro cajas con seis tornillos cada una y retiro siete tornillos. Cuantos quedan?",
                "Otro ejercicio ficticio: si hay cuatro cajas con seis tornillos cada una y perdemos siete, cuantos cajas quedan?",
                "Hay cuatro cajas con seis tornillos cada una. Si se pierden siete tornillos pero se agregan dos, cuantos quedan?"
        }) assertNull(q,GroupedInventoryGrounding.parse(q));
    }

    @Test public void finalClaimDetectionDoesNotTreatAllNumericMentionsAsProof(){
        GroupedInventoryGrounding.Proof p=GroupedInventoryGrounding.parse(FRAMED);
        assertTrue(p.contradicts("Quedan 3 tornillos. El cálculo luego llega a 17."));
        assertTrue(p.contradicts("Quedan tres. La operación da 17."));
        assertTrue(p.contradicts("El resultado final es tres tornillos. La ecuación da 17."));
        assertFalse(p.contradicts("Quedan cuatro cajas. Al final, quedan 17 tornillos."));
        assertFalse(p.contradicts("Quedan 17 tornillos. La comprobación suma 24."));
        assertNull(MathGrounding.problem(FRAMED,"Quedan 17 tornillos. 4×6=24, 24−7=17."));
    }
}
