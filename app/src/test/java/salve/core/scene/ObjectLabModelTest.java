package salve.core.scene;

import org.junit.Test;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.Collections;
import static org.junit.Assert.*;

public class ObjectLabModelTest {
    private static final String REQUEST="Laboratorio de objetos: 1 círculo, 1 rectángulo, 1 triángulo";
    private static final String SPEC="LAB1\nO BALL CIRCLE - BLUE 250 250 0 70 ON\nO BOX RECT - WHITE 600 250 0 80 ON\nO TRI TRIANGLE - RED 500 700 0 80 ON\nON TAP BALL MOVE BOX 700 350";
    @Test public void modelProducesRealSceneAndVerifiedRule(){
        ObjectLab.Spec s=ObjectLabModel.propose(REQUEST,()->true,prompt->{
            assertTrue(prompt.contains("CIRCLE=1"));assertTrue(prompt.contains("TRIANGLE=1"));assertFalse(prompt.contains(REQUEST));return SPEC;
        });
        assertNotNull(s);assertEquals(SPEC,s.encode());ObjectLab.Engine e=new ObjectLab.Engine(s,()->true);
        ObjectLab.Receipt r=e.touch(0,ObjectLab.Gesture.TAP,250,250,250,250);
        assertEquals(ObjectLab.Outcome.APPLIED,r.outcome);assertEquals(700,r.after.get(1).x);
    }
    @Test public void malformedExtraWrongAssetAndBadRuleRejected(){
        String[] invalid={SPEC+"\nO EXTRA CIRCLE - BLUE 800 800 0 40 ON",SPEC.replace("TRIANGLE","RECT"),
          SPEC.replace("600 250","270 250"),SPEC.replace("700 350","990 990"),
          SPEC.replace("ON TAP BALL MOVE BOX 700 350","ON TAP BALL CREATE SPY PATH FILE BLUE 500 500 0 20 ON"),
          SPEC.replace("TRI TRIANGLE - RED 500 700 0 80 ON","TRI TRIANGLE - RED 500 700 0 80 OFF")};
        for(String bad:invalid)assertNull(bad,ObjectLabModel.propose(REQUEST,()->true,p->bad));
    }
    @Test public void noRawPrivateTextOrRevokedSessionModelUse(){
        AtomicInteger calls=new AtomicInteger();AtomicBoolean current=new AtomicBoolean(true);
        assertNull(ObjectLabModel.propose(REQUEST+" y consulta mis recuerdos",current::get,p->{calls.incrementAndGet();return SPEC;}));assertEquals(0,calls.get());
        assertNull(ObjectLabModel.propose(REQUEST,current::get,p->{current.set(false);return SPEC;}));
        assertNull(ObjectLabModel.propose(REQUEST,current::get,p->{fail("No model after revocation");return SPEC;}));
    }
    @Test public void typedNativeGrammarAndDiagnosticPreserveNoFallback(){
        String grammar=ObjectLabModel.grammar(ObjectLabModel.request(REQUEST));
        assertTrue(grammar.contains("LAB1"));assertTrue(grammar.contains("CIRCLE"));assertTrue(grammar.contains("RECT"));assertTrue(grammar.contains("TRIANGLE"));
        assertTrue(grammar.contains("rule? rule? rule?"));assertFalse(grammar.contains("HTML"));
        ObjectLabModel.Attempt failure=ObjectLabModel.proposeDiagnostic(REQUEST,()->true,(p,g)->CoverScene.ModelOutput.failure(CoverScene.Status.MODEL_NOT_RESIDENT));
        assertEquals(CoverScene.Status.MODEL_NOT_RESIDENT,failure.status);assertNull(failure.spec);
        ObjectLabModel.Attempt valid=ObjectLabModel.proposeDiagnostic(REQUEST,()->true,(p,g)->CoverScene.ModelOutput.text(SPEC));
        assertEquals(CoverScene.Status.READY,valid.status);assertNotNull(valid.spec);
    }
    @Test public void importedDrawingHasNativePlacementAndIsNotModelOutput(){
        ObjectLab.Asset a=ObjectLab.Asset.importDrawing("A",ObjectLab.AssetSource.MODEL_DRAWING,Collections.singletonList(new float[]{0,0,100,100}),100,100,()->true);
        ObjectLab.Spec s=ObjectLabModel.importedDrawing(a);assertNotNull(s);assertEquals("DIBUJO",s.nodes().get(0).id);
        assertEquals(ObjectLab.Shape.PATH,s.nodes().get(0).shape);assertEquals("A",s.nodes().get(0).assetId);
    }
}
