package salve.avatar;

import static salve.avatar.AvatarGrowthTimeline.Stage;
import static salve.avatar.GrowthGalleryGesture.Result;

/** Transient visual inspection only; never writes the equipped body or chronology. */
public final class AvatarMonitorPreview {
    private Stage stage=Stage.ADULT;
    private int angleIndex=0;
    public Stage stage(){return stage;}
    public int angleIndex(){return angleIndex;}
    public boolean active(){return stage!=Stage.ADULT;}
    public boolean reset(){boolean changed=active();stage=Stage.ADULT;angleIndex=0;return changed;}
    public boolean handle(Result gesture,boolean eligible){
        if(!eligible)return reset();
        if(gesture==Result.STAGE_NEXT||gesture==Result.STAGE_PREVIOUS){
            int next=GrowthGalleryGesture.stage(stage.ordinal(),gesture==Result.STAGE_NEXT?1:-1,Stage.values().length);
            if(next==stage.ordinal())return false;
            stage=Stage.values()[next];angleIndex=0;return true;
        }
        if(active()&&(gesture==Result.TURN_NEXT||gesture==Result.TURN_PREVIOUS)){
            int next=AvatarGrowthTurnaround.step(stage,angleIndex,gesture==Result.TURN_NEXT?1:-1);
            if(next==angleIndex)return false;
            angleIndex=next;return true;
        }
        return false;
    }
    public static boolean eligible(boolean immersive,boolean overlay,boolean idle,boolean busy,boolean waking){
        return immersive&&!overlay&&idle&&!busy&&!waking;
    }
    public static float heightRatio(Stage stage){
        switch(stage){case INFANT:return .48f;case CHILD:return .72f;case TEEN:return .88f;default:return 1f;}
    }
}
