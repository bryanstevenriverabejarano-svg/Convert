package salve.avatar;

import org.junit.Test;
import java.nio.file.*;
import java.security.MessageDigest;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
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
        assertEquals(2299438,Files.size(p));
        assertEquals(AvatarFrontCalibration.SHA256,hash(p));
        JsonObject m=JsonParser.parseString(new String(Files.readAllBytes(asset("manifest.json")),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("sheets");
        JsonObject front=m.getAsJsonObject("base_hd");
        assertEquals(AvatarFrontCalibration.SHA256,front.get("sha256").getAsString());
        assertEquals(0.5f,front.get("anchorX").getAsFloat(),0f);
        assertEquals("121e24f59ec974b5cf03fb980632de78cc1f00ef378a056e969b628f10948c29",front.get("previousSha256").getAsString());
        assertEquals("b2ec3020143d1de8758d4cc6864b7c8ab9ef452616c79ed54ffa0e8bc590180f",hash(asset("base.png")));
        for(int i=2;i<=8;i++){
            String name="view_hd_0"+i;assertEquals(m.getAsJsonObject(name).get("sha256").getAsString(),hash(asset(name+".png")));
        }
        BufferedImage im=ImageIO.read(p.toFile());
        assertEquals(1024,im.getWidth());assertEquals(1536,im.getHeight());assertTrue(im.getColorModel().hasAlpha());
        assertEquals(0,im.getRGB(0,0)>>>24);assertTrue((im.getRGB(512,1535)>>>24)<10);
        int transparent=0,opaque=0;
        for(int y=0;y<im.getHeight();y++)for(int x=0;x<im.getWidth();x++){
            int alpha=im.getRGB(x,y)>>>24;if(alpha==0)transparent++;if(alpha>=240)opaque++;
        }
        assertTrue(transparent>im.getWidth()*im.getHeight()/4);
        assertTrue(opaque>im.getWidth()*im.getHeight()/10);
    }
    @Test public void calibrationGatedOnExactSelectedFront(){
        String h=AvatarFrontCalibration.SHA256;
        assertTrue(AvatarFrontCalibration.applies("realistic","front_v20",h,true));
        assertFalse(AvatarFrontCalibration.applies("realistic_v1","front_v20",h,true));
        assertFalse(AvatarFrontCalibration.applies("realistic","front_v20","another",true));
        assertFalse(AvatarFrontCalibration.applies("realistic","front_v14",h,true));
        assertFalse(AvatarFrontCalibration.applies("realistic","front_v20",h,false));
    }
    @Test public void calibratedRigKeepsAtlasDimensionsAndMesh()throws Exception{
        String raw=new String(Files.readAllBytes(asset("astral.json")),java.nio.charset.StandardCharsets.UTF_8);
        AstralBodyRig orig=AstralBodyRig.parse(raw),actual=AstralBodyRig.parse(raw,true);
        assertEquals(437,actual.eyeLeft);assertEquals(148,actual.eyeTop);
        assertEquals(587,actual.eyeRight);assertEquals(190,actual.eyeBottom);
        assertEquals(477,actual.mouthLeft);assertEquals(196,actual.mouthTop);
        assertEquals(547,actual.mouthRight);assertEquals(236,actual.mouthBottom);
        assertEquals(orig.mouthFrames,actual.mouthFrames);
        assertEquals(orig.vertexCount(),actual.vertexCount());
        assertEquals(orig.cols,actual.cols);assertEquals(orig.rows,actual.rows);
        assertEquals(orig.depthAt(512,768),actual.depthAt(512,768),0f);
        assertEquals(440,orig.eyeLeft);assertEquals(188,orig.mouthTop);
        BufferedImage eyes=ImageIO.read(asset("astral_eyes.png").toFile());
        BufferedImage mouth=ImageIO.read(asset("astral_mouth_b1234.png").toFile());
        assertEquals(actual.eyeRight-actual.eyeLeft,eyes.getWidth());
        assertEquals((actual.eyeBottom-actual.eyeTop)*2,eyes.getHeight());
        assertEquals(actual.mouthRight-actual.mouthLeft,mouth.getWidth());
        assertEquals((actual.mouthBottom-actual.mouthTop)*actual.mouthFrames,mouth.getHeight());
    }
    @Test public void featherKeepsCenterAndRemovesHardEdges(){
        assertEquals(0,AvatarFrontCalibration.eyeAlpha(255,0,20,150,42));
        assertEquals(0,AvatarFrontCalibration.eyeAlpha(255,75,0,150,42));
        assertEquals(123,AvatarFrontCalibration.eyeAlpha(123,75,21,150,42));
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