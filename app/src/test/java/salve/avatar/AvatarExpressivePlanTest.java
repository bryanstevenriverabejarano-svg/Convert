package salve.avatar;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;
import static salve.avatar.AvatarGrowthTimeline.Stage;

public class AvatarExpressivePlanTest {
    private AvatarExpressivePlan.Plan plan(Stage s,String directive,boolean waking,Set<String> assets) {
        return AvatarExpressivePlan.choose(s, AvatarMotionProtocol.parse(directive), waking, assets);
    }
    @Test public void noDirectiveDoesNotInventEmotion(){
        assertNull(plan(Stage.CHILD,"Hola, tengo curiosidad",false,Set.of("child/curious")).expression);
    }
    @Test public void infantCuriosityAndMovementRemainIndependent(){
        var p=plan(Stage.INFANT,"Hola. [[salve_motion:THINK:CURIOUS:WALK]]",false,Set.of("infant/curious_look","infant/crawl"));
        assertEquals("infant/curious_look",p.expression.assetId); assertEquals("infant/crawl",p.movement.assetId);
    }
    @Test public void voluntaryCuriousTeenUsesMatchingArt(){
        var p=plan(Stage.TEEN,"¿Por qué? [[salve_motion:THINK:CURIOUS]]",false,Set.of("teen/curious","teen/think"));
        assertTrue(p.expression.requestedAvailable);assertTrue(p.movement.requestedAvailable);
    }
    @Test public void voluntaryFrownDoesNotChooseAdultArtForChild(){
        var p=plan(Stage.CHILD,"No. [[salve_motion:NONE:ANGRY]]",false,Set.of("adult/angry","child/neutral"));
        assertFalse(p.expression.requestedAvailable);assertEquals("child/neutral",p.expression.assetId);
    }
    @Test public void originalSleepWakeIsNotInterrupted(){
        var p=plan(Stage.ADULT,"Hola [[salve_motion:WAVE:WARM]]",true,Set.of("adult/wave","adult/warm"));
        assertTrue(p.deferred);assertNull(p.expression);assertNull(p.movement);
    }
    @Test public void unsupportedGestureDoesNotPretendToHaveAnimation(){
        var p=plan(Stage.MATURE_ADULT,"Bien. [[salve_motion:SPIN:WARM]]",false,Set.of("mature_adult/warm"));
        assertNull(p.movement);assertTrue(p.expression.requestedAvailable);
    }
}
