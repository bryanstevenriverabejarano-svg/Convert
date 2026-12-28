package salve.core.reasoning;
import org.junit.Test;
import static org.junit.Assert.*;

public class GroupedInventoryMissingTest {
    private static final String ACTUAL="Hay cinco bandejas con siete vasos cada una y retiro algunos vasos. Cuantos quedan? Si falta un dato, dime cual en una frase.";
    @Test public void actualUnknownRemovalNeverBecomesFinalTotal(){
        assertNull(GroupedInventoryGrounding.parse(ACTUAL));
        GroupedInventoryGrounding.MissingProof proof=GroupedInventoryGrounding.missing(ACTUAL);
        assertNotNull(proof);assertEquals(35,proof.initial);
        assertTrue(MathGrounding.promptBlock(ACTUAL).contains("CALCULO_INDETERMINADO"));
        assertTrue(MathGrounding.ensureResult(ACTUAL,"Quedan 35 vasos.").contains("falta saber cuántos se retiraron"));
        assertFalse(MathGrounding.ensureResult(ACTUAL,"Quedan 35 vasos.").contains("Quedan 35"));
        String receipt=MathGrounding.weightedReceipt(ACTUAL,"Quedan 35 vasos.");
        assertTrue(receipt.contains("5 × 7 = 35"));assertTrue(receipt.contains("Total final: indeterminado"));
        assertFalse(receipt.contains("vasos"));
    }
    @Test public void unknownAmountsInNewDomains(){
        assertEquals(24,GroupedInventoryGrounding.missing("Tengo 4 cajas con seis piezas cada una y quito varias piezas en total. ¿Cuantas piezas quedan?").initial);
        assertEquals(15,GroupedInventoryGrounding.missing("Hay tres sacos con cinco libros cada uno y saco algunos libros. ¿Cuantos quedan?").initial);
    }
    @Test public void completeOrAmbiguousDoNotUseUnknownProof(){
        for(String q:new String[]{
            "Hay cinco bandejas con siete vasos cada una y retiro dos vasos en total. ¿Cuantos quedan?",
            "Hay cinco bandejas con siete vasos cada una y retiro algunos platos. ¿Cuantos quedan?",
            "Hay cinco bandejas con siete vasos cada una y retiro algunos vasos de cada bandeja. ¿Cuantos quedan?",
            "Hay cinco bandejas con siete vasos cada una y retiro algunos vasos y agrego dos. ¿Cuantos quedan?",
            "Hay cinco bandejas con cero vasos cada una y retiro algunos vasos. ¿Cuantos quedan?",
            "Hay cinco bandejas con siete vasos cada una y retiro algunos vasos. ¿Cuantas bandejas quedan?"})assertNull(q,GroupedInventoryGrounding.missing(q));
    }
}
