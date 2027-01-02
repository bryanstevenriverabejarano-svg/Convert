package salve.avatar;
import java.util.HashSet;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;
public class WakeRepairFramesTest {
    @Test public void allSevenWakeIndicesMapToThreeRetainedAndFourIndividualSharedAssets(){
        HashSet<String> sheets=new HashSet<>(Arrays.asList("wake","wake_repair_2","wake_repair_3","wake_repair_4","wake_repair_5"));
        for(int i=0;i<7;i++){
            RealisticSpriteAnimation.Frame f=SleepWakeAnimation.frame("wake",i), resolved=WakeRepairFrames.resolve(f,sheets);
            assertEquals(f.heightScale,resolved.heightScale,0f);
            if(i>=2&&i<=5){
                assertEquals("wake_repair_"+i,resolved.sheet);assertEquals(0,resolved.index);
                assertEquals("avatar/growth/sleep-preview/adult_0"+(i+1)+".png",WakeRepairFrames.asset(i));
                assertEquals(WakeRepairFrames.asset(i),AvatarSleepPreviewSequence.frames(AvatarGrowthTimeline.Stage.ADULT,true).get(i+1).asset);
                assertEquals(i,WakeRepairFrames.logicalIndexForAsset(WakeRepairFrames.asset(i)));
                assertTrue(WakeRepairFrames.referenceHeight(i)>1300&&WakeRepairFrames.referenceHeight(i)<1536);
                assertTrue(WakeRepairFrames.bottomOffsetFraction(i)>0&&WakeRepairFrames.bottomOffsetFraction(i)<.1f);
            }else {assertEquals("wake",resolved.sheet);assertEquals(i==6?2:i,resolved.index);}
        }
    }
    @Test public void missingRepairNeverIndexesRemovedAtlasCellsOrAffectsOtherSheets(){
        HashSet<String> onlyLegacy=new HashSet<>(Arrays.asList("wake"));
        for(int i=0;i<7;i++){RealisticSpriteAnimation.Frame f=WakeRepairFrames.resolve(SleepWakeAnimation.frame("wake",i),onlyLegacy);assertEquals("wake",f.sheet);assertTrue(f.index>=0&&f.index<3);}
        RealisticSpriteAnimation.Frame base=SleepWakeAnimation.frame("base",0);
        assertSame(base,WakeRepairFrames.resolve(base,onlyLegacy));
        RealisticSpriteAnimation.Frame old=SleepWakeAnimation.frame("wake",5);
        assertSame(old,WakeRepairFrames.resolve(old,new HashSet<>()));
    }
    @Test public void originalElevenStepTimingAndTerminalCurrentFrontRemainUnchanged(){
        assertEquals(11,SleepWakeAnimation.WAKE_TIMES.length);
        assertArrayEquals(new float[]{1.6f,1f,.7f,1f,1f,.9f,.8f,1.4f,.14f,.14f,.14f},SleepWakeAnimation.WAKE_TIMES,0f);
        assertEquals("base",SleepWakeAnimation.wake(SleepWakeAnimation.wakeLength()-.02f).sheet);
        assertEquals(AvatarAdultTurnaround.FRONT,AvatarSleepPreviewSequence.frames(AvatarGrowthTimeline.Stage.ADULT,true).get(10).asset);
        assertEquals(AvatarAdultTurnaround.FRONT,AvatarSleepPreviewSequence.frames(AvatarGrowthTimeline.Stage.ADULT,false).get(0).asset);
    }
}
