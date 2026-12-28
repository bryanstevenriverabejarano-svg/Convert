package salve.sketch;

/** Render-only uniform fit with pixel space for the actual stroke halo.
 * The scene coordinates, fingerprint, geometry checks and stored drawing never change.
 */
public final class SketchRenderFit {
    private SketchRenderFit() {}
    // Worst case outer halo is 6.5 dp * max outline weight / 2.
    static final float GLOW_DP=6.5f;
    static final float CORE_DP=1.7f;
    static final float TIP_GLOW_RADIUS_DP=4f;

    public static final class Fit {
        public final float left, top, scale, margin;
        Fit(float left,float top,float scale,float margin){
            this.left=left;this.top=top;this.scale=scale;this.margin=margin;
        }
    }

    /** Include half of the maximum physical stroke width plus a pixel for antialiasing.
     * The moving pen's glow circle needs its radius as well. Epicycle construction
     * circles may still extend outside the drawing; that is intentional animation.
     */
    public static float margin(float density,boolean movingPen){
        if(!Float.isFinite(density)||density<=0)return Float.NaN;
        return (GLOW_DP*StrokeWeight.CONTOUR/2f+(movingPen?TIP_GLOW_RADIUS_DP:0))*density+1f;
    }

    public static Fit fit(float left,float top,float right,float bottom,float sceneWidth,float sceneHeight,float density,boolean movingPen){
        if(!Float.isFinite(left)||!Float.isFinite(top)||!Float.isFinite(right)||!Float.isFinite(bottom)
                ||!Float.isFinite(sceneWidth)||!Float.isFinite(sceneHeight)||sceneWidth<=0||sceneHeight<=0)return null;
        float m=margin(density,movingPen);
        float w=right-left-2*m,h=bottom-top-2*m;
        if(!Float.isFinite(m)||!Float.isFinite(w)||!Float.isFinite(h)||w<=0||h<=0)return null;
        float scale=Math.min(w/sceneWidth,h/sceneHeight);
        if(!Float.isFinite(scale)||scale<=0)return null;
        return new Fit(left+(right-left-sceneWidth*scale)/2f,top+(bottom-top-sceneHeight*scale)/2f,scale,m);
    }
}
