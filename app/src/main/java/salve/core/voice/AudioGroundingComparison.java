package salve.core.voice;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.ModelResult;

/** Compare the *routes*, not one isolated causal variable: input PCM and verified audio projector
 * match; legacy prompt/system/format/order/sampling may differ from the literal route. */
public final class AudioGroundingComparison {
    private AudioGroundingComparison(){}
    private static final Pattern PREFILL=Pattern.compile("^NPU Hexagon: leyó (\\d+) tokens \\(\\+0 ya en caché\\)");
    private static final Pattern AUDIO=Pattern.compile("; tokens AUDIO (\\d+)/(\\d+), IMAGE 0/0 \\(decodificados/previstos\\)");
    private static final Pattern PROJECTOR=Pattern.compile("; proyector (OpenCL Adreno|CPU) ");
    private static final String RAW_ORDER="; orden diagnóstico: texto antes del audio";
    private static final String VERIFIED="BF16 oficial ggml-org 2a8538c SHA-256 "+AudioProjectorArtifact.BF16_SHA;
    private static final class Evidence {
        final int audio;
        final String projector;
        Evidence(int audio,String projector){this.audio=audio;this.projector=projector;}
    }
    private static Evidence evidence(ModelResult result,String stats,boolean literal){
        if(result==null || !result.isSuccess() || result.getProvider()==null || !result.getProvider().contains(VERIFIED)
                || stats==null || stats.contains(RAW_ORDER)!=literal)return null;
        Matcher prefill=PREFILL.matcher(stats),audio=AUDIO.matcher(stats),projector=PROJECTOR.matcher(stats);
        if(!prefill.find() || !audio.find() || !projector.find())return null;
        try {
            int read=Integer.parseInt(prefill.group(1)),decoded=Integer.parseInt(audio.group(1)),expected=Integer.parseInt(audio.group(2));
            return read>0 && decoded>0 && decoded==expected?new Evidence(decoded,projector.group(1)):null;
        }catch(NumberFormatException bad){return null;}
    }
    public static boolean matched(ModelResult legacy,String legacyStats,ModelResult literal,String literalStats){
        Evidence a=evidence(legacy,legacyStats,false),b=evidence(literal,literalStats,true);
        return a!=null && b!=null && a.audio==b.audio && a.projector.equals(b.projector);
    }
    public static boolean sameConversationRoutes(ModelResult previous,String previousStats,ModelResult isolated,String isolatedStats){
        Evidence a=evidence(previous,previousStats,false),b=evidence(isolated,isolatedStats,false);
        return a!=null && b!=null && a.audio==b.audio && a.projector.equals(b.projector);
    }
}