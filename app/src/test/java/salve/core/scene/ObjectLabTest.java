package salve.core.scene;

import org.junit.Test;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

public class ObjectLabTest {
    private static final String BASIC="LAB1\nO BALL CIRCLE - BLUE 250 250 0 70 ON\nO BOX RECT - WHITE 600 250 0 80 ON";
    private static ObjectLab.Spec spec(String text){return ObjectLab.Spec.parse(text,Collections.emptyList());}
    private static ObjectLab.Engine engine(String text){return new ObjectLab.Engine(spec(text),()->true);}
    private static ObjectLab.Node node(ObjectLab.Engine e,String id){for(ObjectLab.Node n:e.snapshot())if(n.id.equals(id))return n;return null;}
    private static List<ObjectLab.Action> actions(String... commands){
        List<ObjectLab.Action> out=new ArrayList<>();for(String c:commands)out.add(ObjectLab.parseAction(c));return out;
    }
    @Test public void typedRoundTripAndPlanMovesAnyObject(){
        ObjectLab.Spec s=spec(BASIC);assertNotNull(s);assertEquals(BASIC,s.encode());
        ObjectLab.Engine e=new ObjectLab.Engine(s,()->true);
        ObjectLab.Receipt r=e.apply(0,actions("MOVE BALL 450 650","ROTATE BOX 45","SCALE BOX 130","CREATE STAR TRIANGLE - YELLOW 800 750 0 75 ON"));
        assertEquals(ObjectLab.Outcome.APPLIED,r.outcome);assertEquals(1,e.revision());assertEquals(450,node(e,"BALL").x);
        assertEquals(45,node(e,"BOX").rotation);assertEquals(130,node(e,"BOX").scale);assertNotNull(node(e,"STAR"));
        assertEquals(2,r.before.size());assertEquals(3,r.after.size());
        assertEquals(250,r.before.get(0).x);
        assertEquals(250,s.nodes().get(0).x);
    }
    @Test public void concurrentTouchAndCommandCannotOverwriteSameRevision() throws Exception {
        ObjectLab.Engine e=engine(BASIC);long revision=e.revision();
        java.util.concurrent.CountDownLatch start=new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.ExecutorService pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        try{
            java.util.concurrent.Future<ObjectLab.Receipt> user=pool.submit(()->{
                start.await();return e.touch(revision,ObjectLab.Gesture.DRAG,250,250,350,350);
            });
            java.util.concurrent.Future<ObjectLab.Receipt> model=pool.submit(()->{
                start.await();return e.applyModel(revision,actions("MOVE BALL 420 420"));
            });
            start.countDown();
            ObjectLab.Receipt u=user.get(5,java.util.concurrent.TimeUnit.SECONDS),m=model.get(5,java.util.concurrent.TimeUnit.SECONDS);
            assertEquals(1,e.revision());assertEquals(1,e.history().size());
            assertEquals(ObjectLab.Origin.USER_GESTURE,u.origin);assertEquals(ObjectLab.Origin.MODEL_COMMAND,m.origin);
            if(u.outcome==ObjectLab.Outcome.APPLIED){
                assertEquals(ObjectLab.Outcome.STALE,m.outcome);assertEquals(350,node(e,"BALL").x);
            }else{
                assertEquals(ObjectLab.Outcome.STALE,u.outcome);assertEquals(ObjectLab.Outcome.APPLIED,m.outcome);
                assertEquals(420,node(e,"BALL").x);
            }
            // Refresh/replan with the actual new revision rather than blindly retrying stale input.
            assertEquals(ObjectLab.Outcome.APPLIED,e.apply(e.revision(),actions("MOVE BOX 610 260")).outcome);
            assertEquals(2,e.revision());assertEquals(610,node(e,"BOX").x);
        }finally{pool.shutdownNow();}
    }

    @Test public void invalidBatchCannotPartlyMoveOrCreate(){
        ObjectLab.Engine e=engine(BASIC);
        assertEquals(ObjectLab.Outcome.INVALID,e.apply(0,actions("MOVE BALL 350 350","MOVE BOX 990 200")).outcome);
        assertEquals(250,node(e,"BALL").x);assertEquals(0,e.revision());assertEquals(0,e.history().size());
        assertEquals(ObjectLab.Outcome.INVALID,e.apply(0,actions("MOVE BALL 350 350","CREATE BALL TRIANGLE - YELLOW 500 800 0 80 ON")).outcome);
        assertEquals(250,node(e,"BALL").x);
        assertEquals(ObjectLab.Outcome.INVALID,e.apply(0,actions("SCALE BOX 0")).outcome);
        assertEquals(ObjectLab.Outcome.APPLIED,e.apply(0,actions("MOVE BALL 300 300")).outcome);
        assertEquals(ObjectLab.Outcome.STALE,e.apply(0,actions("MOVE BALL 350 350")).outcome);
        assertEquals(300,node(e,"BALL").x);
    }
    @Test public void hitTestRotationVisibilityTopmostAndDrag(){
        String s=BASIC+"\nO TOP TRIANGLE - RED 600 250 180 65 ON\nON TAP TOP MOVE BALL 700 700";
        ObjectLab.Engine e=engine(s);
        // Triangle rotated 180 has a flat side at top, and is topmost.
        ObjectLab.Receipt hit=e.touch(0,ObjectLab.Gesture.TAP,600,210,600,210);
        assertEquals(ObjectLab.Outcome.APPLIED,hit.outcome);assertEquals("TOP",hit.target);assertEquals(700,node(e,"BALL").x);
        assertEquals(ObjectLab.Outcome.APPLIED,e.apply(1,actions("HIDE TOP")).outcome);
        ObjectLab.Receipt drag=e.touch(2,ObjectLab.Gesture.DRAG,600,250,650,300);
        assertEquals("BOX",drag.target);assertEquals(650,node(e,"BOX").x);assertEquals(300,node(e,"BOX").y);
        assertEquals(ObjectLab.Outcome.MISS,e.touch(3,ObjectLab.Gesture.TAP,10,10,10,10).outcome);
        assertEquals(ObjectLab.Outcome.INVALID,e.touch(3,ObjectLab.Gesture.DRAG,650,300,1000,1000).outcome);
        assertEquals(3,e.revision());
    }
    @Test public void eventRulesDoNotRecursivelyTriggerAndRemovedIdsCannotRebind(){
        ObjectLab.Engine e=engine(BASIC+"\nON TAP BALL MOVE BOX 700 350\nON TAP BOX MOVE BALL 800 700");
        assertEquals(ObjectLab.Outcome.APPLIED,e.touch(0,ObjectLab.Gesture.TAP,250,250,250,250).outcome);
        assertEquals(700,node(e,"BOX").x);assertEquals(250,node(e,"BALL").x);
        assertEquals(ObjectLab.Outcome.APPLIED,e.apply(1,actions("REMOVE BOX")).outcome);
        assertEquals(ObjectLab.Outcome.INVALID,e.apply(2,actions("CREATE BOX RECT - BLUE 650 650 0 75 ON")).outcome);
        assertNull(node(e,"BOX"));
        assertEquals(ObjectLab.Outcome.INVALID,e.touch(2,ObjectLab.Gesture.TAP,250,250,250,250).outcome);
        assertEquals(2,e.revision());
    }
    @Test public void explicitAuthorizedSketchCopyNoPathsOrMutation(){
        float[] stroke={0,50,100,50};List<float[]> strokes=Collections.singletonList(stroke);
        assertNull(ObjectLab.Asset.importDrawing("DRAW",ObjectLab.AssetSource.USER_DRAWING,strokes,100,100,()->false));
        ObjectLab.Asset asset=ObjectLab.Asset.importDrawing("DRAW",ObjectLab.AssetSource.USER_DRAWING,strokes,100,100,()->true);
        assertNotNull(asset);stroke[0]=100;asset.paths().get(0)[0]=99;
        assertEquals(-1,asset.paths().get(0)[0],0);
        String raw="LAB1\nO LINE PATH DRAW WHITE 500 500 90 100 ON";
        assertNull(spec(raw));
        ObjectLab.Spec s=ObjectLab.Spec.parse(raw,Collections.singletonList(asset));assertEquals(raw,s.encode());
        ObjectLab.Engine e=new ObjectLab.Engine(s,()->true);
        assertEquals(ObjectLab.Outcome.MISS,e.touch(0,ObjectLab.Gesture.TAP,530,530,530,530).outcome);
        assertEquals(ObjectLab.Outcome.APPLIED,e.touch(0,ObjectLab.Gesture.TAP,500,550,500,550).outcome);
        assertEquals(ObjectLab.Outcome.APPLIED,e.apply(1,actions("MOVE LINE 600 600","ROTATE LINE 0")).outcome);
        assertEquals(100,stroke[0],0);assertEquals(-1,asset.paths().get(0)[0],0);
        assertNull(ObjectLab.Asset.importDrawing("../private",ObjectLab.AssetSource.MODEL_DRAWING,strokes,100,100,()->true));
        assertNull(ObjectLab.Asset.importDrawing("BAD",ObjectLab.AssetSource.MODEL_DRAWING,Collections.singletonList(new float[]{0,0,Float.NaN,4}),100,100,()->true));
    }
    @Test public void maliciousOrOversizedSchemaCannotParse(){
        assertNull(spec(BASIC+"\n<script>"));
        assertNull(spec(BASIC.replace("BALL CIRCLE","https://example.com CIRCLE")));
        assertNull(spec(BASIC.replace("BOX RECT","BALL RECT")));
        assertNull(spec(BASIC.replace("600 250","990 250")));
        assertNull(spec(BASIC.replace(" ON"," null")));
        assertNull(spec(BASIC.replace("BLUE","../../x")));
        assertNull(ObjectLab.parseAction("MOVE BALL 500 500; fetch(url)"));
        StringBuilder many=new StringBuilder("LAB1");for(int i=0;i<13;i++)many.append("\nO A").append(i).append(" CIRCLE - BLUE 500 500 0 20 ON");
        assertNull(spec(many.toString()));
    }
    @Test public void eventAndUniqueIdStorageBounded(){
        ObjectLab.Engine e=engine(BASIC);
        for(int i=0;i<100;i++)assertEquals(ObjectLab.Outcome.APPLIED,e.apply(i,actions("MOVE BALL "+(250+i%20)+" 250")).outcome);
        assertEquals(32,e.history().size());
        for(int i=0;i<ObjectLab.MAX_IDS-2;i++){
            assertEquals(ObjectLab.Outcome.APPLIED,e.apply(e.revision(),actions("CREATE X"+i+" CIRCLE - RED 500 500 0 20 ON","REMOVE X"+i)).outcome);
        }
        assertEquals(ObjectLab.Outcome.INVALID,e.apply(e.revision(),actions("CREATE Z CIRCLE - BLUE 500 500 0 20 ON")).outcome);
        assertEquals(2,e.snapshot().size());assertEquals(32,e.history().size());
    }
    @Test public void scopeLossBeforeCommitWipesDerivedSessionAndCannotResume(){
        AtomicBoolean auth=new AtomicBoolean(true);
        AtomicInteger checks=new AtomicInteger();
        ObjectLab.Engine e=new ObjectLab.Engine(spec(BASIC),()->auth.get()&&checks.incrementAndGet()<3);
        assertEquals(ObjectLab.Outcome.DENIED,e.apply(0,actions("MOVE BALL 400 400")).outcome);
        auth.set(true);assertEquals(ObjectLab.Outcome.CLOSED,e.apply(0,actions("MOVE BALL 400 400")).outcome);
        assertTrue(e.snapshot().isEmpty());assertTrue(e.history().isEmpty());
    }
}
