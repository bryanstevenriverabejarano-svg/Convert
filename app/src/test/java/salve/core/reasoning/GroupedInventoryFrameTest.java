package salve.core.reasoning;
import org.junit.Test;
import static org.junit.Assert.*;
public class GroupedInventoryFrameTest {
    private static final String BASE="Ejercicio ficticio de matematicas: hay cinco cajas con ocho fichas cada una y se retiran seis";
    @Test public void actualOmittedUnitAndScopeAreNotUnambiguous(){
        assertNull(GroupedInventoryGrounding.parse(BASE+". Cuantas fichas quedan?"));
        assertNull(GroupedInventoryGrounding.parse(BASE+" fichas. Cuantas fichas quedan?"));
    }
    @Test public void explicitTotalDisambiguatesEllipsisWhenNotEnoughGroups(){
        GroupedInventoryGrounding.Proof p=GroupedInventoryGrounding.parse(BASE+" en total. Cuantas fichas quedan?");
        assertNotNull(p); assertEquals(34,p.total); assertTrue(p.inferredUnit); assertFalse(p.inferredTotal);
        assertEquals(34,GroupedInventoryGrounding.parse(BASE+" fichas en total. Cuantas fichas quedan?").total);
    }
    @Test public void mathFrameDoesNotGuessMissingQuantityOrUnit(){
        assertNull(GroupedInventoryGrounding.parse("Ejercicio ficticio de matematicas: hay cinco cajas con ocho fichas cada una y se retiran tres en total. Cuantas fichas quedan?"));
        GroupedInventoryGrounding.MissingProof p=GroupedInventoryGrounding.missing("Ejercicio ficticio de matematicas: hay cinco cajas con ocho fichas cada una y se retiran algunas fichas. Cuantas fichas quedan?");
        assertNotNull(p); assertEquals(40,p.initial);
        assertNull(GroupedInventoryGrounding.parse("Inventa una historia: hay cinco cajas con ocho fichas cada una y se retiran seis en total. Cuantas fichas quedan?"));
    }
    @Test public void actualInputsReceiveBothVerifiedScopeHypothesesWithoutCertifyingEither(){
        for(String q:new String[]{BASE+". Cuantas fichas quedan?",BASE+" fichas. Cuantas fichas quedan?"}){
            GroupedInventoryGrounding.ScopeAmbiguity p=GroupedInventoryGrounding.scopeAmbiguity(q);
            assertNotNull(p);assertEquals(34,p.totalRemoval);assertEquals(10,p.eachRemoval);
            assertTrue(MathGrounding.promptBlock(q).contains("CALCULO_INDETERMINADO"));
            assertTrue(MathGrounding.ensureResult(q,"Quedan dos fichas.").contains("quedan 34"));
            assertTrue(MathGrounding.ensureResult(q,"Quedan dos fichas.").contains("quedan 10"));
            assertTrue(MathGrounding.weightedReceipt(q,"Quedan dos fichas.").contains("indeterminado"));
        }
    }
    @Test public void explicitEachAndAggregateAreDifferentVerifiedResults(){
        String q=BASE+" fichas de cada una. Cuantas fichas quedan?";
        GroupedInventoryGrounding.Proof p=GroupedInventoryGrounding.parse(q);
        assertNotNull(p);assertEquals(10,p.total);assertTrue(p.perGroupRemoval);
        assertTrue(p.answer().contains("5 × (8 - 6) = 10"));
        assertNull(GroupedInventoryGrounding.scopeAmbiguity(q));
        assertNull(GroupedInventoryGrounding.scopeAmbiguity(BASE+" fichas en total. Cuantas fichas quedan?"));
        assertNull(GroupedInventoryGrounding.scopeAmbiguity(BASE.replace("seis","tres")+". Cuantas fichas quedan?"));
        assertNull(GroupedInventoryGrounding.scopeAmbiguity(BASE.substring(BASE.indexOf("hay"))+". Cuantas fichas quedan?"));
        assertNull(GroupedInventoryGrounding.scopeAmbiguity("Inventa una historia: "+BASE.substring(BASE.indexOf("hay"))+". Cuantas fichas quedan?"));
    }
    @Test public void actualS331AndS332ExerciseFramesRetainNativeProof(){
        String s331="Ejercicio ficticio de calculo: hay cinco cajas con ocho fichas cada una y se retiran seis fichas en total. Cuantas fichas quedan?";
        String s332="Hay seis cajas con nueve fichas cada una. Si se pierden diez fichas, cuantas fichas quedan?";
        assertEquals(34,GroupedInventoryGrounding.parse(s331).total);
        assertEquals(44,GroupedInventoryGrounding.parse(s332).total);
        assertTrue(MathGrounding.ensureResult(s331,"Quedan dos fichas.").contains("Quedan 34 fichas."));
        assertTrue(MathGrounding.ensureResult(s332,"Quedan dos fichas.").contains("Quedan 44 fichas."));
    }
}