package salve.avatar;
import org.junit.Test;
import static org.junit.Assert.*;
import static salve.avatar.AvatarWalkCycle.*;
public class AvatarWalkCycleTest {
    @Test public void stanceHasNoWorldSliding(){
        double world=at(0).left.x;
        for(int i=1;i<100;i++){
            double time=PERIOD_SECONDS*STANCE_FRACTION*i/100;
            Foot foot=at(time).left;
            assertTrue(foot.planted);
            assertEquals(world,time*SPEED_PER_HEIGHT+foot.x,1e-12);
            assertEquals(0,foot.lift,1e-12);
        }
    }
    @Test public void atLeastOneFootAlwaysTouchesGround(){
        for(int i=0;i<1000;i++){
            Pose pose=at(PERIOD_SECONDS*i/1000);
            assertTrue(pose.left.planted||pose.right.planted);
            assertTrue(pose.left.lift>=0&&pose.right.lift>=0);
            assertTrue(pose.left.lift<=MAX_LIFT+1e-12&&pose.right.lift<=MAX_LIFT+1e-12);
        }
    }
    @Test public void closedCycleAndSmoothContact(){
        Foot a=at(0).left,b=at(PERIOD_SECONDS).left;
        assertEquals(a.x,b.x,1e-12);assertEquals(a.lift,b.lift,1e-12);
        double t=STANCE_FRACTION*PERIOD_SECONDS,eps=1e-7;
        Foot before=at(t-eps).left,after=at(t+eps).left;
        assertEquals(before.x,after.x,1e-6);assertEquals(0,after.lift,1e-9);
        assertEquals(-SPEED_PER_HEIGHT,(after.x-before.x)/(2*eps),1e-4);
    }
    @Test public void armsOpposeAndNoExaggeratedBounce(){
        for(int i=0;i<100;i++){
            Pose pose=at(PERIOD_SECONDS*i/100);
            assertEquals(0,pose.leftArmDegrees+pose.rightArmDegrees,1e-12);
            assertTrue(Math.abs(pose.leftArmDegrees)<=12+1e-9);
            assertTrue(pose.pelvisLift>=0&&pose.pelvisLift<=.008+1e-9);
        }
    }
}
