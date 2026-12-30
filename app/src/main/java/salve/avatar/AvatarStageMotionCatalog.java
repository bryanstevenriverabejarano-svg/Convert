package salve.avatar;

import java.util.Set;
import static salve.avatar.AvatarGrowthTimeline.Stage;

/** Semantic, voluntary visual cues map to stage-local artwork. No emotion inference or execution. */
public final class AvatarStageMotionCatalog {
    private AvatarStageMotionCatalog() {}
    public enum Cue { NEUTRAL, WAVE, CURIOUS, ANGRY, WARM, SAD, SURPRISED, SHY, THINK, EXPLAIN,
                      MOVE, REST, WAKE, STRETCH, WINK }
    public static final class Choice {
        public final Stage stage;
        public final String assetId;
        public final boolean requestedAvailable;
        Choice(Stage stage,String id,boolean found){this.stage=stage;assetId=id;requestedAvailable=found;}
    }
    private static String key(Stage stage, Cue cue) {
        String prefix=stage.name().toLowerCase(java.util.Locale.ROOT)+"/";
        if(stage==Stage.INFANT) {
            switch(cue) {
                case MOVE: return prefix+"crawl";
                case THINK:case CURIOUS: return prefix+"curious_look";
                case ANGRY: return prefix+"frown";
                case EXPLAIN: return prefix+"gentle_hand";
                case WAKE: return prefix+"wake_in_blanket";
                case REST: return prefix+"sleep_in_blanket";
                default:break;
            }
        }
        if(stage==Stage.ADULT && cue==Cue.WAKE) return prefix+"original_wake_11";
        return prefix+cue.name().toLowerCase(java.util.Locale.ROOT);
    }
    /** The model chooses a semantic cue, never a path. Missing art does not switch age or claim the gesture ran. */
    public static Choice resolve(Stage stage, Cue requested, Set<String> approvedAssets) {
        if(stage==null||requested==null||approvedAssets==null) return null;
        String desired=key(stage,requested);
        if(approvedAssets.contains(desired)) return new Choice(stage,desired,true);
        String neutral=key(stage,Cue.NEUTRAL);
        return approvedAssets.contains(neutral)?new Choice(stage,neutral,false):null;
    }
}
