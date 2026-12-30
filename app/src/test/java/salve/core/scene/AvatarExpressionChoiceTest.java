package salve.core.scene;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import salve.avatar.AvatarGrowthTimeline.Stage;
import salve.avatar.AvatarStageMotionCatalog.Cue;
import static org.junit.Assert.*;

public class AvatarExpressionChoiceTest {
    @Test public void actualModelSelectionIsNeverSubstituted(){
        for(Stage s:Stage.values()){
            var curious=AvatarExpressionChoice.propose(s,()->true,(p,g)->{
                assertTrue(p.contains(s.name()));assertTrue(g.contains("curious"));assertTrue(g.contains("determined"));
                return CoverScene.ModelOutput.text("{\"expression\":\"curious\"}");});
            assertEquals(CoverScene.Status.READY,curious.status);assertEquals(s,curious.stage);assertEquals(Cue.CURIOUS,curious.cue);
            var frown=AvatarExpressionChoice.propose(s,()->true,(p,g)->CoverScene.ModelOutput.text("{\"expression\":\"determined\"}"));
            assertEquals(Cue.ANGRY,frown.cue);
            var none=AvatarExpressionChoice.propose(s,()->true,(p,g)->CoverScene.ModelOutput.text("{\"expression\":\"none\"}"));
            assertEquals(CoverScene.Status.READY,none.status);assertNull(none.cue);
        }
    }
    @Test public void malformedOutputNeverControlsAnotherStageOrTool(){
        for(String raw:new String[]{"curious","{\"expression\":\"wake\"}","{\"expression\":\"curious\",\"stage\":\"INFANT\"}","{\"expression\":\"curious\",\"expression\":\"none\"}","{\"expression\":\"curious\"} and then", "{\"expression\":\"../path\"}"}){
            var v=AvatarExpressionChoice.propose(Stage.ADULT,()->true,(p,g)->CoverScene.ModelOutput.text(raw));
            assertEquals(CoverScene.Status.INVALID_SCENE,v.status);assertNull(v.cue);assertNull(v.stage);
        }
    }
    @Test public void foregroundCancellationAndModelFailureNeverPlay(){
        AtomicInteger calls=new AtomicInteger();AtomicBoolean current=new AtomicBoolean(false);
        assertEquals(CoverScene.Status.CANCELLED,AvatarExpressionChoice.propose(Stage.TEEN,current::get,(p,g)->{calls.incrementAndGet();return null;}).status);
        assertEquals(0,calls.get());current.set(true);
        var late=AvatarExpressionChoice.propose(Stage.TEEN,current::get,(p,g)->{current.set(false);return CoverScene.ModelOutput.text("{\"expression\":\"determined\"}");});
        assertEquals(CoverScene.Status.CANCELLED,late.status);assertNull(late.cue);
        var unavailable=AvatarExpressionChoice.propose(Stage.INFANT,()->true,(p,g)->CoverScene.ModelOutput.failure(CoverScene.Status.MODEL_NOT_RESIDENT));
        assertEquals(CoverScene.Status.MODEL_NOT_RESIDENT,unavailable.status);assertNull(unavailable.cue);
    }

    @Test public void situationDoesNotDictateTheChoice(){
        for(Stage s:Stage.values())for(AvatarExpressionChoice.Situation scene:AvatarExpressionChoice.Situation.values()){
            var warm=AvatarExpressionChoice.propose(s,scene,()->true,(p,g)->{
                assertTrue(p.contains(scene.description));assertTrue(p.contains("No hay correspondencia obligatoria"));
                assertTrue(g.contains("warm"));return CoverScene.ModelOutput.text("{\"expression\":\"warm\"}");});
            assertEquals(CoverScene.Status.READY,warm.status);assertEquals(Cue.WARM,warm.cue);assertEquals(s,warm.stage);
            var none=AvatarExpressionChoice.propose(s,scene,()->true,(p,g)->CoverScene.ModelOutput.text("{\"expression\":\"none\"}"));
            assertEquals(CoverScene.Status.READY,none.status);assertNull(none.cue);
        }
    }
    @Test public void invalidSituationAndInjectedChoiceAreRejected(){
        assertEquals(CoverScene.Status.BAD_REQUEST,AvatarExpressionChoice.propose(Stage.ADULT,null,()->true,(p,g)->null).status);
        var invalid=AvatarExpressionChoice.propose(Stage.ADULT,AvatarExpressionChoice.Situation.SUCCESS,()->true,(p,g)->CoverScene.ModelOutput.text("{\"expression\":\"warm\",\"situation\":\"OBSTACLE\"}"));
        assertEquals(CoverScene.Status.INVALID_SCENE,invalid.status);assertNull(invalid.cue);
    }
}