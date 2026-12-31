package salve.avatar;
import org.junit.Test;
import static org.junit.Assert.*;
public class AvatarLocomotionPreviewTest {
    @Test public void stableAndPreviewUseDifferentDisplacementCycles() {
        AvatarLocomotion original = new AvatarLocomotion(), preview = new AvatarLocomotion();
        original.advance(1000,0f,true);
        preview.advance(1000,0f,true,true);
        original.advance(1100,.024f,true);
        preview.advance(1100,.024f,true,true);
        assertEquals(.24f*(float)(2*Math.PI),original.phase(),.00001f);
        assertEquals(.10f*(float)(2*Math.PI),preview.phase(),.00001f);
    }
    @Test public void noPhantomStepsWhenStopped() {
        AvatarLocomotion p=new AvatarLocomotion();
        p.advance(1000,.1f,true,true);
        p.advance(1100,.12f,true,true);
        float phase=p.phase();
        p.advance(1200,.2f,false,true);
        assertEquals(phase,p.phase(),0f);
    }
    @Test public void legacyOverloadKeepsExistingPhase() {
        AvatarLocomotion a=new AvatarLocomotion(),b=new AvatarLocomotion();
        for(int i=0;i<20;i++){a.advance(1000+i*100,.01f*i,true);b.advance(1000+i*100,.01f*i,true,false);}
        assertEquals(a.phase(),b.phase(),0f);
        assertEquals(a.lift(),b.lift(),0f);
    }
}
