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
        if(!Float.isFinite(availableHeight)||availableHeight<0||availableHeight>32768f)return 0;
        availableHeight = Math.max(0,availableHeight);
        float base = sleeping ? availableHeight * .50f + 46 * bedScale : floor - 10 * bedScale;
        return Math.max(100 * bedScale, Math.min(availableHeight - 8 * bedScale, base));
    }

    public static AvatarStageLayout fit(float width, float availableHeight, float position) {
        if(width>32768f||availableHeight>32768f)return new AvatarStageLayout(0,0,0,0,0);
        width = Float.isFinite(width)?Math.max(0,width):0; availableHeight=Float.isFinite(availableHeight)?Math.max(0,availableHeight):0;
        position=Float.isFinite(position)?position:.5f;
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
