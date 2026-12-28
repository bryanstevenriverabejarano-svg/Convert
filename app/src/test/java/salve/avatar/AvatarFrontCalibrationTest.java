package salve.avatar;

import org.junit.Test;
import java.nio.file.*;
import java.security.MessageDigest;
import java.nio.ByteBuffer;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import static org.junit.Assert.*;

public class AvatarFrontCalibrationTest {
    private static Path asset(String name) {
        Path p=Paths.get("src/main/assets/avatar/realistic",name);
        return Files.exists(p)?p:Paths.get("app/src/main/assets/avatar/realistic",name);
    }
    private static String hash(Path p)throws Exception{
        byte[] bytes=MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(p));
        StringBuilder s=new StringBuilder();for(byte b:bytes)s.append(String.format("%02x",b&255));return s.toString();
    }
    @Test public void exactApprovedAssetAndRollbackArePreserved()throws Exception{
        Path p=asset("base_hd.png");
        assertEquals(2488793,Files.size(p));
        assertEquals(AvatarFrontCalibration.SHA256,hash(p));
        JsonObject m=JsonParser.parseString(new String(Files.readAllBytes(asset("manifest.json")),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("sheets");
        JsonObject front=m.getAsJsonObject("base_hd");
        assertEquals(AvatarFrontCalibration.SHA256,front.get("sha256").getAsString());
        assertEquals(0.5f,front.get("anchorX").getAsFloat(),0f);
        assertEquals("bda5b05690500cada804ca9ab707c7c23428123b829c3a4621fc5267a26d8d0c",front.get("previousSha256").getAsString());
        assertEquals("b2ec3020143d1de8758d4cc6864b7c8ab9ef452616c79ed54ffa0e8bc590180f",hash(asset("base.png")));
        for(int i=2;i<=8;i++){
            String name="view_hd_0"+i;assertEquals(m.getAsJsonObject(name).get("sha256").getAsString(),hash(asset(name+".png")));
        }
        int[] header=pngHeader(p);
        assertArrayEquals(new int[]{1024,1536,6},header);
        // Pixel alpha and complete PNG decoding are checked by verify_salve_sprites.py.
    }
    private static int[] pngHeader(Path p)throws Exception{
        byte[] raw=Files.readAllBytes(p);
        assertTrue(raw.length>=33);
        ByteBuffer b=ByteBuffer.wrap(raw);
        assertEquals(0x89504e470d0a1a0aL,b.getLong());
        assertEquals(13,b.getInt());assertEquals(0x49484452,b.getInt());
        int w=b.getInt(),h=b.getInt(),depth=b.get()&255,type=b.get()&255;
        assertTrue(w>0&&h>0);assertTrue(depth>0);
        return new int[]{w,h,type};
    }
    @Test public void calibrationGatedOnExactSelectedFront(){
        String h=AvatarFrontCalibration.SHA256;
        assertTrue(AvatarFrontCalibration.applies("realistic","front_original_gaze",h,true));
        assertFalse(AvatarFrontCalibration.applies("realistic_v1","front_original_gaze",h,true));
        assertFalse(AvatarFrontCalibration.applies("realistic","front_original_gaze","another",true));
        assertFalse(AvatarFrontCalibration.applies("realistic","front_v20",h,true));
        assertFalse(AvatarFrontCalibration.applies("realistic","front_original_gaze",h,false));
    }
    @Test public void calibratedRigKeepsAtlasDimensionsAndMesh()throws Exception{
        String raw=new String(Files.readAllBytes(asset("astral.json")),java.nio.charset.StandardCharsets.UTF_8);
        AstralBodyRig orig=AstralBodyRig.parse(raw),actual=AstralBodyRig.parse(raw,true);
        assertEquals(440,actual.eyeLeft);assertEquals(141,actual.eyeTop);
        assertEquals(590,actual.eyeRight);assertEquals(183,actual.eyeBottom);
        assertEquals(477,actual.mouthLeft);assertEquals(190,actual.mouthTop);
        assertEquals(547,actual.mouthRight);assertEquals(230,actual.mouthBottom);
        assertEquals(orig.mouthFrames,actual.mouthFrames);
        assertEquals(orig.vertexCount(),actual.vertexCount());
        assertEquals(orig.cols,actual.cols);assertEquals(orig.rows,actual.rows);
        assertEquals(orig.depthAt(512,768),actual.depthAt(512,768),0f);
        assertEquals(440,orig.eyeLeft);assertEquals(188,orig.mouthTop);
        int[] eyes=pngHeader(asset("astral_eyes.png"));
        int[] mouth=pngHeader(asset("astral_mouth_b1234.png"));
        assertEquals(actual.eyeRight-actual.eyeLeft,eyes[0]);
        assertEquals((actual.eyeBottom-actual.eyeTop)*2,eyes[1]);
        assertEquals(actual.mouthRight-actual.mouthLeft,mouth[0]);
        assertEquals((actual.mouthBottom-actual.mouthTop)*actual.mouthFrames,mouth[1]);
    }
    @Test public void featherKeepsCenterAndRemovesHardEdges(){
        assertEquals(0,AvatarFrontCalibration.eyeAlpha(255,0,20,150,42));
        assertEquals(0,AvatarFrontCalibration.eyeAlpha(255,75,0,150,42));
        assertEquals(0,AvatarFrontCalibration.eyeAlpha(255,75,21,150,42)); // original center fringe
        assertEquals(0,AvatarFrontCalibration.eyeAlpha(255,38,5,150,42)); // original eyebrows
        assertEquals(123,AvatarFrontCalibration.eyeAlpha(123,38,21,150,42));
        assertEquals(123,AvatarFrontCalibration.eyeAlpha(123,112,21,150,42));
        int a=AvatarFrontCalibration.eyeAlpha(255,3,20,150,42);assertTrue(a>0&&a<255);
    }
    @Test public void glowSelectsActualCyanAndExcludesEyesAndTransparentPixels(){
        assertTrue(AvatarFrontCalibration.circuit(0xff00aaff));
        assertFalse(AvatarFrontCalibration.circuit(0x0000aaff));
        assertFalse(AvatarFrontCalibration.circuit(0xffffffff));
        int[] p=new int[100];p[2*10+2]=0xff00aaff;p[7*10+7]=0xff00aaff;p[9]=0x0000aaff;
        int[] m=AvatarFrontCalibration.glowMask(p,10,10,2,2,8,8);
        assertEquals(0,m[22]>>>24);assertEquals(0,m[9]>>>24);
        assertTrue((m[77]>>>24)>0);assertTrue((m[76]>>>24)>0);
        assertEquals(0,m[0]>>>24);
    }
}
