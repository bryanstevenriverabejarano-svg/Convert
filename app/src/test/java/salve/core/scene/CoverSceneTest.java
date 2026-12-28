package salve.core.scene;

import org.junit.Test;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

public class CoverSceneTest {
    private static final String REQUEST="Escena interactiva: 3 vasos, canica, 3 intercambios";
    private static final String VALID="SCENE1 ITEM=MARBLE X=14,53,88 HIDDEN=2 SWAPS=1-2,2-3,1-3";
    private static CoverScene.Spec spec(){return CoverScene.parse(VALID,CoverScene.request(REQUEST));}
    @Test public void typedModelRoundTripAndGeometry(){
        CoverScene.Spec s=spec();assertNotNull(s);assertEquals(VALID,s.encode());
        assertEquals(3,s.count());assertEquals(53,s.x(1));assertEquals(3,s.steps());assertEquals(CoverScene.Item.MARBLE,s.item);
        CoverScene.Spec apple=CoverScene.parse("SCENE1 ITEM=APPLE X=9,25,42,59,75,91 HIDDEN=1 SWAPS=1-6",
            CoverScene.request("Escena interactiva: 6 vasos, manzana, 1 intercambios"));
        assertNotNull(apple);assertEquals(6,apple.count());
    }
    @Test public void stableOwnershipAndSingleGuess(){
        CoverScene.Game g=new CoverScene.Game(spec());assertEquals(1,g.visibleItemSlot());assertNull(g.guess(1));
        assertTrue(g.start());assertFalse(g.start());assertEquals(-1,g.visibleItemSlot());
        CoverScene.Swap first=g.next(); assertTrue(g.completeSwap(first));assertEquals(1,g.coverId(0));
        assertFalse(g.completeSwap(first));assertNull(g.guess(0));assertEquals(-1,g.visibleItemSlot());
        assertTrue(g.completeSwap(g.next()));assertTrue(g.completeSwap(g.next()));
        assertEquals(CoverScene.Phase.GUESS,g.phase());assertEquals(1,g.coverId(2));
        assertNull(g.next());assertNull(g.guess(-1));assertNull(g.guess(3));assertEquals(-1,g.visibleItemSlot());
        assertEquals(Boolean.FALSE,g.guess(0));assertEquals(2,g.visibleItemSlot());assertEquals(0,g.selected());
        assertNull(g.guess(2));assertEquals(0,g.selected());assertFalse(g.start());
    }
    @Test public void namedCupSwapsKeepBAtPositionThreeNotC(){
        CoverScene.Request request=CoverScene.request("Escena interactiva: 3 vasos, canica, 2 intercambios");
        CoverScene.Spec s=CoverScene.parse("SCENE1 ITEM=MARBLE X=14,53,88 HIDDEN=2 SWAPS=1-2,2-3",request);
        CoverScene.Game g=new CoverScene.Game(s);g.start();
        CoverScene.Swap first=g.next();assertEquals(0,first.firstSlot);assertEquals(1,first.secondSlot);g.completeSwap(first);
        CoverScene.Swap second=g.next();assertEquals(0,second.firstSlot);assertEquals(2,second.secondSlot);g.completeSwap(second);
        assertEquals(2,g.coverId(0));assertEquals(0,g.coverId(1));assertEquals(1,g.coverId(2));
        assertEquals(Boolean.TRUE,g.guess(2));assertEquals(2,g.visibleItemSlot());
    }
    @Test public void correctTapAndCancelDoNotMutateOtherGames(){
        CoverScene.Spec s=spec();CoverScene.Game a=new CoverScene.Game(s),b=new CoverScene.Game(s);
        a.start();while(a.next()!=null)a.completeSwap(a.next());assertEquals(Boolean.TRUE,a.guess(2));
        assertEquals(CoverScene.Phase.SHOW,b.phase());assertEquals(1,b.visibleItemSlot());
        b.start();CoverScene.Swap pending=b.next();b.close();assertFalse(b.completeSwap(pending));assertNull(b.guess(1));assertEquals(-1,b.visibleItemSlot());
        assertEquals(VALID,s.encode());
    }
    @Test public void failClosedOnInvalidModelAndUnrecognizedCommand(){
        String[] invalid={VALID+" <script>",VALID.replace("MARBLE","APPLE"),VALID.replace("14,53,88","14,15,88"),
            VALID.replace("14,53,88","0,53,88"),VALID.replace("HIDDEN=2","HIDDEN=5"),
            VALID.replace("1-2","2-2"),VALID.replace("1-2","1-6"),VALID.replace("1-2,2-3,1-3","1-2,1-2,1-3"),
            VALID.replace("1-2,2-3,1-3","1-2"),VALID.replace("X=","URL=https://example.com X="),
            VALID+"\n"+VALID};
        for(String bad:invalid)assertNull(bad,CoverScene.parse(bad,CoverScene.request(REQUEST)));
        assertNull(CoverScene.request("Escena interactiva: 7 vasos, canica"));
        assertNull(CoverScene.request(REQUEST+" y lee recuerdos"));
        assertNull(CoverScene.request("Escena interactiva: 3 vasos, canica, 9 intercambios"));
        assertTrue(CoverScene.requested("Escena interactiva : inválida"));
        assertFalse(CoverScene.requested("Guarda: Escena interactiva: 3 vasos, canica"));
    }
    @Test public void dedicatedGrammarAndTypedFailuresDontInventScene(){
        String grammar=CoverScene.grammar(CoverScene.request("Escena interactiva: 2 vasos, manzana, 1 intercambios"));
        assertTrue(grammar.contains("SCENE1 ITEM=APPLE X="));assertTrue(grammar.contains("id ::= [1-2]"));
        assertTrue(grammar.contains("swap ::= \"1-2\" | \"2-1\""));assertFalse(grammar.contains("\"1-1\""));
        assertFalse(grammar.contains("HTML"));
        CoverScene.Attempt cold=CoverScene.proposeDiagnostic(REQUEST,()->true,(p,g)->CoverScene.ModelOutput.failure(CoverScene.Status.MODEL_NOT_RESIDENT));
        assertNull(cold.spec);assertEquals(CoverScene.Status.MODEL_NOT_RESIDENT,cold.status);
        CoverScene.Attempt bad=CoverScene.proposeDiagnostic(REQUEST,()->true,(p,g)->{
            assertTrue(g.contains("SCENE1 ITEM=MARBLE"));return CoverScene.ModelOutput.text("<p>HTML</p>");});
        assertNull(bad.spec);assertEquals(CoverScene.Status.INVALID_SCENE,bad.status);
        CoverScene.Attempt valid=CoverScene.proposeDiagnostic(REQUEST,()->true,(p,g)->CoverScene.ModelOutput.text(VALID));
        assertNotNull(valid.spec);assertEquals(CoverScene.Status.READY,valid.status);
    }
    @Test public void onlyParsedPublicValuesReachModelAndScopeIsRechecked(){
        AtomicInteger calls=new AtomicInteger();AtomicBoolean current=new AtomicBoolean(true);
        assertNull(CoverScene.propose(REQUEST+" y contraseña",current::get,p->{calls.incrementAndGet();return VALID;}));
        assertEquals(0,calls.get());
        assertNotNull(CoverScene.propose(REQUEST,current::get,p->{calls.incrementAndGet();
            assertFalse(p.contains(REQUEST));assertTrue(p.contains("MARBLE"));return VALID;}));
        assertEquals(1,calls.get());
        assertNull(CoverScene.propose(REQUEST,current::get,p->{current.set(false);return VALID;}));
        assertNull(CoverScene.propose(REQUEST,current::get,p->{fail("No model access after scope loss");return VALID;}));
    }
}
