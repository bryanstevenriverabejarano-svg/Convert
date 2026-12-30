package salve.avatar;
import org.junit.Test;
import static org.junit.Assert.*;
import static salve.avatar.AvatarGrowthTimeline.Stage;
import static salve.avatar.AvatarStageMotionCatalog.Cue;

public class AvatarExpressionSequenceTest {
    @Test public void reviewedAdultClipsHaveEightFramesAndExactTiming(){
        for(Cue c:new Cue[]{Cue.CURIOUS,Cue.ANGRY}){
            var clip=AvatarExpressionSequence.find(Stage.ADULT,c);
            assertEquals(8,clip.count());assertEquals(2180,clip.durationMillis());
            int area=0;for(int i=0;i<clip.count();i++){
                assertTrue(clip.frameMillis(i)>=100);
                int[] b=clip.bounds(i,1200,600);
                assertTrue(b[0]>=0&&b[1]>=0&&b[2]<=1200&&b[3]<=600);
                area+=(b[2]-b[0])*(b[3]-b[1]);
            }
            assertEquals(1200*600,area);
        }
    }
    @Test public void noCrossAgeOrReplacementOfOriginalWake(){
        for(Stage s:Stage.values()){
            assertNull(AvatarExpressionSequence.find(s,Cue.WAKE));
            assertNull(AvatarExpressionSequence.find(s,Cue.REST));
            assertNotNull(AvatarExpressionSequence.find(s,Cue.CURIOUS));
            assertEquals(s,AvatarExpressionSequence.find(s,Cue.CURIOUS).stage);
        }
    }
    @Test public void infantCuriosityUsesOnlyInfantArt(){
        var clip=AvatarExpressionSequence.find(Stage.INFANT,Cue.CURIOUS);
        assertEquals(Stage.INFANT,clip.stage);assertTrue(clip.asset.endsWith("infant_curiosity.webp"));
        assertEquals(2180,clip.durationMillis());assertTrue(AvatarExpressionSequence.find(Stage.INFANT,Cue.ANGRY).asset.endsWith("infant_frown.webp"));
    }
    @Test public void childCuriosityUsesOnlyChildArt(){
        var clip=AvatarExpressionSequence.find(Stage.CHILD,Cue.CURIOUS);
        assertEquals(Stage.CHILD,clip.stage);assertTrue(clip.asset.endsWith("child_curiosity.webp"));
        assertEquals(2180,clip.durationMillis());assertTrue(AvatarExpressionSequence.find(Stage.CHILD,Cue.ANGRY).asset.endsWith("child_frown.webp"));
    }
    @Test public void allFiveStagesHaveIndependentCuriositySequences(){
        var assets=new java.util.HashSet<String>();
        for(Stage s:Stage.values()){
            var clip=AvatarExpressionSequence.find(s,Cue.CURIOUS);
            assertTrue(assets.add(clip.asset));assertEquals(8,clip.count());assertEquals(2180,clip.durationMillis());
        }
        assertEquals(5,assets.size());
    }
    @Test public void fifteenReviewedSequencesNeverShareArtwork(){
        var assets=new java.util.HashSet<String>();
        for(Stage s:Stage.values())for(Cue c:new Cue[]{Cue.CURIOUS,Cue.ANGRY,Cue.WARM}){
            var clip=AvatarExpressionSequence.find(s,c);
            assertEquals(s,clip.stage);assertEquals(c,clip.cue);assertTrue(assets.add(clip.asset));
            assertEquals(8,clip.count());assertEquals(2180,clip.durationMillis());
        }
        assertEquals(15,assets.size());
    }
}
