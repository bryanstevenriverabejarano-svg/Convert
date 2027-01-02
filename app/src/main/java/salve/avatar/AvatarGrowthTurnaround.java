package salve.avatar;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import salve.avatar.AvatarGrowthTimeline.Stage;

/** Reviewed 2D views only; never invents or mirrors missing views. Read-only gallery. */
public final class AvatarGrowthTurnaround {
    private AvatarGrowthTurnaround(){}
    public static final class Frame {
        public final int angle,width,height,left,top,right,bottom;
        public final float centerX;
        public final String asset,label;
        Frame(String group,int angle,int width,int height,int left,int top,int right,int bottom,float centerX){
            this.angle=angle;this.width=width;this.height=height;this.left=left;this.top=top;this.right=right;this.bottom=bottom;this.centerX=centerX;
            asset=String.format(java.util.Locale.ROOT,"avatar/growth/turnaround/%s/Salve-%03d.png",group,angle);
            label=label(angle);
        }
    }
    public static final class Placement {
        public final float x,y,scale;
        Placement(float x,float y,float scale){this.x=x;this.y=y;this.scale=scale;}
    }
    private static String label(int angle){
        switch(angle){case 0:return "Frontal";case 45:return "Tres cuartos frontal izquierda";case 90:return "Perfil izquierdo";case 135:return "Tres cuartos trasero izquierda";case 180:return "Espalda";case 225:return "Tres cuartos trasero derecha";case 270:return "Perfil derecho";case 315:return "Tres cuartos frontal derecha";default:throw new IllegalArgumentException();}
    }
    private static List<Frame> frames(String group,int[][] values){
        List<Frame> out=new ArrayList<>();
        for(int[] v:values)out.add(new Frame(group,v[0],v[1],v[2],v[3],v[4],v[5],v[6],(v[3]+v[5])/2f));
        return Collections.unmodifiableList(out);
    }
    private static final List<Frame> INFANT=frames("infant",new int[][]{{0,640,675,22,42,618,629},{45,1024,1536,13,133,1011,1324},{90,1024,1536,23,203,993,1342},{135,1024,1536,23,208,993,1342},{180,1024,1536,28,221,996,1288},{225,1024,1536,23,223,1001,1286},{270,1024,1536,19,136,1005,1378},{315,1024,1536,11,187,1013,1303}});
    private static final List<Frame> MATURE=frames("mature",new int[][]{{0,640,960,31,7,609,953},{45,1024,1536,80,6,952,1529},{90,1024,1536,240,3,861,1520},{135,1024,1536,147,3,942,1521},{180,1024,1536,154,5,870,1527},{225,1024,1536,54,6,877,1518},{270,1024,1536,102,3,735,1526},{315,1024,1536,59,4,901,1524}});
    private static final List<Frame> CHILD=frames("child",new int[][]{{0,640,960,118,24,521,935},{45,1365,2048,282,52,1085,1997},{180,1365,2048,252,51,1113,1991},{270,1365,2048,334,54,944,1995},{315,1365,2048,283,54,1089,1996}});
    private static final List<Frame> TEEN=frames("teen",new int[][]{{0,640,960,134,15,509,943},{45,832,1248,224,21,641,1229},{90,1024,1536,305,28,786,1513},{135,832,1248,216,24,634,1227},{180,832,1248,174,21,658,1225},{225,832,1248,198,23,603,1227},{270,1024,1536,246,29,724,1510},{315,832,1248,194,23,611,1227}});
    public static List<Frame> frames(Stage stage){
        if(stage==Stage.INFANT)return INFANT;
        if(stage==Stage.CHILD)return CHILD;
        if(stage==Stage.TEEN)return TEEN;
        if(stage==Stage.MATURE_ADULT)return MATURE;
        return Collections.emptyList();
    }
    public static int step(Stage stage,int index,int delta){
        int n=frames(stage).size();return n==0?0:Math.floorMod(index+Integer.signum(delta),n);
    }
    public static Frame frame(Stage stage,int index){
        List<Frame> fs=frames(stage);return fs.isEmpty()?null:fs.get(Math.floorMod(index,fs.size()));
    }
    public static Placement place(Stage stage,int index,float width,float height){
        if(width<=0||height<=0)return null;Frame frame=frame(stage,index);if(frame==null)return null;
        float maxExtent=0;
        for(Frame f:frames(stage))maxExtent=Math.max(maxExtent,Math.max(f.centerX-f.left,f.right-f.centerX)/(f.bottom-f.top));
        float scale=Math.min(height*.83f,width*.45f/maxExtent)/(frame.bottom-frame.top);
        return new Placement(width/2f-frame.centerX*scale,height*.91f-frame.bottom*scale,scale);
    }
}
