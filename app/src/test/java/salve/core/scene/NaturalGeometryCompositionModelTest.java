package salve.core.scene;
import org.junit.Test;
import static org.junit.Assert.*;
public class NaturalGeometryCompositionModelTest {
    private static final String REQUEST="Quisiera una escena con tres círculos, uno rojo, otro verde y otro blanco.";
    private static final String GOOD="LAB1\nO ONE CIRCLE - RED 200 500 0 60 ON\nO TWO CIRCLE - GREEN 500 500 0 60 ON\nO THREE CIRCLE - WHITE 800 500 0 60 ON";
    @Test public void actualModelAdapterUsesComposedCountsAndPalette(){
        assertTrue(ObjectLabModel.requested(REQUEST));
        var result=ObjectLabModel.proposeDiagnostic(REQUEST,()->true,(p,g)->{
            assertTrue(p.contains("CIRCLE=RED"));assertTrue(p.contains("CIRCLE=GREEN"));assertTrue(p.contains("CIRCLE=WHITE"));
            assertTrue(g.contains("CIRCLE - RED"));assertTrue(g.contains("CIRCLE - GREEN"));assertTrue(g.contains("CIRCLE - WHITE"));
            return CoverScene.ModelOutput.text(GOOD);
        });
        assertEquals(CoverScene.Status.READY,result.status);assertEquals(GOOD,result.spec.encode());
    }
    @Test public void wrongCompositionCannotPass(){
        var result=ObjectLabModel.proposeDiagnostic(REQUEST,()->true,(p,g)->CoverScene.ModelOutput.text(GOOD.replace("CIRCLE - WHITE","CIRCLE - RED")));
        assertNull(result.spec);assertEquals(ObjectLabModel.Rejection.COLOR,result.rejection);
    }
    @Test public void ambiguousReferencesAndMixedActionsStayOutsideImplicitRoute(){
        assertFalse(ObjectLabModel.requested("Crea una escena con dos círculos, uno rojo y un cuadrado azul y otro verde"));
        assertFalse(ObjectLabModel.requested("Quisiera una escena con tres círculos, uno rojo, otro verde y otro blanco y consulta recuerdos"));
        assertFalse(ObjectLabModel.requested("Escribe un relato de tres círculos, uno rojo, otro verde y otro blanco"));
    }
    @Test public void holdoutNormalization(){NaturalGeometryHoldout.main(new String[0]);}
    @Test public void holdoutVaried(){NaturalGeometryTransferHoldout.main(new String[0]);}
    @Test public void holdoutComposition(){NaturalGeometryCompositionalHoldout.main(new String[0]);}
    @Test public void randomizedExactAndRejections(){NaturalGeometryRandomizedHoldout.main(new String[0]);}
}
