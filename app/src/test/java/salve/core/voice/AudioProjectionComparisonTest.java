package salve.core.voice;

import org.junit.Test;
import salve.core.ModelResult;
import static org.junit.Assert.*;

public class AudioProjectionComparisonTest {
    private static final String A="NPU Hexagon: leyó 252 tokens (+0 ya en caché) en 1.0 s; escribió 21 en 1.0 s; proyector OpenCL Adreno 0.5 s, decodificación multimedia 0.1 s; tokens AUDIO 76/76, IMAGE 0/0 (decodificados/previstos); orden diagnóstico: texto antes del audio; A/B semilla 12345; contexto 2048; atención audio causal";
    private static final String B=A.replace("OpenCL Adreno 0.5 s","CPU 2.1 s");
    private static final ModelResult OK=ModelResult.success("literal",10).withProvider("NPU Hexagon");

    @Test public void actualAdrenoReceiptAllowsSecondAndMatchedCpuReceiptConfirmsPair() {
        assertTrue(AudioProjectionComparison.canCompare(OK,A));
        assertTrue(AudioProjectionComparison.matched(OK,A,OK,B));
    }
    @Test public void implicitCpuFallbackCannotStartRedundantSecondArm() {
        assertFalse(AudioProjectionComparison.canCompare(OK,B));
        assertFalse(AudioProjectionComparison.matched(OK,B,OK,B));
        assertFalse(AudioProjectionComparison.matched(OK,A,OK,A));
    }
    @Test public void backendChangesFailuresAndStaleOrOrdinaryStatsAreRejected() {
        assertFalse(AudioProjectionComparison.canCompare(OK.withProvider("CPU"),A));
        assertFalse(AudioProjectionComparison.matched(OK,A,OK.withProvider("GPU OpenCL"),B));
        assertFalse(AudioProjectionComparison.canCompare(ModelResult.failure(ModelResult.Status.ERROR,"failed",0),A));
        assertFalse(AudioProjectionComparison.canCompare(OK,A.substring(0,A.indexOf("; A/B semilla"))));
        assertFalse(AudioProjectionComparison.canCompare(OK,null));
    }
    @Test public void noCacheAndSameContextSeedTemplateAndAttentionRequired() {
        assertFalse(AudioProjectionComparison.matched(OK,A,OK,B.replace("+0 ya en caché","+20 ya en caché")));
        assertFalse(AudioProjectionComparison.matched(OK,A,OK,B.replace("2048","4096")));
        assertFalse(AudioProjectionComparison.matched(OK,A,OK,B.replace("12345","54321")));
        assertFalse(AudioProjectionComparison.matched(OK,A,OK,B.replace("texto antes del audio","audio antes del texto")));
        assertFalse(AudioProjectionComparison.matched(OK,A,OK,B.replace("audio causal","audio no causal")));
    }
    @Test public void identicalFullAudioAndPromptTokenCountsRequired() {
        assertFalse(AudioProjectionComparison.matched(OK,A,OK,B.replace("76/76","75/76")));
        assertFalse(AudioProjectionComparison.matched(OK,A,OK,B.replace("76/76","77/77")));
        assertFalse(AudioProjectionComparison.matched(OK,A,OK,B.replace("252 tokens","253 tokens")));
        assertFalse(AudioProjectionComparison.matched(OK,A,OK,B.replace("76/76","0/0")));
        assertFalse(AudioProjectionComparison.matched(OK,A,OK,B.replace("IMAGE 0/0","IMAGE 1/1")));
    }
}
