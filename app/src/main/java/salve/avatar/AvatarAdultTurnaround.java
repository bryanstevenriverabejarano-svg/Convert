package salve.avatar;

import java.util.Locale;

/** Eight adult gallery-only sprites. The bitmap is never stretched, re-encoded or mirrored. */
public final class AvatarAdultTurnaround {
    private AvatarAdultTurnaround(){}
    public static final int COUNT=8;
    private static final int[] TOP={12,12,16,12,12,12,12,8};
    private static final int[] BOTTOM={1512,1512,1508,1508,1516,1504,1508,1512};
    private static final int[] FEET_X={512,520,518,526,512,482,480,500};
    private static final String[] LABELS={"Frontal","Tres cuartos derecho","Perfil derecho","Tres cuartos trasero derecho","Posterior","Tres cuartos trasero izquierdo","Perfil izquierdo","Tres cuartos izquierdo"};
    public static final class Frame{
        public final int index,angle,top,bottom,feetX;
        public final String asset,label;
        private Frame(int index){this.index=index;angle=index*45;top=TOP[index];bottom=BOTTOM[index];feetX=FEET_X[index];label=LABELS[index];
            asset=index==0?AvatarSleepPreviewSequence.ADULT_REFERENCE:"avatar/growth/turnaround/adult_"+String.format(Locale.ROOT,"%03d",angle)+".png";}
    }
    public static final class Placement{
        public final float scale,x,y;
        private Placement(float scale,float x,float y){this.scale=scale;this.x=x;this.y=y;}
    }
    public static Frame frame(int index){return new Frame(Math.floorMod(index,COUNT));}
    public static int step(int index,int delta){return Math.floorMod(Math.floorMod(index,COUNT)+Math.floorMod(delta,COUNT),COUNT);}
    /** Normalize only the uniform render scale and foot anchor, not source pixels. */
    public static Placement place(Frame frame,int width,int height){
        if(frame==null||width<=0||height<=0)return null;
        float base=Math.min(width/1024f,height/1536f);
        float scale=base*1496f/(frame.bottom-frame.top);
        float floor=(height-1536f*base)/2f+1508f*base;
        return new Placement(scale,width/2f-frame.feetX*scale,floor-frame.bottom*scale);
    }
}