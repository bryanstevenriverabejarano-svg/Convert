package salve.avatar;

/** Common upright display coordinates for the restored original-gaze 360-degree collection.
 * The original pixels, including older larger sources, are never warped or cropped.
 * Only one uniform scale and one translation align the opaque top and plantar line.
 */
final class AvatarTurnGeometry {
    static final String COLLECTION = "original_gaze_360";
    static final float BASE_HEIGHT = 1536f;
    // Measured from the restored frontal PNG, alpha >= 240: [15, 1523).
    static final float BASE_OPAQUE_HEIGHT = 1508f;
    static final float BASE_BOTTOM_MARGIN = 13f;
    final int width, height, opaqueTop, opaqueBottom, visibleLeft, visibleRight;
    final float footCenterX, sourceScale, normalizedEnvelope;

    AvatarTurnGeometry(int width, int height, int opaqueTop, int opaqueBottom,
                       int visibleLeft, int visibleRight, float footCenterX, float anchorX) {
        if(width<=0 || height<=0 || opaqueTop<0 || opaqueBottom>height || opaqueBottom<=opaqueTop
                || visibleLeft<0 || visibleRight>width || visibleRight<=visibleLeft
                || !Float.isFinite(footCenterX) || !Float.isFinite(anchorX)
                || footCenterX<visibleLeft || footCenterX>visibleRight
                || anchorX<.35f || anchorX>.65f || Math.abs(anchorX-footCenterX/width)>.00001f
                || opaqueBottom-opaqueTop<height*.90f)
            throw new IllegalArgumentException("Invalid upright view geometry");
        this.width=width;this.height=height;this.opaqueTop=opaqueTop;this.opaqueBottom=opaqueBottom;
        this.visibleLeft=visibleLeft;this.visibleRight=visibleRight;this.footCenterX=footCenterX;
        sourceScale=BASE_OPAQUE_HEIGHT/(opaqueBottom-opaqueTop);
        normalizedEnvelope=2f*Math.max(footCenterX-visibleLeft,visibleRight-footCenterX)*sourceScale;
    }

    static final class Placement {
        final float left,top,right,bottom,scale;
        Placement(float left,float top,float right,float bottom,float scale) {
            this.left=left;this.top=top;this.right=right;this.bottom=bottom;this.scale=scale;
        }
    }

    /** At the live stage, keep the same existing 1536-coordinate frontal height and baseline;
     * fit the complete collection uniformly if a future source's visible envelope requires it.
     */
    Placement stage(float nominalHeight,float breath,float envelope) {
        if(!Float.isFinite(nominalHeight)||nominalHeight<=0||!Float.isFinite(breath)
                ||!Float.isFinite(envelope)||envelope<normalizedEnvelope)
            throw new IllegalArgumentException("Invalid stage geometry");
        float u=nominalHeight/BASE_HEIGHT*Math.min(1f,BASE_HEIGHT*.76f/envelope);
        return at(0f,-breath-BASE_BOTTOM_MARGIN*u,u);
    }

    /** Gallery cells use one common envelope, not each angle's transparent canvas width. */
    Placement gallery(float panelWidth,float panelHeight,float envelope) {
        if(!Float.isFinite(panelWidth)||panelWidth<=0||!Float.isFinite(panelHeight)||panelHeight<=0
                ||!Float.isFinite(envelope)||envelope<normalizedEnvelope)
            throw new IllegalArgumentException("Invalid gallery geometry");
        float u=Math.min(panelWidth/envelope,panelHeight/BASE_HEIGHT)*.94f;
        return at(panelWidth/2f,panelHeight/2f+(BASE_HEIGHT/2f-BASE_BOTTOM_MARGIN)*u,u);
    }

    private Placement at(float centerX,float plantarY,float u) {
        float s=u*sourceScale;
        float left=centerX-footCenterX*s;
        float top=plantarY-opaqueBottom*s;
        return new Placement(left,top,left+width*s,top+height*s,s);
    }
}
