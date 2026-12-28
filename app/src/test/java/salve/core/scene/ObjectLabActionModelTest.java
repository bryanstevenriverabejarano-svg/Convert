package salve.core.scene;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

public class ObjectLabActionModelTest {
    private static final String BASIC="LAB1\nO BALL CIRCLE - BLUE 250 250 0 70 ON\nO BOX RECT - WHITE 600 250 0 80 ON";
    private static ObjectLab.Engine engine(String spec){
        return new ObjectLab.Engine(ObjectLab.Spec.parse(spec,Collections.emptyList()),()->true);
    }
    private static ObjectLab.Node node(ObjectLab.Engine engine,String id){
        for(ObjectLab.Node node:engine.snapshot())if(node.id.equals(id))return node;return null;
    }
    private static ObjectLabActionModel.Prepared prepare(ObjectLab.Engine engine,String text,String last){
        ObjectLabActionModel.Preparation p=ObjectLabActionModel.prepare(text,engine.state(),last);
        assertEquals(ObjectLabActionModel.Admission.READY,p.status);return p.prepared;
    }
    private static ObjectLabActionModel.Proposal propose(ObjectLabActionModel.Prepared prepared,String raw){
        return ObjectLabActionModel.propose(prepared,()->true,(p,g)->CoverScene.ModelOutput.text(raw));
    }
    @Test public void naturalSelectionClarifiesAmbiguousAndHonorsExplicitAngle(){
        ObjectLab.Engine engine=engine(BASIC);
        assertTrue(ObjectLabActionModel.requested("Salve, gira por favor."));
        assertEquals(ObjectLabActionModel.Admission.AMBIGUOUS,ObjectLabActionModel.prepare("gira",engine.state(),null).status);
        ObjectLabActionModel.Prepared selected=prepare(engine,"gira", "BOX");assertEquals("BOX",selected.targetId);
        ObjectLabActionModel.Prepared circle=prepare(engine,"Salve, gira el círculo 45 grados.",null);
        assertEquals("BALL",circle.targetId);assertTrue(circle.grammar().contains("first ::= \"45\""));
        assertNull(propose(circle,"ACT1 ROTATE BOX 45").action);assertNull(propose(circle,"ACT1 ROTATE BALL 90").action);
        ObjectLabActionModel.Proposal proposal=propose(circle,"ACT1 ROTATE BALL 45");
        ObjectLab.Receipt receipt=engine.applyModel(circle.revision,Collections.singletonList(proposal.action));
        assertEquals(ObjectLab.Outcome.APPLIED,receipt.outcome);assertEquals(ObjectLab.Origin.MODEL_COMMAND,receipt.origin);
        assertEquals(ObjectLab.Origin.MODEL_COMMAND,receipt.effects.get(0).origin);assertEquals(45,node(engine,"BALL").rotation);
    }
    @Test public void naturalDirectionAndNoOpAreValidatedNotInvented(){
        ObjectLab.Engine engine=engine(BASIC);
        ObjectLabActionModel.Prepared right=prepare(engine,"mueve el círculo a la derecha",null);
        assertNull(propose(right,"ACT1 MOVE BALL 200 250").action);
        assertNull(propose(right,"ACT1 MOVE BALL 400 300").action);
        assertNull(propose(right,"ACT1 MOVE BALL 250 250").action);
        ObjectLabActionModel.Proposal good=propose(right,"ACT1 MOVE BALL 400 250");
        assertNotNull(good.action);
        assertEquals(ObjectLab.Outcome.APPLIED,engine.applyModel(right.revision,Collections.singletonList(good.action)).outcome);
        assertEquals(400,node(engine,"BALL").x);
        ObjectLabActionModel.Prepared grow=prepare(engine,"agranda el círculo",null);
        assertNull(propose(grow,"ACT1 SCALE BALL 40").action);
        assertNotNull(propose(grow,"ACT1 SCALE BALL 100").action);
    }
    @Test public void multipleMatchingObjectsRequireSelectionNotGuessing(){
        ObjectLab.Engine engine=engine(BASIC+"\nO BALL2 CIRCLE - RED 500 700 0 70 ON");
        assertEquals(ObjectLabActionModel.Admission.AMBIGUOUS,ObjectLabActionModel.prepare("mueve el círculo",engine.state(),null).status);
        assertEquals(ObjectLabActionModel.Admission.AMBIGUOUS,ObjectLabActionModel.prepare("mueve el círculo",engine.state(),"BOX").status);
        assertEquals("BALL2",prepare(engine,"mueve el círculo","BALL2").targetId);
        assertEquals(ObjectLabActionModel.Admission.NOT_FOUND,ObjectLabActionModel.prepare("mueve el triángulo",engine.state(),null).status);
        assertEquals(ObjectLabActionModel.Admission.BAD_REQUEST,ObjectLabActionModel.prepare("mueve el círculo y busca mis recuerdos",engine.state(),null).status);
    }
    @Test public void userDragDuringModelPlanMakesStaleReceiptAndReplansSameTarget(){
        ObjectLab.Engine engine=engine(BASIC);
        ObjectLabActionModel.Prepared before=prepare(engine,"mueve el círculo a la derecha",null);
        ObjectLabActionModel.Proposal stale=propose(before,"ACT1 MOVE BALL 400 250");
        ObjectLab.Receipt drag=engine.touch(0,ObjectLab.Gesture.DRAG,250,250,350,350);
        assertEquals(ObjectLab.Origin.USER_GESTURE,drag.origin);assertEquals(ObjectLab.Origin.USER_GESTURE,drag.effects.get(0).origin);
        assertEquals(ObjectLab.Outcome.STALE,engine.applyModel(before.revision,Collections.singletonList(stale.action)).outcome);
        assertEquals(350,node(engine,"BALL").x);assertEquals(350,node(engine,"BALL").y);
        ObjectLabActionModel.Preparation retry=ObjectLabActionModel.reprepare(before,engine.state());
        assertEquals("BALL",retry.prepared.targetId);assertEquals(1,retry.prepared.revision);
        ObjectLabActionModel.Proposal adjusted=propose(retry.prepared,"ACT1 MOVE BALL 500 350");
        assertEquals(ObjectLab.Outcome.APPLIED,engine.applyModel(retry.prepared.revision,Collections.singletonList(adjusted.action)).outcome);
        assertEquals(500,node(engine,"BALL").x);assertEquals(2,engine.history().size());
    }
    @Test public void ruleEffectIsNotNewModelDecisionAndModelOpsStayLimited(){
        ObjectLab.Engine engine=engine(BASIC+"\nON TAP BALL MOVE BOX 700 350");
        ObjectLab.Receipt tap=engine.touch(0,ObjectLab.Gesture.TAP,250,250,250,250);
        assertEquals(ObjectLab.Origin.USER_GESTURE,tap.origin);assertEquals(ObjectLab.Origin.RULE,tap.effects.get(0).origin);
        assertEquals("BOX",tap.effects.get(0).id);assertEquals(700,node(engine,"BOX").x);
        assertEquals(ObjectLab.Outcome.INVALID,engine.applyModel(1,Collections.singletonList(ObjectLab.Action.simple(ObjectLab.Op.REMOVE,"BOX"))).outcome);
        assertEquals(1,engine.revision());assertNotNull(node(engine,"BOX"));
        assertEquals(ObjectLab.Origin.USER_COMMAND,engine.apply(1,Collections.singletonList(ObjectLab.Action.move("BOX",650,350))).origin);
    }
    @Test public void importedAssetStrokesAndRawUserTextAreNeverSentToModel(){
        ObjectLab.Asset asset=ObjectLab.Asset.importDrawing("PRIVATE_ASSET",ObjectLab.AssetSource.USER_DRAWING,
                Collections.singletonList(new float[]{0,50,100,50}),100,100,()->true);
        ObjectLab.Spec spec=new ObjectLab.Spec(Collections.singletonList(new ObjectLab.Node("DIBUJO",ObjectLab.Shape.PATH,
                asset.id,ObjectLab.Color.WHITE,500,500,0,100,true)),Collections.singletonList(asset),Collections.emptyList());
        ObjectLab.Engine engine=new ObjectLab.Engine(spec,()->true);
        ObjectLabActionModel.Prepared prepared=prepare(engine,"gira el dibujo",null);
        AtomicInteger calls=new AtomicInteger();
        ObjectLabActionModel.Proposal p=ObjectLabActionModel.propose(prepared,()->true,(prompt,grammar)->{
            calls.incrementAndGet();assertFalse(prompt.contains("PRIVATE_ASSET"));assertFalse(prompt.contains("gira el dibujo"));
            assertTrue(prompt.contains("DIBUJO PATH X=500 Y=500"));
            return CoverScene.ModelOutput.text("ACT1 ROTATE DIBUJO 45");
        });
        assertNotNull(p.action);assertEquals(1,calls.get());
        assertEquals(ObjectLab.Outcome.APPLIED,engine.applyModel(prepared.revision,Collections.singletonList(p.action)).outcome);
        AtomicBoolean current=new AtomicBoolean(true);
        assertEquals(CoverScene.Status.CANCELLED,ObjectLabActionModel.propose(prepared,current::get,(prompt,grammar)->{
            current.set(false);return CoverScene.ModelOutput.text("ACT1 ROTATE DIBUJO 45");}).status);
    }
    @Test public void lockTargetCannotRebindOrRetargetAfterRemoval(){
        ObjectLab.Engine engine=engine(BASIC);
        ObjectLabActionModel.Prepared plan=prepare(engine,"mueve el círculo",null);
        assertEquals(ObjectLab.Outcome.APPLIED,engine.apply(0,Collections.singletonList(ObjectLab.Action.simple(ObjectLab.Op.REMOVE,"BALL"))).outcome);
        assertEquals(ObjectLabActionModel.Admission.NOT_FOUND,ObjectLabActionModel.reprepare(plan,engine.state()).status);
    }
}
