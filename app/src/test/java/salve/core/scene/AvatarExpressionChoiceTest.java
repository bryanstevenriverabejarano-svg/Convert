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
}
