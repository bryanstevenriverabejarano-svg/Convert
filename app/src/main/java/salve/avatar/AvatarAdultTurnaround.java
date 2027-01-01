package salve.avatar;

/** Eight adult gallery-only sprites. The bitmap is never stretched, re-encoded or mirrored. */
public final class AvatarAdultTurnaround {
    private AvatarAdultTurnaround(){}
    public static final int COUNT=8;
    public static final String FRONT="avatar/realistic_babel_20270101/base.png";
    private static final int[] TOP={16,11,10,15,17,11,12,13};
    private static final int[] BOTTOM={1513,1507,1501,1500,1507,1499,1501,1506};
    private static final int[] FEET_X={512,494,488,484,512,504,493,516};
    private static final String[] LABELS={"Frontal","Tres cuartos derecho","Perfil derecho","Tres cuartos trasero derecho","Posterior","Tres cuartos trasero izquierdo","Perfil izquierdo","Tres cuartos izquierdo"};
    public static final class Frame{
        public final int index,angle,top,bottom,feetX;
        public final String asset,label;
        private Frame(int index){this.index=index;angle=index*45;top=TOP[index];bottom=BOTTOM[index];feetX=FEET_X[index];label=LABELS[index];
            asset=index==0?FRONT:"avatar/realistic_babel_20270101/view_hd_0"+(index+1)+".png";}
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