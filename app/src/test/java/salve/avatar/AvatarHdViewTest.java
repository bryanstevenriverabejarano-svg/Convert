package salve.avatar;
import org.junit.Test;
import java.util.Set;
import static org.junit.Assert.*;

public class AvatarHdViewTest {
    @Test public void authoredAnglesAreSelectedWithoutMirroringOrReplacingBase(){
        Set<String> sheets=new java.util.HashSet<>(java.util.Arrays.asList("base","views","view_hd_02","view_hd_03","view_hd_06"));
        assertEquals("base",AvatarTurn.viewSheet(0,sheets));
        assertEquals("view_hd_02",AvatarTurn.viewSheet(1,sheets));
        assertEquals("view_hd_03",AvatarTurn.viewSheet(2,sheets));
        assertEquals("view_hd_06",AvatarTurn.viewSheet(5,sheets));
        for(int i:new int[]{3,4,6,7})assertEquals("views",AvatarTurn.viewSheet(i,sheets));
    }
    @Test public void sixAuthoredAnglesChooseExactAngleAndKeepLastFallback(){
        Set<String> sheets=new java.util.HashSet<>(java.util.Arrays.asList("base","views","view_hd_02","view_hd_03","view_hd_04","view_hd_05","view_hd_06","view_hd_07"));
        assertEquals("base",AvatarTurn.viewSheet(0,sheets));
        for(int i=1;i<=6;i++)assertEquals("view_hd_0"+(i+1),AvatarTurn.viewSheet(i,sheets));
        assertEquals("views",AvatarTurn.viewSheet(7,sheets));
        for(int i=8;i<=11;i++)assertEquals("views",AvatarTurn.viewSheet(i,sheets));
    }
    @Test public void limitsBitmapMemoryWhileRetainingDetail(){
        assertEquals(1,AvatarTurn.hdDecodeSample(1365,2048));
        assertEquals(2,AvatarTurn.hdDecodeSample(2048,3072));
        assertEquals(4,AvatarTurn.hdDecodeSample(4096,6144));
        assertEquals(1536,AvatarTurn.hdDisplayHeight(2048));
        assertEquals(1024,AvatarTurn.hdDisplayHeight(1024));
    }
    @Test public void correctedFrontUsesExistingRigOnlyAtExactLogicalSize() {
        assertTrue(AvatarTurn.isAuthoredHd("base_hd"));
        assertTrue(AvatarTurn.isAuthoredHd("view_hd_02"));
        assertFalse(AvatarTurn.isAuthoredHd("base"));
        assertFalse(AvatarTurn.isAuthoredHd("turn_g1"));
        int height=AvatarTurn.hdDisplayHeight(2048);
        int width=Math.round(1365*(height/2048f));
        assertEquals(1024,width);
        assertEquals(1536,height);
        assertTrue(AvatarTurn.compatibleFrontTexture(1024,1536,width,height));
        assertFalse(AvatarTurn.compatibleFrontTexture(1024,1536,832,1248));
        assertFalse(AvatarTurn.compatibleFrontTexture(1024,1536,1023,1536));
        assertFalse(AvatarTurn.compatibleFrontTexture(0,0,0,0));
    }
    @Test public void offsetFootAnchorIsInsideSymmetricSafeEnvelope(){
        assertEquals(1f,AvatarTurn.anchorEnvelope(.5f),.0001f);
        assertEquals(1.1f,AvatarTurn.anchorEnvelope(.55f),.0001f);
        assertEquals(1.1f,AvatarTurn.anchorEnvelope(.45f),.0001f);
    }

    @Test public void eighthAuthoredAngleUsesTheDedicatedHdImageInsteadOfTheOldAtlas() {
        Set<String> sheets=new java.util.HashSet<>(java.util.Arrays.asList(
                "base","views","view_hd_02","view_hd_03","view_hd_04","view_hd_05","view_hd_06","view_hd_07","view_hd_08"));
        assertEquals("view_hd_08", AvatarTurn.viewSheet(7, sheets));
        assertEquals("view_hd_08", AvatarTurn.viewSheet(AvatarTurn.fallback(11), sheets));
        assertEquals("view_hd_02", AvatarTurn.viewSheet(1, sheets));
        assertEquals("base", AvatarTurn.viewSheet(0, sheets));
    }
}
