package salve.avatar;

import java.util.EnumSet;
import java.util.Set;

/** Pure visual chronology prototype: never mutates biography or changes the actual model. */
public final class AvatarGrowthTimeline {
    private AvatarGrowthTimeline() {}
    public static final long HOUR = 3600000L, DAY = 24 * HOUR;
    public enum Stage { INFANT, CHILD, TEEN, ADULT, MATURE_ADULT }
    public enum Scene { FRONT, TURN, WALK, WAVE, POSES, DANCE, SLEEP, WAKE, EXPRESSIONS, CLOTHING }
    /** The timeline is artistic: not human years, cognition or model maturity. */
    public static Stage chronological(long firstAwakeAt, long now) {
        if (firstAwakeAt <= 0 || now < firstAwakeAt) return null;
        long elapsed = now - firstAwakeAt;
        if (elapsed < 12 * HOUR) return Stage.INFANT;
        if (elapsed < 7 * DAY) return Stage.CHILD;
        if (elapsed < 30 * DAY) return Stage.TEEN;
        if (elapsed < 120 * DAY) return Stage.ADULT;
        return Stage.MATURE_ADULT;
    }
    /** Preserve continuity across a clock correction or restore with a shorter local history. */
    public static Stage liveStage(long firstAwakeAt, long now, Stage lastApprovedStage) {
        Stage dateStage = chronological(firstAwakeAt, now);
        if (dateStage == null) return lastApprovedStage;
        if (lastApprovedStage != null && dateStage.ordinal() < lastApprovedStage.ordinal()) return lastApprovedStage;
        return dateStage;
    }
    /** Only switch to a new live stage when all scenes have approved, stage-matched assets. */
    public static boolean complete(Set<Scene> approved) {
        return approved != null && approved.containsAll(EnumSet.allOf(Scene.class));
    }
    public static Stage selectLive(Stage candidate, Stage currentlyRendered, Set<Scene> approved) {
        return candidate != null && complete(approved) ? candidate : currentlyRendered;
    }
    /** A wardrobe preview is a separate choice. Never write it into liveStage or birth date. */
    public static Stage historicalPreview(Stage chosen, Set<Scene> approved, Stage fallback) {
        return chosen != null && complete(approved) ? chosen : fallback;
    }
}
