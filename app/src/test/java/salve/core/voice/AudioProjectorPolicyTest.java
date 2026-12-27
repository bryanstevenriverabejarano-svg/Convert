package salve.core.voice;

import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import salve.core.LocalModelPolicy;
import java.io.File;
import java.io.IOException;
import static org.junit.Assert.*;

public class AudioProjectorPolicyTest {
    @Rule public TemporaryFolder folder=new TemporaryFolder();
    @Test public void e2bAudioUsesOnlyBf16WhileVisionAndE4bRemainOriginal() throws Exception {
        String e2b=LocalModelPolicy.UNCENSORED_E2B,e4b=LocalModelPolicy.UNCENSORED;
        String old=LocalModelPolicy.visionFileFor(e2b),bf16=AudioProjectorArtifact.BF16_FILENAME;
        assertEquals(AudioProjectorArtifact.F16_FILENAME,old);
        assertEquals(e2b,LocalModelPolicy.DEFAULT_DOWNLOAD);
        assertEquals(bf16,AudioProjectorPolicy.chooseAudioPath(e2b,old,bf16,true));
        assertNull(AudioProjectorPolicy.chooseAudioPath(e2b,old,bf16,false));
        assertEquals("e4b-eyes",AudioProjectorPolicy.chooseAudioPath(e4b,"e4b-eyes",bf16,true));
        assertEquals(old,LocalModelPolicy.visionFileFor(e2b));
        File parent=folder.newFolder();
        assertNull(AudioProjectorPolicy.audioPath(e2b,old,parent));
        assertEquals("e4b-eyes",AudioProjectorPolicy.audioPath(e4b,"e4b-eyes",parent));
        assertThrows(IOException.class,()->AudioProjectorArtifact.verifyBf16(AudioProjectorArtifact.bf16File(parent),()->false));
    }
    @Test public void autoDownloadOnlyMissingE2bArtifactWithSpaceIncludingPartResume() {
        long mib=1024L*1024,size=AudioProjectorArtifact.BF16_BYTES;
        String id=LocalModelPolicy.UNCENSORED_E2B;
        assertTrue(AudioProjectorPolicy.shouldDownload(id,false,size+256*mib,0));
        assertFalse(AudioProjectorPolicy.shouldDownload(id,false,size+256*mib-1,0));
        assertTrue(AudioProjectorPolicy.shouldDownload(id,false,256*mib,size));
        assertFalse(AudioProjectorPolicy.shouldDownload(id,true,Long.MAX_VALUE,0));
        assertFalse(AudioProjectorPolicy.shouldDownload(LocalModelPolicy.UNCENSORED,false,Long.MAX_VALUE,0));
        assertFalse(AudioProjectorPolicy.shouldDownload(null,false,Long.MAX_VALUE,0));
    }
    @Test public void normalAudioReceiptConfirmsActualRouteAndCompleteTokens() {
        String stats="NPU Hexagon: leyó 252 tokens; proyector OpenCL Adreno 0.5 s, decodificación multimedia 0.1 s; tokens AUDIO 76/76, IMAGE 0/0 (decodificados/previstos)";
        String receipt=AudioProjectorPolicy.verifiedReceipt(stats,"NPU Hexagon");
        assertTrue(receipt.contains(AudioProjectorArtifact.BF16_SHA));
        assertTrue(receipt.endsWith("proyector OpenCL Adreno"));
        assertTrue(AudioProjectorPolicy.verifiedReceipt(stats.replace("OpenCL Adreno","CPU"),"NPU Hexagon").endsWith("proyector CPU"));
        assertThrows(IllegalArgumentException.class,()->AudioProjectorPolicy.verifiedReceipt(stats.replace("76/76","75/76"),"NPU Hexagon"));
        assertThrows(IllegalArgumentException.class,()->AudioProjectorPolicy.verifiedReceipt(stats.replace("IMAGE 0/0","IMAGE 1/1"),"NPU Hexagon"));
        assertThrows(IllegalArgumentException.class,()->AudioProjectorPolicy.verifiedReceipt(stats.replace("OpenCL Adreno","GPU solicitado"),"NPU Hexagon"));
        assertThrows(IllegalArgumentException.class,()->AudioProjectorPolicy.verifiedReceipt(stats.replace("76/76","0/0"),"NPU Hexagon"));
    }
    @Test public void diagnosticLegacyRequestIsExplicitAndSeparateFromNormalAudio() {
        DirectAudioReadiness.Request normal=new DirectAudioReadiness.Request("E2B","BF16",1,0L);
        DirectAudioReadiness.Request comparison=new DirectAudioReadiness.Request("E2B","F16",1,0L,true);
        assertFalse(normal.legacyComparison()); assertTrue(comparison.legacyComparison());
        assertTrue(normal.matches("E2B","BF16",1)); assertFalse(normal.matches("E2B","F16",1));
        assertTrue(comparison.matches("E2B","F16",1)); assertFalse(comparison.matches("E2B","BF16",1));
        assertFalse(normal.matches("E2B","BF16",2));
    }
}
