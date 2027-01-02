package salve.avatar;

import org.junit.Test;
import java.util.HashSet;
import java.util.List;
import static org.junit.Assert.*;
import static salve.avatar.AvatarGrowthTimeline.Stage;
import static salve.avatar.AvatarSleepPreviewSequence.Frame;

public class AvatarSleepPreviewSequenceTest {
    @Test public void allStagesKeepIndependentFramesAndCorrectCounts(){
        HashSet<String> assets=new HashSet<>();
        for(Stage stage:Stage.values()){
            List<Frame> wake=AvatarSleepPreviewSequence.frames(stage,true);
            assertEquals(stage==Stage.ADULT?11:6,wake.size());
            String key=stage==Stage.MATURE_ADULT?"mature":stage.name().toLowerCase(java.util.Locale.ROOT);
            for(Frame f:wake){assertTrue(stage==Stage.ADULT&&f.asset.equals(AvatarAdultTurnaround.FRONT)||f.asset.startsWith("avatar/growth/sleep-preview/"+key+"_"));assertTrue(assets.add(f.asset));assertTrue(f.millis>=100);assertTrue(f.scale>0&&f.scale<=1);}
        }
        assertEquals(35,assets.size());
    }
    @Test public void sleepReversesSameFramesWithTwentyPercentLongerTiming(){
        for(Stage stage:Stage.values()){
            List<Frame> wake=AvatarSleepPreviewSequence.frames(stage,true), sleep=AvatarSleepPreviewSequence.frames(stage,false);
            assertEquals(wake.size()+(stage==Stage.ADULT?1:0),sleep.size());
            for(int i=0;i<wake.size();i++){
                Frame from=wake.get(wake.size()-1-i), to=sleep.get(i);
                assertEquals(from.asset,to.asset);assertEquals(from.millis*6/5,to.millis);assertEquals(from.scale,to.scale,0f);
            }
        }
    }
    @Test public void adultKeepsExactOriginalDurationAndProtectedSleepingEndpoint(){
        List<Frame> wake=AvatarSleepPreviewSequence.frames(Stage.ADULT,true),sleep=AvatarSleepPreviewSequence.frames(Stage.ADULT,false);
        int[] expected={1600,1000,700,1000,1000,900,800,1400,140,140,140};
        for(int i=0;i<expected.length;i++)assertEquals(expected[i],wake.get(i).millis);
        assertEquals("avatar/growth/sleep-preview/adult_asleep.png",sleep.get(sleep.size()-1).asset);
        assertEquals(800,sleep.get(sleep.size()-1).millis);
        assertEquals(AvatarSleepPreviewSequence.ADULT_REFERENCE,wake.get(10).asset);
        assertEquals(AvatarAdultTurnaround.FRONT,AvatarGrowthCatalog.find(Stage.ADULT).asset);
        assertEquals(AvatarSleepPreviewSequence.ADULT_REFERENCE,AvatarGrowthCatalog.find(Stage.ADULT).asset);
    }
    @Test public void distinctMatureMechaRetainsItsOwnSleepEndpoint(){
        List<Frame> sleep=AvatarSleepPreviewSequence.frames(Stage.MATURE_ADULT,false);
        assertEquals("avatar/growth/sleep-preview/mature_00.webp",sleep.get(sleep.size()-1).asset);
        assertEquals("avatar/growth/mature.webp",AvatarGrowthCatalog.find(Stage.MATURE_ADULT).asset);
    }
    @Test public void incompleteStageNeverInventsReplacement(){
        assertTrue(AvatarSleepPreviewSequence.frames(null,true).isEmpty());
        assertTrue(AvatarSleepPreviewSequence.frames(null,false).isEmpty());
        assertEquals(Stage.ADULT,AvatarGrowthTimeline.selectLive(Stage.MATURE_ADULT,Stage.ADULT,java.util.EnumSet.of(AvatarGrowthTimeline.Scene.SLEEP,AvatarGrowthTimeline.Scene.WAKE)));
    }
    @Test(expected=UnsupportedOperationException.class) public void framesAreImmutable(){
        AvatarSleepPreviewSequence.frames(Stage.ADULT,true).clear();
    }
}
