package salve.avatar;

import java.util.Set;
import static salve.avatar.AvatarGrowthTimeline.Stage;
import static salve.avatar.AvatarStageMotionCatalog.Cue;

/** Experimental stage-local visual planner. An optional model cue is a drawing choice,
 * not a diagnosis of a mental state. No cue, no change; never interrupts sleep/wake. */
public final class AvatarExpressivePlan {
    private AvatarExpressivePlan() {}
    public static final class Plan {
        public final AvatarStageMotionCatalog.Choice expression, movement;
        public final boolean deferred;
        Plan(AvatarStageMotionCatalog.Choice face, AvatarStageMotionCatalog.Choice motion, boolean deferred) {
            this.expression=face; this.movement=motion; this.deferred=deferred;
        }
    }
    public static Plan choose(Stage stage, AvatarMotionProtocol.Result selected, boolean sleepWakeActive,
                              Set<String> approvedAssets) {
        if (selected == null || !selected.hasDirective || stage == null || approvedAssets == null)
            return new Plan(null,null,false);
        if (sleepWakeActive) return new Plan(null,null,true);
        Cue face = expression(selected.expression);
        Cue gesture = gesture(selected.gesture);
        // Movement is separate from the face. The infant's MOVE resolves to crawl.
        if (selected.body == AvatarBodyCue.WALK) gesture = Cue.MOVE;
        return new Plan(AvatarStageMotionCatalog.resolve(stage,face,approvedAssets),
                gesture == null ? null : AvatarStageMotionCatalog.resolve(stage,gesture,approvedAssets),false);
    }
    private static Cue expression(AvatarMotion.Expression e) {
        switch(e) {
            case WARM:return Cue.WARM;
            case CURIOUS:return Cue.CURIOUS;
            case SAD:return Cue.SAD;
            case ANGRY:return Cue.ANGRY;
            case SURPRISED:return Cue.SURPRISED;
            case SHY:return Cue.SHY;
            default:return Cue.NEUTRAL;
        }
    }
    private static Cue gesture(AvatarMotion.Gesture g) {
        switch(g) {
            case WAVE:return Cue.WAVE;
            case EXPLAIN:return Cue.EXPLAIN;
            case THINK:return Cue.THINK;
            case REST:case YAWN:return Cue.REST;
            case STRETCH:return Cue.STRETCH;
            case WINK:return Cue.WINK;
            default:return null; // Existing gestures remain on their original renderer; no pretend replacement.
        }
    }
}
