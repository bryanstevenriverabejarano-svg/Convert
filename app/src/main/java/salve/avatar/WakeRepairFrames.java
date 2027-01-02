package salve.avatar;

/** Logical original wake frame numbers are stable; only their packaged pixel sources change. */
public final class WakeRepairFrames {
    private WakeRepairFrames() {}
    private static final float[] REF={1384f,1420f,1332f,1494f};
    // Measured opaque-silhouette baseline offsets against the preceding original 448x672 cells.
    private static final float[] OFFSET={.059f,.055f,.083f,.025f};
    public static boolean replaced(int index){return index>=2&&index<=5;}
    public static String sheet(int index){return replaced(index)?"wake_repair_"+index:null;}
    public static String asset(int index){return replaced(index)?"avatar/growth/sleep-preview/adult_0"+(index+1)+".png":null;}
    public static int logicalIndex(String sheet){for(int i=2;i<=5;i++)if(sheet(i).equals(sheet))return i;return -1;}
    public static int logicalIndexForAsset(String asset){for(int i=2;i<=5;i++)if(asset(i).equals(asset))return i;return -1;}
    public static float referenceHeight(int index){return replaced(index)?REF[index-2]:1536f;}
    public static float bottomOffsetFraction(int index){return replaced(index)?OFFSET[index-2]:0f;}
    /** The compact original atlas contains the three untouched frames (0,1,6). */
    public static int compactIndex(int index){return index==6?2:index==1||index==2?1:0;}
    static RealisticSpriteAnimation.Frame resolve(RealisticSpriteAnimation.Frame f, java.util.Set<String> available){
        if(!"wake".equals(f.sheet)||!available.contains("wake"))return f;
        String repaired=sheet(f.index);
        if(repaired!=null&&available.contains(repaired))return new RealisticSpriteAnimation.Frame(repaired,0,f.mirror,f.heightScale);
        return new RealisticSpriteAnimation.Frame("wake",compactIndex(f.index),f.mirror,f.heightScale);
    }
}
