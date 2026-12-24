package salve.avatar;

/** Original artwork preservation. Material recoloring requires a verified semantic mask. */
public final class AvatarClothingStyle {
    private AvatarClothingStyle() { }
    public static int pixel(int x,int y,int argb,int palette,String pattern) {
        return pixel("original_dress",x,y,argb,palette,pattern);
    }
    public static int pixel(String template,int x,int y,int argb,int palette,String pattern) {
        // No bundled semantic textile mask has been verified. A coordinate or RGB heuristic
        // cannot guarantee that skin, hair and the original face are preserved.
        return argb;
    }
    /** Premultiplied alpha blending avoids dark transparent halos at the neck/hair transition. */
    public static int blendHead(int original,int garment,float weight) {
        if(!Float.isFinite(weight))return original;
        if(weight>=1)return original;if(weight<=0)return garment;
        float a=(original>>>24)*weight,b=(garment>>>24)*(1-weight),sum=a+b;
        if(sum<.5f)return 0;
        int r=Math.round((((original>>>16)&255)*a+((garment>>>16)&255)*b)/sum);
        int g=Math.round((((original>>>8)&255)*a+((garment>>>8)&255)*b)/sum);
        int blue=Math.round(((original&255)*a+(garment&255)*b)/sum);
        return Math.round(sum)<<24|r<<16|g<<8|blue;
    }
}
