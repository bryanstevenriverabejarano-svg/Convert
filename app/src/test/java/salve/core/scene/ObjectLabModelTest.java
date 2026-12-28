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
    @Test public void acceptsNaturalTrailingPunctuationAndConjunction(){
        assertEquals(ObjectLabModel.request(REQUEST),ObjectLabModel.request("Laboratorio de objetos: 1 círculo, 1 rectángulo y 1 triángulo."));
        assertNotNull(ObjectLabModel.request("Laboratorio de objetos: 1 circulo!"));
        assertNotNull(ObjectLabModel.request("Laboratorio de objetos: 1 triángulo…"));
        assertNull(ObjectLabModel.request("Laboratorio de objetos: 1 círculo. Busca mi historial."));
    }
    @Test public void boundedGrammarHasRealChoicesForAllAdmittedCounts(){
        for(int c=0;c<=4;c++)for(int r=0;r<=4;r++)for(int t=0;t<=4;t++){
            int total=c+r+t;if(total<1||total>8)continue;
            java.util.Map<ObjectLab.Shape,Integer> wanted=new java.util.EnumMap<>(ObjectLab.Shape.class);
            if(c>0)wanted.put(ObjectLab.Shape.CIRCLE,c);if(r>0)wanted.put(ObjectLab.Shape.RECT,r);if(t>0)wanted.put(ObjectLab.Shape.TRIANGLE,t);
            String grammar=ObjectLabModel.grammar(wanted);
            assertTrue(grammar.length()>0&&grammar.length()<4096);assertFalse(grammar.contains("9999"));
            assertTrue(grammar.contains("id"+(total-1)+" ::= \""+(char)('A'+total-1)+"\" suffix"));
            assertTrue(grammar.contains("size ::= \"30\" | \"40\""));
            assertTrue(grammar.contains("rot ::= \"-180\" | \"-165\""));
            assertTrue(grammar.contains("cx0 ::="));assertTrue(grammar.contains("cy0 ::="));
        }
        String exact="LAB1\nO A_BOLA CIRCLE - BLUE 230 250 0 70 ON\nO B_CAJA RECT - WHITE 750 260 30 90 ON\nO C_TRI TRIANGLE - RED 260 760 -15 80 ON";
        assertNotNull(ObjectLabModel.propose(REQUEST,()->true,p->exact));
    }
    @Test public void reportsSpecificRejectionAndMakesOnlyOneFreshProposal(){
        String bad=SPEC.replace("BALL CIRCLE - BLUE 250","PRIVATEXYZ CIRCLE - BLUE 9999").replace("ON TAP BALL MOVE BOX 700 350","ON TAP PRIVATEXYZ MOVE BOX 700 350");
        AtomicInteger calls=new AtomicInteger();
        ObjectLabModel.Attempt fixed=ObjectLabModel.proposeDiagnostic(REQUEST,()->true,(p,g)->{
            if(calls.getAndIncrement()==0)return CoverScene.ModelOutput.text(bad);
            assertTrue(p.contains("BOUNDS"));assertFalse(p.contains("PRIVATEXYZ"));assertFalse(p.contains("9999"));
            return CoverScene.ModelOutput.text(SPEC);
        });
        assertEquals(2,calls.get());assertEquals(2,fixed.proposals);assertEquals(CoverScene.Status.READY,fixed.status);assertEquals(SPEC,fixed.spec.encode());
        ObjectLabModel.Attempt failed=ObjectLabModel.proposeDiagnostic(REQUEST,()->true,(p,g)->CoverScene.ModelOutput.text(bad));
        assertNull(failed.spec);assertEquals(2,failed.proposals);assertEquals(ObjectLabModel.Rejection.BOUNDS,failed.rejection);
    }
    @Test public void distinguishesFormatCountIdentityOverlapAndRuleReference(){
        String[] cases={SPEC.replace("LAB1","HTML"),SPEC.replace("TRIANGLE","RECT"),SPEC.replace("BOX RECT","BALL RECT"),
                SPEC.replace("600 250","270 250"),SPEC.replace("ON TAP BALL MOVE BOX","ON TAP BALL MOVE MISSING"),
                SPEC.replace("700 350","990 990"),SPEC.replace("TRI TRIANGLE - RED 500 700 0 80 ON","TRI TRIANGLE - RED 500 700 0 80 OFF")};
        ObjectLabModel.Rejection[] reasons={ObjectLabModel.Rejection.FORMAT,ObjectLabModel.Rejection.COUNT,ObjectLabModel.Rejection.ID,
                ObjectLabModel.Rejection.OVERLAP,ObjectLabModel.Rejection.RULE_REFERENCE,ObjectLabModel.Rejection.RULE_ACTION,ObjectLabModel.Rejection.HIDDEN};
        for(int i=0;i<cases.length;i++){
            // Return the same invalid candidate twice except rule-reference: no-rule retry is separately tested.
            final String candidate=cases[i];AtomicInteger calls=new AtomicInteger();
            ObjectLabModel.Attempt failed=ObjectLabModel.proposeDiagnostic(REQUEST,()->true,(p,g)->{
                calls.incrementAndGet();return CoverScene.ModelOutput.text(candidate);});
            assertNull(failed.spec);assertEquals(2,calls.get());
            assertEquals(reasons[i],failed.rejection);
        }
    }
    @Test public void invalidOptionalRuleCanBeReplannedWithoutRuleButNotRepaired(){
        String bad=SPEC.replace("MOVE BOX","MOVE MISSING");
        String newModelScene=SPEC.substring(0,SPEC.indexOf("\nON TAP"));
        AtomicInteger calls=new AtomicInteger();
        ObjectLabModel.Attempt result=ObjectLabModel.proposeDiagnostic(REQUEST,()->true,(p,g)->{
            if(calls.getAndIncrement()==0)return CoverScene.ModelOutput.text(bad);
            assertTrue(p.contains("RULE_REFERENCE"));assertFalse(g.contains("rule? rule? rule?"));return CoverScene.ModelOutput.text(newModelScene);
        });
        assertEquals(2,calls.get());assertEquals(CoverScene.Status.READY,result.status);assertEquals(newModelScene,result.spec.encode());
    }
    @Test public void noRetryOnColdOrCancellation(){
        AtomicInteger calls=new AtomicInteger();
        ObjectLabModel.Attempt cold=ObjectLabModel.proposeDiagnostic(REQUEST,()->true,(p,g)->{
            calls.incrementAndGet();return CoverScene.ModelOutput.failure(CoverScene.Status.MODEL_NOT_RESIDENT);});
        assertEquals(1,calls.get());assertEquals(1,cold.proposals);assertNull(cold.spec);
        AtomicBoolean current=new AtomicBoolean(true);
        assertEquals(CoverScene.Status.CANCELLED,ObjectLabModel.proposeDiagnostic(REQUEST,current::get,(p,g)->{
            current.set(false);return CoverScene.ModelOutput.text("not LAB1");}).status);
    }
    @Test public void importedDrawingHasNativePlacementAndIsNotModelOutput(){
        ObjectLab.Asset a=ObjectLab.Asset.importDrawing("A",ObjectLab.AssetSource.MODEL_DRAWING,Collections.singletonList(new float[]{0,0,100,100}),100,100,()->true);
        ObjectLab.Spec s=ObjectLabModel.importedDrawing(a);assertNotNull(s);assertEquals("DIBUJO",s.nodes().get(0).id);
        assertEquals(ObjectLab.Shape.PATH,s.nodes().get(0).shape);assertEquals("A",s.nodes().get(0).assetId);
    }
}
