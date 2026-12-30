package salve.avatar;
import org.junit.Test;
import java.util.HashSet;
import static org.junit.Assert.*;
public class AvatarGrowthCatalogTest {
    @Test public void allFiveStagesHaveDistinctBundledPreviewAssets(){
        HashSet<String> paths=new HashSet<>();
        for(AvatarGrowthTimeline.Stage stage:AvatarGrowthTimeline.Stage.values()){
            AvatarGrowthCatalog.Entry entry=AvatarGrowthCatalog.find(stage);
            assertNotNull(entry);assertEquals(stage,entry.stage);
            assertTrue(entry.asset.startsWith("avatar/growth/"));if(stage==AvatarGrowthTimeline.Stage.ADULT)assertEquals(AvatarSleepPreviewSequence.ADULT_REFERENCE,entry.asset);
            else assertTrue(entry.asset.endsWith(".webp"));
            assertTrue(paths.add(entry.asset));
        }
        assertEquals(5,paths.size());
    }
    @Test public void unknownStageDoesNotInventIdentity(){
        assertNull(AvatarGrowthCatalog.find(null));
    }
}
