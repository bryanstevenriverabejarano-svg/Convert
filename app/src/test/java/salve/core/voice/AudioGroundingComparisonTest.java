package salve.core.voice;
import org.junit.Test;
import salve.core.ModelResult;
import static org.junit.Assert.*;

public class AudioGroundingComparisonTest {
    private static final String RECEIPT="NPU Hexagon; BF16 oficial ggml-org 2a8538c SHA-256 "+AudioProjectorArtifact.BF16_SHA+"; proyector OpenCL Adreno";
    private static ModelResult result(){return ModelResult.success("Hola",123).withProvider(RECEIPT);}
    private static String stats(String projector,int audio,boolean literal){
        return "NPU Hexagon: leyó 333 tokens (+0 ya en caché) en 1.0 s; escribió 5 en 1.0 s; proyector "+projector
                +" 0.5 s, decodificación multimedia 0.1 s; tokens AUDIO "+audio+"/"+audio+", IMAGE 0/0 (decodificados/previstos)"
                +(literal?"; orden diagnóstico: texto antes del audio":"");
    }
    @Test public void matchesThreeActualRoutesEvenIfPromptTokenCountsDiffer(){
        String legacy=stats("OpenCL Adreno",75,false),isolated=legacy.replace("333","180"),literal=stats("OpenCL Adreno",75,true);
        assertTrue(AudioGroundingComparison.sameConversationRoutes(result(),legacy,result(),isolated));
        assertTrue(AudioGroundingComparison.matched(result(),isolated,result(),literal));
    }
    @Test public void rejectsWrongBackendArtifactOrderCacheOrIncompleteTokens(){
        String legacy=stats("OpenCL Adreno",75,false),literal=stats("OpenCL Adreno",75,true);
        assertFalse(AudioGroundingComparison.matched(result(),legacy,result(),stats("CPU",75,true)));
        assertFalse(AudioGroundingComparison.matched(result(),legacy,result(),stats("OpenCL Adreno",76,true)));
        assertFalse(AudioGroundingComparison.matched(result(),legacy,result(),literal.replace("75/75","74/75")));
        assertFalse(AudioGroundingComparison.matched(result(),legacy,result(),literal.replace("+0","+8")));
        assertFalse(AudioGroundingComparison.matched(result(),legacy,result(),legacy));
        assertFalse(AudioGroundingComparison.matched(ModelResult.success("Hola",123).withProvider("NPU Hexagon"),legacy,result(),literal));
        assertFalse(AudioGroundingComparison.sameConversationRoutes(result(),legacy,result(),literal));
    }
}