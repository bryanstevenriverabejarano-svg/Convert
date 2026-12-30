package salve.avatar;

import static salve.avatar.AvatarGrowthTimeline.Stage;
import static salve.avatar.AvatarStageMotionCatalog.Cue;

/** Local keyframe studies, distinct from the original live sleep/wake animation. */
public final class AvatarExpressionSequence {
    private AvatarExpressionSequence(){}
    public static final class Clip {
        public final Stage stage;
        public final Cue cue;
        public final String asset;
        private final int[] time;
        private Clip(Stage stage,Cue cue,String name,int[] time){
            this.stage=stage;this.cue=cue;asset="avatar/growth/expressions/"+name+".webp";this.time=time.clone();
        }
        public int count(){return time.length;}
        public int frameMillis(int index){return time[index];}
        public int durationMillis(){int total=0;for(int ms:time)total+=ms;return total;}
        public int[] bounds(int index,int width,int height){
            if(index<0||index>=time.length||width<4||height<2)throw new IllegalArgumentException("Invalid frame");
            int x=index%4,y=index/4;return new int[]{x*width/4,y*height/2,(x+1)*width/4,(y+1)*height/2};
        }
    }
    /** Reviewed concepts only. Missing clips never fall back to another age. */
    public static Clip find(Stage stage,Cue cue){
        if(stage==null||cue==null)return null;
        String key;
        switch(stage){
            case INFANT:key="infant";break;
            case CHILD:key="child";break;
            case TEEN:key="teen";break;
            case ADULT:key="adult";break;
            case MATURE_ADULT:key="mature";break;
            default:return null;
        }
        if(cue==Cue.CURIOUS)return new Clip(stage,cue,key+"_curiosity",new int[]{420,180,180,250,450,100,180,420});
        if(cue==Cue.ANGRY)return new Clip(stage,cue,key+"_frown",new int[]{420,160,180,220,500,100,180,420});
        if(cue==Cue.WARM)return new Clip(stage,cue,key+"_smile",new int[]{300,180,220,260,350,120,350,400});
        return null;
    }
}
