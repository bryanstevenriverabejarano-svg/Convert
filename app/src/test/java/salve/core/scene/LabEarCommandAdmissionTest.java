package salve.core.scene;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import salve.core.voice.AudioProjectorPolicy;
import salve.core.voice.EarMode;
import salve.core.voice.SpeechPresenceGate;
import salve.devices.AudioClipRecorder;
import static org.junit.Assert.*;

/** Synthetic PCM presence + supplied recognized text; no microphone, ASR accuracy or human voice claim. */
public class LabEarCommandAdmissionTest {
    private static final String BASIC="LAB1\nO BALL CIRCLE - BLUE 250 250 0 70 ON\nO BOX RECT - WHITE 600 250 0 80 ON";
    private static final String RECEIPT="NPU Hexagon; "+AudioProjectorPolicy.BF16_RECEIPT+"; proyector ";
    private static ObjectLab.Engine engine(String spec){
        return new ObjectLab.Engine(ObjectLab.Spec.parse(spec,Collections.emptyList()),()->true);
    }
    private static SpeechPresenceGate.Result presence(float score){
        short[] pcm=new short[2048];Arrays.fill(pcm,(short)500);
        return SpeechPresenceGate.evaluate(AudioClipRecorder.wav(pcm,pcm.length,16000),
            ()->new SpeechPresenceGate.Scorer(){public float score(float[] f){return score;}public void close(){}},()->false);
    }
    private static EarMode.Heard heard(String words,String receipt,float score){
        return EarMode.parseHeard("TEXTO: "+words+"\nTONO: natural").withReceipt(receipt).withSpeechPresence(presence(score));
    }
    @Test public void speechReceiptOffersOneConfirmationNotAutomaticAction(){
        ObjectLab.Engine e=engine(BASIC);
        LabEarCommandAdmission.Proposal p=LabEarCommandAdmission.propose(heard("¿Podrías girar el círculo?",RECEIPT+"OpenCL Adreno",.8f),e.state(),null);
        assertNotNull(p);assertTrue(p.confirmable());assertEquals("BALL",p.targetId());assertEquals(0,p.capturedRevision());
        assertTrue(p.backend.contains("Hexagon"));assertEquals(0,e.revision());assertTrue(e.history().isEmpty());
        ObjectLabActionModel.Preparation ready=p.confirm(e.state(),()->true);
        assertNotNull(ready.prepared);assertFalse(p.confirmable());assertNull(p.confirm(e.state(),()->true));
        assertEquals(0,e.revision()); // hearing/confirmation alone does not move an object
        ObjectLabActionModel.Proposal action=ObjectLabActionModel.propose(ready.prepared,()->true,(prompt,grammar)->CoverScene.ModelOutput.text("ACT1 ROTATE BALL 45"));
        assertNotNull(action.action);assertEquals(ObjectLab.Outcome.APPLIED,e.applyModel(ready.prepared.revision,Collections.singletonList(action.action)).outcome);
        assertEquals(1,e.revision());
    }
    @Test public void noSpeechUncertainReceiptAndNoncommandsNeverEnterLabOrChat(){
        ObjectLab.Engine e=engine(BASIC);
        assertNull(LabEarCommandAdmission.propose(heard("gira el círculo",RECEIPT+"CPU",.01f),e.state(),null));
        assertNull(LabEarCommandAdmission.propose(heard("[inaudible]",RECEIPT+"CPU",.8f),e.state(),null));
        assertNull(LabEarCommandAdmission.propose(EarMode.parseHeard("TEXTO: gira").withReceipt(RECEIPT+"CPU"),e.state(),null));
        assertNull(LabEarCommandAdmission.propose(heard("gira","NPU Hexagon",.8f),e.state(),null));
        assertNull(LabEarCommandAdmission.propose(heard("gira",RECEIPT+"GPU desconocida",.8f),e.state(),null));
        assertNull(LabEarCommandAdmission.propose(heard("qué tiempo hace",RECEIPT+"CPU",.8f),e.state(),null));
        assertNull(LabEarCommandAdmission.propose(heard("mueve el círculo y busca mis recuerdos",RECEIPT+"CPU",.8f),e.state(),null));
        assertEquals(0,e.revision());
    }
    @Test public void ambiguousSpeechClarifiesRatherThanGuessing(){
        ObjectLab.Engine e=engine(BASIC+"\nO BALL2 CIRCLE - RED 500 700 0 70 ON");
        LabEarCommandAdmission.Proposal p=LabEarCommandAdmission.propose(heard("mueve el círculo",RECEIPT+"CPU",.8f),e.state(),null);
        assertNotNull(p);assertEquals(ObjectLabActionModel.Admission.AMBIGUOUS,p.admission);assertFalse(p.confirmable());assertNull(p.confirm(e.state(),()->true));
        p=LabEarCommandAdmission.propose(heard("quiero que muevas el círculo",RECEIPT+"CPU",.8f),e.state(),"BALL2");
        assertTrue(p.confirmable());assertEquals("BALL2",p.targetId());
    }
    @Test public void fingerGestureDuringCaptureRepreparesSameTargetWithoutOverwriting(){
        ObjectLab.Engine e=engine(BASIC);ObjectLab.Snapshot captured=e.state();
        assertEquals(ObjectLab.Outcome.APPLIED,e.touch(0,ObjectLab.Gesture.DRAG,250,250,350,350).outcome);
        LabEarCommandAdmission.Proposal p=LabEarCommandAdmission.propose(heard("mueve el círculo a la derecha",RECEIPT+"CPU",.8f),captured,null);
        assertEquals(0,p.capturedRevision());
        ObjectLabActionModel.Preparation fresh=p.confirm(e.state(),()->true);
        assertEquals(1,fresh.prepared.revision);assertEquals("BALL",fresh.prepared.targetId);
        ObjectLabActionModel.Proposal action=ObjectLabActionModel.propose(fresh.prepared,()->true,(prompt,grammar)->CoverScene.ModelOutput.text("ACT1 MOVE BALL 500 350"));
        assertEquals(ObjectLab.Outcome.APPLIED,e.applyModel(fresh.prepared.revision,Collections.singletonList(action.action)).outcome);
        assertEquals(2,e.revision());assertEquals(350,e.snapshot().get(0).y);assertEquals(500,e.snapshot().get(0).x);
    }
    @Test public void cancellationRevokedPermissionAndClosedSceneAreOneShot(){
        ObjectLab.Engine e=engine(BASIC);EarMode.Heard h=heard("gíralo",RECEIPT+"CPU",.8f);
        LabEarCommandAdmission.Proposal discarded=LabEarCommandAdmission.propose(h,e.state(),"BOX");
        discarded.discard();assertNull(discarded.confirm(e.state(),()->true));
        LabEarCommandAdmission.Proposal revoked=LabEarCommandAdmission.propose(h,e.state(),"BOX");
        assertNull(revoked.confirm(e.state(),()->false));assertNull(revoked.confirm(e.state(),()->true));
        LabEarCommandAdmission.Proposal closed=LabEarCommandAdmission.propose(h,e.state(),"BOX");
        e.close();assertEquals(ObjectLabActionModel.Admission.CLOSED,closed.confirm(e.state(),()->true).status);
        assertNull(LabEarCommandAdmission.propose(h,e.state(),"BOX"));assertEquals(0,e.revision());
    }
    @Test public void removedExactTargetDoesNotRetargetAnotherFigure(){
        ObjectLab.Engine e=engine(BASIC);
        LabEarCommandAdmission.Proposal p=LabEarCommandAdmission.propose(heard("gira el círculo",RECEIPT+"CPU",.8f),e.state(),null);
        assertEquals(ObjectLab.Outcome.APPLIED,e.apply(0,Collections.singletonList(ObjectLab.Action.simple(ObjectLab.Op.REMOVE,"BALL"))).outcome);
        assertEquals(ObjectLabActionModel.Admission.NOT_FOUND,p.confirm(e.state(),()->true).status);
        assertEquals(1,e.revision());
    }
}
