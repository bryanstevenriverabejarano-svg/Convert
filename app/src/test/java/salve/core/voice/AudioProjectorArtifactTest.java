package salve.core.voice;

import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import salve.core.ModelCatalog;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import static org.junit.Assert.*;

public class AudioProjectorArtifactTest {
    @Rule public TemporaryFolder folder=new TemporaryFolder();

    private static File config(String name) {
        File f=new File("src/main/assets/config",name);
        return f.isFile()?f:new File("app/src/main/assets/config",name);
    }
    @Test public void exactBf16CatalogIsSeparateAndNeverNormalDefault() throws Exception {
        ModelCatalog dedicated=ModelCatalog.read(new FileInputStream(config("audio_projector_diagnostic.json")));
        assertEquals(1,dedicated.getEntries().size());
        assertTrue(AudioProjectorArtifact.catalogMatches(dedicated.findById(AudioProjectorArtifact.ID)));
        ModelCatalog ordinary=ModelCatalog.read(new FileInputStream(config("models_optional.json")));
        assertNull(ordinary.findById(AudioProjectorArtifact.ID));
        File parent=folder.newFolder();
        File file=AudioProjectorArtifact.bf16File(parent);
        assertEquals("audio-diagnostic-projectors",file.getParentFile().getName());
        assertNotEquals(AudioProjectorArtifact.F16_FILENAME,file.getName());
        assertFalse(AudioProjectorArtifact.present(file));
    }
    @Test public void spaceAndRamAdmissionFailClosedAndAllowResume() {
        long mib=1024L*1024, size=AudioProjectorArtifact.BF16_BYTES;
        assertFalse(AudioProjectorArtifact.hasSpace(size+256*mib-1,0));
        assertTrue(AudioProjectorArtifact.hasSpace(size+256*mib,0));
        assertTrue(AudioProjectorArtifact.hasSpace(256*mib,size));
        assertFalse(AudioProjectorArtifact.hasSpace(256*mib-1,size));
        long reserve=768*mib, need=1536*mib+reserve;
        assertFalse(AudioProjectorArtifact.canLoad(0,0,0,true,reserve));
        assertFalse(AudioProjectorArtifact.canLoad(need-1,12*1024*mib,0,false,reserve));
        assertTrue(AudioProjectorArtifact.canLoad(need,12*1024*mib,0,false,reserve));
        assertFalse(AudioProjectorArtifact.canLoad(need,12*1024*mib,0,true,reserve));
        assertFalse(AudioProjectorArtifact.canLoad(need,12*1024*mib,1024*mib,false,reserve));
    }
    private static Map<String,Object> metadata(boolean bf16) {
        Map<String,Object> m=new HashMap<>();
        m.put("general.architecture","clip");
        m.put("general.file_type",bf16?32:1);
        m.put("clip.audio.projector_type","gemma4a");m.put("clip.vision.projector_type","gemma4v");
        m.put("clip.has_audio_encoder",true);m.put("clip.has_vision_encoder",true);
        m.put("clip.audio.projection_dim",1536);m.put("clip.vision.projection_dim",1536);
        m.put("clip.audio.embedding_length",1024);m.put("clip.audio.block_count",12);
        m.put("clip.audio.feed_forward_length",4096);
        m.put("clip.audio.attention.head_count",8);m.put("clip.audio.num_mel_bins",128);
        m.put("clip.vision.embedding_length",768);m.put("clip.vision.block_count",16);
        m.put("clip.vision.feed_forward_length",3072);m.put("clip.vision.attention.head_count",12);
        m.put("clip.vision.image_size",224);m.put("clip.vision.patch_size",16);
        return m;
    }
    private static AudioProjectorArtifact.Header header(boolean bf16) {
        Map<String,AudioProjectorArtifact.Tensor> tensors=new HashMap<>();
        for(int i=0;i<483;i++) tensors.put("weight."+i,
                new AudioProjectorArtifact.Tensor(new long[]{10,20},i<(bf16?247:248)?(bf16?30:1):0));
        if(bf16) for(int i=0;i<928;i++) tensors.put((i<480?"a.":"v.")+"linear."+i+".input_min",
                new AudioProjectorArtifact.Tensor(new long[]{1},0));
        return new AudioProjectorArtifact.Header(metadata(bf16),tensors);
    }
    @Test public void bf16MustContainTheExactAdditionalClippingTensorInventory() {
        AudioProjectorArtifact.Header f16=header(false),bf16=header(true);
        assertTrue(AudioProjectorArtifact.validHeader(f16,false));
        assertTrue(AudioProjectorArtifact.validHeader(bf16,true));
        assertTrue(AudioProjectorArtifact.compatible(f16,bf16));
        bf16.tensors.remove("a.linear.0.input_min");
        bf16.tensors.put("v.unknown.input_min",new AudioProjectorArtifact.Tensor(new long[]{1},0));
        assertFalse(AudioProjectorArtifact.compatible(f16,bf16));
    }
    @Test public void sharedWeightsRequireEqualNamesAndShapesAndCorrectModelDimension() {
        AudioProjectorArtifact.Header f16=header(false),bf16=header(true);
        bf16.tensors.put("weight.0",new AudioProjectorArtifact.Tensor(new long[]{20,10},30));
        assertFalse(AudioProjectorArtifact.compatible(f16,bf16));
        bf16=header(true);
        bf16.metadata.put("clip.audio.projection_dim",2560);
        assertFalse(AudioProjectorArtifact.compatible(f16,bf16));
        bf16=header(true);
        bf16.tensors.remove("weight.0");
        bf16.tensors.put("otherweight",new AudioProjectorArtifact.Tensor(new long[]{10,20},30));
        assertFalse(AudioProjectorArtifact.compatible(f16,bf16));
    }
    private static void string(ByteBuffer b,String s){
        byte[] bytes=s.getBytes(StandardCharsets.UTF_8);b.putLong(bytes.length).put(bytes);
    }
    @Test public void boundedGgufReaderRecognizesMetadataAndRejectsOversizeOrTruncated() throws Exception {
        ByteBuffer b=ByteBuffer.allocate(256).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x46554747).putInt(3).putLong(1).putLong(1);
        string(b,"general.architecture");b.putInt(8);string(b,"clip");
        string(b,"a.blk.0.attn_q.input_max");b.putInt(1).putLong(1).putInt(0).putLong(0);
        byte[] valid=java.util.Arrays.copyOf(b.array(),b.position());
        AudioProjectorArtifact.Header h=AudioProjectorArtifact.readHeader(new ByteArrayInputStream(valid));
        assertEquals("clip",h.metadata.get("general.architecture"));
        assertTrue(h.tensors.containsKey("a.blk.0.attn_q.input_max"));
        assertThrows(IOException.class,()->AudioProjectorArtifact.readHeader(new ByteArrayInputStream(new byte[8])));
        assertThrows(IOException.class,()->AudioProjectorArtifact.readHeader(
                new ByteArrayInputStream(java.util.Arrays.copyOf(valid,valid.length-1))));
        ByteBuffer.wrap(valid).order(ByteOrder.LITTLE_ENDIAN).putLong(8,Long.MAX_VALUE);
        assertThrows(IOException.class,()->AudioProjectorArtifact.readHeader(new ByteArrayInputStream(valid)));
    }
    @Test public void noPartialOrUnverifiedModelCanEnterAComparison() throws Exception {
        File parent=folder.newFolder();
        File bf16=AudioProjectorArtifact.bf16File(parent);
        assertThrows(IOException.class,()->AudioProjectorArtifact.verifyDownloadedHeader(bf16));
        assertThrows(IOException.class,()->AudioProjectorArtifact.verifyPair(
                new File(parent,AudioProjectorArtifact.F16_FILENAME),bf16,()->false));
    }
}
