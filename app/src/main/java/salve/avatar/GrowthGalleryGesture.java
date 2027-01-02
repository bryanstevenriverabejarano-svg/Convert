package salve.avatar;
/** Geometry-only gesture classifier for read-only visual stage comparison. */
public final class GrowthGalleryGesture {
    private GrowthGalleryGesture() {}
    public enum Result { NONE, VERTICAL, TURN_NEXT, TURN_PREVIOUS, STAGE_NEXT, STAGE_PREVIOUS }
    public static Result classify(float dx,float dy,float width,float density) {
        if(!Float.isFinite(dx)||!Float.isFinite(dy)||!Float.isFinite(width)||!Float.isFinite(density)||width<=0||density<=0)return Result.NONE;
        float x=Math.abs(dx), y=Math.abs(dy);
        if(y>=24*density && y>x*.75f)return Result.VERTICAL;
        if(x<24*density||x<y*1.35f)return Result.NONE;
        float threshold=Math.min(width*.80f,Math.max(96*density,width*.42f));
        if(x>=threshold)return dx<0?Result.STAGE_NEXT:Result.STAGE_PREVIOUS;
        return dx<0?Result.TURN_NEXT:Result.TURN_PREVIOUS;
    }
    public static int stage(int previous,int move,int count) {
        if(count<=0)return 0;int safe=Math.max(0,Math.min(count-1,previous));return Math.max(0,Math.min(count-1,safe+Integer.signum(move)));
    }
}
