package salve.core.voice;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.ModelResult;

/** Gate a controlled projector comparison on actual native receipts, not requested routes. */
public final class AudioProjectionComparison {
    private AudioProjectionComparison() {}
    /** Explicit route selected by the controller, never by presence of a grammar. */
    public enum Mode {
        NORMAL(false,false,false),
        LITERAL_AUDIO(true,false,false),
        PROJECTOR_AUTO(true,true,false),
        PROJECTOR_CPU(true,true,true),
        PROJECTOR_ADRENO_REQUIRED(true,true,false);
        public final boolean literalAudio, comparison, cpuProjection;
        Mode(boolean literalAudio, boolean comparison, boolean cpuProjection) {
            this.literalAudio=literalAudio; this.comparison=comparison; this.cpuProjection=cpuProjection;
        }
        public boolean requiresAdreno() { return this == PROJECTOR_ADRENO_REQUIRED; }
        /** Normal media, including JPEG+grammar, is never redirected to raw audio. */
        public boolean rawWav(byte[] media, String grammar) {
            if (!literalAudio) return false;
            if (grammar==null || grammar.trim().isEmpty())
                throw new IllegalArgumentException("Falta gramática literal de audio");
            DirectAudioProbe.inspect(media);
            return true;
        }
    }
    private static final Pattern PREFILL = Pattern.compile("^NPU Hexagon: leyó (\\d+) tokens \\(\\+0 ya en caché\\)");
    private static final Pattern AUDIO = Pattern.compile("; tokens AUDIO (\\d+)/(\\d+), IMAGE 0/0 \\(decodificados/previstos\\)");
    private static final String CONTRACT = "; orden diagnóstico: texto antes del audio; A/B semilla 12345; contexto 2048; atención audio causal";
    private static final class Receipt {
        final int prefill,audio;
        Receipt(int prefill,int audio) { this.prefill=prefill; this.audio=audio; }
    }

    private static Receipt receipt(ModelResult result,String nativeStats,String projector) {
        if (result==null || !result.isSuccess() || !"NPU Hexagon".equals(result.getProvider())
                || nativeStats==null || !nativeStats.contains("; proyector "+projector+" ")
                || !nativeStats.endsWith(CONTRACT)) return null;
        Matcher prefix=PREFILL.matcher(nativeStats), media=AUDIO.matcher(nativeStats);
        if (!prefix.find() || !media.find()) return null;
        try {
            int read=Integer.parseInt(prefix.group(1)), decoded=Integer.parseInt(media.group(1)),
                    expected=Integer.parseInt(media.group(2));
            return read>0 && decoded>0 && decoded==expected ? new Receipt(read,decoded) : null;
        } catch (NumberFormatException malformed) { return null; }
    }

    /** Do not run redundant CPU arm if automatic projector was CPU or failed. */
    public static boolean canCompare(ModelResult first,String firstStats) {
        return receipt(first,firstStats,"OpenCL Adreno")!=null;
    }

    /** Asset comparison keeps the physical projector backend CPU in both arms. */
    public static boolean canCompareArtifacts(ModelResult first,String firstStats) {
        return receipt(first,firstStats,"CPU")!=null;
    }

    public static boolean matchedArtifacts(ModelResult first,String firstStats,ModelResult second,String secondStats) {
        Receipt a=receipt(first,firstStats,"CPU"), b=receipt(second,secondStats,"CPU");
        return a!=null && b!=null && a.prefill==b.prefill && a.audio==b.audio;
    }
    /** Same verified BF16 artifact, CPU first, confirmed Adreno second. */
    public static boolean canCompareBf16Backends(ModelResult first,String firstStats) {
        return receipt(first,firstStats,"CPU")!=null;
    }
    public static boolean matchedBf16Backends(ModelResult first,String firstStats,ModelResult second,String secondStats) {
        return matched(second,secondStats,first,firstStats);
    }
    /** Both arms must have full identical token count, empty KV, fixed seed/context and Hexagon text. */
    public static boolean matched(ModelResult first,String firstStats,ModelResult second,String secondStats) {
        Receipt a=receipt(first,firstStats,"OpenCL Adreno"), b=receipt(second,secondStats,"CPU");
        return a!=null && b!=null && a.prefill==b.prefill && a.audio==b.audio;
    }
}
