package salve.avatar;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import static salve.avatar.AvatarGrowthTimeline.Stage;

/** Gallery-only motion studies. Live avatar state and historical age are never modified. */
public final class AvatarSleepPreviewSequence {
    private AvatarSleepPreviewSequence() {}
    public static final String ADULT_REFERENCE = AvatarAdultTurnaround.FRONT;
    private static final String ROOT="avatar/growth/sleep-preview/";
    private static final int[] ADULT_TIMES={1600,1000,700,1000,1000,900,800,1400,140,140,140};
    // Experimental stage framing uses the original kneeling scale family; the art is unchanged.
    private static final float[] ADULT_SCALES={.80f,.66f,.78f,.78f,.68f,.67f,.70f,.66f,.80f,.91f,1f};

    public static final class Frame {
        public final String asset;
        public final int millis;
        public final float scale;
        private Frame(String asset,int millis,float scale){this.asset=asset;this.millis=millis;this.scale=scale;}
    }
    private static String key(Stage stage){
        if(stage==null)return null;
        switch(stage){
            case INFANT:return "infant";
            case CHILD:return "child";
            case TEEN:return "teen";
            case ADULT:return "adult";
            case MATURE_ADULT:return "mature";
            default:return null;
        }
    }
    public static List<Frame> frames(Stage stage,boolean waking){
        String key=key(stage);if(key==null)return Collections.emptyList();
        int[] times;
        switch(stage){
            case INFANT:times=new int[]{900,900,800,1000,700,1100};break;
            case CHILD:times=new int[]{950,700,850,900,650,1100};break;
            case TEEN:times=new int[]{1100,800,800,1050,750,1100};break;
            case MATURE_ADULT:times=new int[]{1250,850,900,1200,850,1100};break;
            case ADULT:times=ADULT_TIMES;break;
            default:return Collections.emptyList();
        }
        boolean adult=stage==Stage.ADULT;
        List<Frame> out=new ArrayList<>();
        for(int i=0;i<times.length;i++){
            int k=waking?i:times.length-1-i;
            String path=adult&&k==times.length-1?ADULT_REFERENCE:ROOT+key+"_"+String.format(Locale.ROOT,"%02d",k)+(adult?".png":".webp");
            out.add(new Frame(path,waking?times[k]:times[k]*6/5,adult?ADULT_SCALES[k]:1f));
        }
        if(adult&&!waking)out.add(new Frame(ROOT+"adult_asleep.png",800,.80f));
        return Collections.unmodifiableList(out);
    }
}
