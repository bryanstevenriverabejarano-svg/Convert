package salve.core.memory;
import org.junit.Test;
import static org.junit.Assert.*;
public class MapPrivateWindowPolicyTest {
    @Test public void onlyVisibleVerifiedOwnerMayCaptureTheMap() {
        for(int mask=0;mask<16;mask++) {
            boolean verified=(mask&1)!=0,resumed=(mask&2)!=0,focused=(mask&4)!=0,present=(mask&8)!=0;
            assertEquals("combination "+mask,mask!=15,MapPrivateWindowPolicy.shouldSecure(verified,resumed,focused,present));
        }
    }
    @Test public void lossOfAnyOwnerOrForegroundConditionRestoresProtection() {
        assertFalse(MapPrivateWindowPolicy.shouldSecure(true,true,true,true));
        assertTrue(MapPrivateWindowPolicy.shouldSecure(false,true,true,true));
        assertTrue(MapPrivateWindowPolicy.shouldSecure(true,false,true,true));
        assertTrue(MapPrivateWindowPolicy.shouldSecure(true,true,false,true));
        assertTrue(MapPrivateWindowPolicy.shouldSecure(true,true,true,false));
    }
}
