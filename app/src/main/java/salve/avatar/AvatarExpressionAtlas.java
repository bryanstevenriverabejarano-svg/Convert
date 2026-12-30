package salve.avatar;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import static salve.avatar.AvatarGrowthTimeline.Stage;
import static salve.avatar.AvatarStageMotionCatalog.Cue;

/** Reviewed still-expression concept sheets. Never returns an asset from another stage. */
public final class AvatarExpressionAtlas {
    private AvatarExpressionAtlas() {}
    public static final class Frame {
        public final Stage stage;
        public final Cue cue;
        public final String asset;
        public final int cell, columns, rows;
        private Frame(Stage stage,Cue cue,String asset,int cell,int columns,int rows){
            this.stage=stage;this.cue=cue;this.asset=asset;this.cell=cell;this.columns=columns;this.rows=rows;
        }
        /** Exact partition, so odd sheet dimensions neither drop the final pixel nor overlap cells. */
        public int[] bounds(int width,int height){
            if(width<columns||height<rows)throw new IllegalArgumentException("Invalid sheet dimensions");
            int col=cell%columns,row=cell/columns;
            return new int[]{col*width/columns,row*height/rows,(col+1)*width/columns,(row+1)*height/rows};
        }
    }
    private static String key(Stage stage){
        switch(stage){
            case INFANT:return "infant";
            case CHILD:return "child";
            case TEEN:return "teen";
            case ADULT:return "adult";
            case MATURE_ADULT:return "mature";
            default:throw new IllegalArgumentException("Unknown stage");
        }
    }
    public static List<Frame> entries(Stage stage){
        if(stage==null)return Collections.emptyList();
        Cue[] order={Cue.NEUTRAL,Cue.WARM,Cue.CURIOUS,Cue.THINK,Cue.ANGRY,Cue.SAD,Cue.SURPRISED,
                stage==Stage.ADULT?Cue.SHY:Cue.REST};
        ArrayList<Frame> frames=new ArrayList<>(8);
        int cols=stage==Stage.ADULT?4:2;
        for(int i=0;i<order.length;i++)frames.add(new Frame(stage,order[i],"avatar/growth/expressions/"+key(stage)+".webp",i,cols,8/cols));
        return Collections.unmodifiableList(frames);
    }
    public static Frame find(Stage stage,Cue cue){
        for(Frame f:entries(stage))if(f.cue==cue)return f;
        return null;
    }
}
