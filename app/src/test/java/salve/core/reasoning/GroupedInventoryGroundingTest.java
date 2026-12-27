package salve.core.reasoning;
import org.junit.Test;
import static org.junit.Assert.*;

public class GroupedInventoryGroundingTest {
    private static final String ACTUAL="Tengo tres cajas con cuatro tornillos cada una y retiro cinco tornillos en total. Cuantos quedan? Respuesta breve con la operacion.";
    @Test public void actualErrorRepairedWithNativeCalculation(){
        assertNull(MathGrounding.requested(ACTUAL)); // old direct expression route stays narrow
        GroupedInventoryGrounding.Proof p=GroupedInventoryGrounding.parse(ACTUAL);
        assertNotNull(p);assertEquals(7,p.total);assertEquals("3 × 4 − 5",p.expression());
        assertTrue(MathGrounding.promptBlock(ACTUAL).contains("= 7"));
        assertNotNull(MathGrounding.problem(ACTUAL,"Quedan dos tornillos."));
        assertEquals(p.answer(),MathGrounding.ensureResult(ACTUAL,"Quedan dos tornillos."));
        assertTrue(MathGrounding.weightedReceipt(ACTUAL,"Quedan dos tornillos.").contains("no coincide"));
        assertFalse(MathGrounding.weightedReceipt(ACTUAL,"Quedan dos tornillos.").contains("tornillos"));
        String digits=ACTUAL.replace("tres","3").replace("cuatro","4").replace("cinco","5");
        assertEquals(p.answer(),MathGrounding.ensureResult(digits,"Te quedan 7 tornillos."));
    }
    @Test public void newCasesUseSameRelation(){
        String s127="Ahora hay cuatro paquetes con seis tarjetas cada uno y retiro siete tarjetas en total. Cuantas quedan? Respuesta breve con la operacion.";
        assertEquals(17,GroupedInventoryGrounding.parse(s127).total);
        assertTrue(MathGrounding.ensureResult(s127,"No lo sé").contains("4 × 6 − 7 = 17"));
        assertEquals(17,GroupedInventoryGrounding.parse("Hay 5 bolsas con cuatro canicas cada una y saco 3 canicas en total. ¿Cuantas quedan?").total);
        assertEquals(31,GroupedInventoryGrounding.parse("Tengo cuatro lotes con nueve lápices cada uno y quito cinco lápices en total. ¿Cuantos lápices quedan?").total);
        assertEquals(0,GroupedInventoryGrounding.parse("Hay dos paquetes con tres cartas cada uno y retiro seis cartas en total. ¿Cuantas quedan?").total);
    }
    @Test public void ambiguityAndOtherTasksAbstain(){
        for(String q:new String[]{
            "Tengo tres cajas con cuatro tornillos cada una y retiro cinco tornillos. ¿Cuantos quedan?",
            "Tengo tres cajas con cuatro tornillos cada una y retiro cinco tornillos de cada caja. ¿Cuantos quedan?",
            "Tengo tres cajas con cuatro tornillos cada una y retiro cinco tuercas en total. ¿Cuantos quedan?",
            "Tengo tres cajas con cuatro tornillos cada una y retiro trece tornillos en total. ¿Cuantos quedan?",
            "Tengo tres cajas con cuatro tornillos cada una y retiro cinco tornillos en total. ¿Cuantas cajas quedan?",
            "Tengo tres cajas con cuatro tornillos cada una y retiro cinco tornillos en total y agrego dos. ¿Cuantos quedan?",
            "Escribe un relato de cajas con tornillos."}) assertNull(q,GroupedInventoryGrounding.parse(q));
    }
}
