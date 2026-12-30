package salve.avatar;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;
import static salve.avatar.AvatarGrowthTimeline.Stage;
import static salve.avatar.AvatarStageMotionCatalog.*;
public class AvatarStageMotionCatalogTest {
    @Test public void adultWakeIsAlwaysOriginal(){
        Choice c=resolve(Stage.ADULT,Cue.WAKE,Set.of("adult/original_wake_11","adult/wake"));
        assertTrue(c.requestedAvailable);assertEquals("adult/original_wake_11",c.assetId);
    }
    @Test public void ageAppropriateMovementAndCuriosity(){
        assertEquals("infant/crawl",resolve(Stage.INFANT,Cue.MOVE,Set.of("infant/crawl")).assetId);
        assertEquals("infant/curious_look",resolve(Stage.INFANT,Cue.CURIOUS,Set.of("infant/curious_look")).assetId);
        assertEquals("child/curious",resolve(Stage.CHILD,Cue.CURIOUS,Set.of("child/curious")).assetId);
    }
    @Test public void neverMixesAgeAssets(){
        assertNull(resolve(Stage.CHILD,Cue.WAVE,Set.of("adult/wave","adult/neutral")));
        Choice c=resolve(Stage.CHILD,Cue.WAVE,Set.of("adult/wave","child/neutral"));
        assertEquals(Stage.CHILD,c.stage);assertEquals("child/neutral",c.assetId);assertFalse(c.requestedAvailable);
    }
    @Test public void selectedExpressionIsNotAnEmotionClaim(){
        Choice c=resolve(Stage.TEEN,Cue.ANGRY,Set.of("teen/angry"));
        assertTrue(c.requestedAvailable);assertEquals("teen/angry",c.assetId);
    }
    @Test public void missingOriginalWakeDoesNotSubstituteNewAnimation(){
        Choice c=resolve(Stage.ADULT,Cue.WAKE,Set.of("adult/wake","adult/neutral"));
        assertFalse(c.requestedAvailable);assertEquals("adult/neutral",c.assetId);
    }
}
