package salve.avatar;
import java.util.HashSet;
import org.junit.Test;
import static org.junit.Assert.*;
import static salve.avatar.AvatarGrowthTimeline.Stage;
import static salve.avatar.AvatarStageMotionCatalog.Cue;

public class AvatarExpressionAtlasTest {
    @Test public void allStagesHaveEightDistinctReviewedCells(){
        var assets=new HashSet<String>();
        for(Stage s:Stage.values()){
            var cues=new HashSet<Cue>();
            var frames=AvatarExpressionAtlas.entries(s);
            assertEquals(8,frames.size());
            assets.add(frames.get(0).asset);
            for(var f:frames){assertEquals(s,f.stage);assertTrue(cues.add(f.cue));}
        }
        assertEquals(5,assets.size());
    }
    @Test public void adultDoesNotReplaceOriginalSleepWithShyPortrait(){
        assertNull(AvatarExpressionAtlas.find(Stage.ADULT,Cue.REST));
        assertNotNull(AvatarExpressionAtlas.find(Stage.ADULT,Cue.SHY));
        assertNull(AvatarExpressionAtlas.find(Stage.CHILD,Cue.SHY));
        assertNotNull(AvatarExpressionAtlas.find(Stage.CHILD,Cue.REST));
        for(Stage s:Stage.values())assertNull(AvatarExpressionAtlas.find(s,Cue.WAKE));
    }
    @Test public void oddDimensionsPartitionExactly(){
        for(Stage s:Stage.values()){
            int area=0;
            for(var f:AvatarExpressionAtlas.entries(s)){
                int[] b=f.bounds(887,1774);
                assertTrue(b[0]>=0&&b[1]>=0&&b[2]<=887&&b[3]<=1774);
                assertTrue(b[2]>b[0]&&b[3]>b[1]);
                area+=(b[2]-b[0])*(b[3]-b[1]);
            }
            assertEquals(887*1774,area);
        }
    }
    @Test public void missingCueNeverBorrowsAnotherStage(){
        assertNull(AvatarExpressionAtlas.find(Stage.INFANT,Cue.WINK));
        assertNull(AvatarExpressionAtlas.find(null,Cue.CURIOUS));
    }
}
