package salve.avatar;

/** Eight adult gallery-only sprites. The bitmap is never stretched, re-encoded or mirrored. */
public final class AvatarAdultTurnaround {
    private AvatarAdultTurnaround(){}
    public static final int COUNT=8;
    public static final String FRONT="avatar/realistic_babel_look01_20270101/base.png";
    private static final int[] TOP={22,23,24,31,23,23,29,4};
    private static final int[] BOTTOM={1512,1507,1501,1501,1508,1501,1501,1506};
    private static final int[] FEET_X={511,486,485,482,511,504,493,516};
    private static final int[] LEFT={15,20,321,244,12,27,100,14}, RIGHT={1009,1010,862,993,1014,725,673,913};
    private static final float MAX_EXTENT=computeExtent();
    private static float computeExtent(){float m=0; for(int i=0;i<COUNT;i++){float scale=1496f/(BOTTOM[i]-TOP[i]);m=Math.max(m,Math.max(FEET_X[i]-LEFT[i],RIGHT[i]-FEET_X[i])*scale);}return m;}
    private static final String[] LABELS={"Frontal","Tres cuartos derecho","Perfil derecho","Tres cuartos trasero derecho","Posterior","Tres cuartos trasero izquierdo","Perfil izquierdo","Tres cuartos izquierdo"};
    public static final class Frame{
        public final int index,angle,top,bottom,feetX,left,right;
        public final String asset,label;
        private Frame(int index){this.index=index;angle=index*45;top=TOP[index];bottom=BOTTOM[index];feetX=FEET_X[index];left=LEFT[index];right=RIGHT[index];label=LABELS[index];
            asset=index==0?FRONT:"avatar/realistic_babel_look01_20270101/view_hd_0"+(index+1)+".png";}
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
        float base=Math.min(width/(2f*MAX_EXTENT+12f),height/1536f);
        float scale=base*1496f/(frame.bottom-frame.top);
        float floor=(height-1536f*base)/2f+1508f*base;
        return new Placement(scale,width/2f-frame.feetX*scale,floor-frame.bottom*scale);
    }
}