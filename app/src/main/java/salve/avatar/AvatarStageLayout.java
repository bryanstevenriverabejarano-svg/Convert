package salve.avatar;

/** Pixel geometry for the full-screen stage, including wide dance and walk sprites. */
public final class AvatarStageLayout {
    public final float height, centerX, floor, bedScale, bedCenterX;

    private AvatarStageLayout(float height, float centerX, float floor, float bedScale, float bedCenterX) {
        this.height = height; this.centerX = centerX; this.floor = floor;
        this.bedScale = bedScale; this.bedCenterX = bedCenterX;
    }

    /** Lift the sleeping scene toward the center instead of leaving it at the bottom of a tall phone. */
    public float bedFloor(float availableHeight, boolean sleeping) {
        // Center the sleeping bounds (-100..8) independently of the standing sprite height.
        float base = sleeping ? availableHeight * .50f + 46 * bedScale : floor - 10 * bedScale;
        return Math.max(100 * bedScale, Math.min(availableHeight - 8 * bedScale, base));
    }

    /** Two circular presence marks behind the avatar. Keep the 2026 ring proportions,
     * while following the live character position without clipping vertically. */
    public float presenceOuterRadius(float availableHeight) {
        return Math.max(0, Math.min(height * .33f, availableHeight * .45f));
    }

    public float presenceCenterX(boolean inBed) { return inBed ? bedCenterX : centerX; }

    public float presenceCenterY(float availableHeight, boolean inBed) {
        float radius = presenceOuterRadius(availableHeight);
        float target = inBed ? bedFloor(availableHeight, true) - 48f * bedScale : floor - height * .75f;
        return Math.max(radius, Math.min(availableHeight - radius, target));
    }

    public float presenceInnerRadius(float availableHeight) { return presenceOuterRadius(availableHeight) * (112f / 152f); }

    public static AvatarStageLayout fit(float width, float availableHeight, float position) {
        width = Math.max(0, width); availableHeight = Math.max(0, availableHeight);
        float height = Math.min(availableHeight * .94f, width * 1.20f);
        float halfWidth = height * .38f;
        float margin = width * .025f;
        float travel = Math.max(0, width - 2 * (halfWidth + margin));
        float x = halfWidth + margin + travel * Math.max(0, Math.min(1, position));
        float floor = (availableHeight + height) / 2f;
        // The bed and sleeping figure occupy 210 x 116 local units, including the Z marks.
        float bedScale = Math.min(width / 240f, availableHeight / 160f);
        return new AvatarStageLayout(height, x, floor, bedScale, width / 2f);
    }
}
