package salve.avatar;

/** Rendering-only calibration of the exact approved V20 texture; no changes to supplied artwork. */
public final class AvatarFrontCalibration {
    private AvatarFrontCalibration() {}
    public static final String SHA256="bda5b05690500cada804ca9ab707c7c23428123b829c3a4621fc5267a26d8d0c";
    public static final int EYE_DX=-3,EYE_DY=8,MOUTH_DX=-1,MOUTH_DY=8;
    public static final int NECK_DX=0,NECK_DY=8,HEART_DX=2,HEART_DY=13,FEET_DX=-6,FEET_DY=8;

    public static boolean applies(String folder,String marker,String sha256,boolean frontSelected) {
        return frontSelected && "realistic".equals(folder) && "front_v20".equals(marker) && SHA256.equals(sha256);
    }
    /** Feather only the existing eye atlas boundary; each frame is treated independently. */
    public static int eyeAlpha(int alpha,int x,int y,int width,int frameHeight) {
        if(width<2 || frameHeight<2 || x<0 || x>=width || y<0 || y>=frameHeight)
            throw new IllegalArgumentException("Invalid eye frame");
        float t=Math.min(1f,Math.min(Math.min(x,width-1-x)/7f,Math.min(y,frameHeight-1-y)/5f));
        return Math.round(alpha*t*t*(3f-2f*t));
    }
    /** Blue/cyan circuit selection mirrors the legacy HSV effect, excluding transparent pixels and eyes. */
    static boolean circuit(int argb) {
        if((argb>>>24)<=200)return false;
        int r=(argb>>16)&255,g=(argb>>8)&255,b=argb&255;
        int max=Math.max(r,Math.max(g,b)),min=Math.min(r,Math.min(g,b)),d=max-min;
        if(d==0 || max==0)return false;
        float sat=255f*d/max;
        float h=60f*(max==r?(g-b)/(float)d:max==g?2+(b-r)/(float)d:4+(r-g)/(float)d);
        if(h<0)h+=360;
        return (h>176 && h<256 && sat>110 && max>150) || (h>160 && h<208 && sat>40 && max>170);
    }
    /** Produce only the transient white emissive mask, aligned to the current half-resolution texture. */
    static int[] glowMask(int[] pixels,int width,int height,int eyeLeft,int eyeTop,int eyeRight,int eyeBottom) {
        if(width<1 || height<1 || pixels.length!=width*height)throw new IllegalArgumentException("Invalid mask");
        boolean[] blue=new boolean[pixels.length];
        for(int y=0;y<height;y++)for(int x=0;x<width;x++) {
            boolean eyes=x*2>=eyeLeft && x*2<eyeRight && y*2>=eyeTop && y*2<eyeBottom;
            blue[y*width+x]=!eyes && circuit(pixels[y*width+x]);
        }
        int[] mask=new int[pixels.length];
        for(int y=0;y<height;y++)for(int x=0;x<width;x++) {
            if(x*2>=eyeLeft && x*2<eyeRight && y*2>=eyeTop && y*2<eyeBottom)continue;
            int sum=0;
            for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++) {
                int xx=x+dx,yy=y+dy;
                if(xx>=0&&xx<width&&yy>=0&&yy<height&&blue[yy*width+xx])
                    sum+=(dx==0?2:1)*(dy==0?2:1);
            }
            int alpha=Math.min(255,Math.round(sum*255f*1.6f/16f));
            mask[y*width+x]=(alpha<<24)|0xffffff;
        }
        return mask;
    }
}
