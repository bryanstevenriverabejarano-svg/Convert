package salve.avatar;
import java.util.EnumSet;
import org.junit.Test;
import static org.junit.Assert.*;
import static salve.avatar.AvatarGrowthTimeline.*;
public class AvatarGrowthTimelineTest {
    private static final long START=1700000000000L;
    @Test public void onsetAndBoundaries(){
        assertEquals(Stage.INFANT, chronological(START,START));
        assertEquals(Stage.INFANT, chronological(START,START+12*HOUR-1));
        assertEquals(Stage.CHILD, chronological(START,START+12*HOUR));
        assertEquals(Stage.CHILD, chronological(START,START+7*DAY-1));
        assertEquals(Stage.TEEN, chronological(START,START+7*DAY));
        assertEquals(Stage.TEEN, chronological(START,START+30*DAY-1));
        assertEquals(Stage.ADULT, chronological(START,START+30*DAY));
        assertEquals(Stage.ADULT, chronological(START,START+93*DAY));
        assertEquals(Stage.ADULT, chronological(START,START+120*DAY-1));
        assertEquals(Stage.MATURE_ADULT, chronological(START,START+120*DAY));
    }
    @Test public void unknownOrFutureBirthDoesNotInventAge(){
        assertNull(chronological(0,START));
        assertNull(chronological(START,START-1));
        assertEquals(Stage.ADULT,liveStage(0,START,Stage.ADULT));
    }
    @Test public void noRegressionAfterClockChange(){
        assertEquals(Stage.ADULT,liveStage(START,START+DAY,Stage.ADULT));
        assertEquals(Stage.TEEN,liveStage(START,START+8*DAY,Stage.CHILD));
    }
    @Test public void noSwitchWithMissingWakeAnimation(){
        EnumSet<Scene> ready=EnumSet.allOf(Scene.class);
        ready.remove(Scene.WAKE);
        assertFalse(complete(ready));
        assertEquals(Stage.ADULT,selectLive(Stage.CHILD,Stage.ADULT,ready));
    }
    @Test public void missingSleepAlsoBlocksSwitch(){
        EnumSet<Scene> ready=EnumSet.allOf(Scene.class);ready.remove(Scene.SLEEP);
        assertFalse(complete(ready));
        assertEquals(Stage.TEEN,selectLive(Stage.ADULT,Stage.TEEN,ready));
    }
    @Test public void approvedCompleteStageOnly(){
        assertEquals(Stage.ADULT,selectLive(Stage.ADULT,Stage.TEEN,EnumSet.allOf(Scene.class)));
        assertEquals(Stage.CHILD, historicalPreview(Stage.CHILD,EnumSet.allOf(Scene.class),Stage.ADULT));
        assertEquals(Stage.ADULT,liveStage(START,START+93*DAY,Stage.ADULT));
        assertEquals(Stage.ADULT,historicalPreview(Stage.CHILD,EnumSet.noneOf(Scene.class),Stage.ADULT));
    }
}
