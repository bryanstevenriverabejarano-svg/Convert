package salve.avatar;
import org.junit.Test;
import static org.junit.Assert.*;
import java.io.IOException;
public class AvatarRasterLimitsAuditTest {
 @Test public void actualAtlasDimensionsWithinBudget()throws Exception{
    assertEquals(6*1024*1024L,AvatarRasterLimits.argbBytes(1024,1536,1));
    assertEquals(1536*1024L,AvatarRasterLimits.argbBytes(1024,1536,2));
    assertEquals(3136L*672*4,AvatarRasterLimits.argbBytes(3136,672,1));
    assertEquals(7,AvatarRasterLimits.frames("wake"));assertEquals(8,AvatarRasterLimits.frames("views"));
 }
 @Test public void oversizedInvalidAndMisalignedImagesRejected(){for(int[] a:new int[][]{{0,1,1},{-1,1024,1},{4097,1024,1},{4096,4096,1},{1023,1536,2},{1024,1536,3}}){try{AvatarRasterLimits.argbBytes(a[0],a[1],a[2]);fail();}catch(IOException expected){}}}
 @Test public void frameRegionsStrictlyBounded()throws Exception{
    AvatarRasterLimits.region(0,0,1024,1536,1024,1536);
    for(int[] a:new int[][]{{-1,0,1,1},{0,0,0,1},{0,0,1025,1536}}){try{AvatarRasterLimits.region(a[0],a[1],a[2],a[3],1024,1536);fail();}catch(IOException expected){}}
    try{AvatarRasterLimits.frames("../unknown");fail();}catch(IOException expected){}
 }
 @Test public void nullMotionUsesStaticArt(){
    AvatarState state=new AvatarState();
    assertEquals("base",RealisticSpriteAnimation.select(state,null,0,0,false).sheet);
    state.pose(AvatarState.Pose.KNEELING);
    RealisticSpriteAnimation.Frame f=RealisticSpriteAnimation.select(state,null,0,0,false);
    assertEquals("poses",f.sheet);assertEquals(1,f.index);
 }
 @Test public void sleepCycleWrapsWithoutIntegerSaturation(){
    SleepWakeAnimation.Lying a=SleepWakeAnimation.lying(120.5f);
    assertEquals(2,a.from);assertEquals(0,a.to);assertEquals(.5f/1.5f,a.mix,.0001f);
    SleepWakeAnimation.Lying huge=SleepWakeAnimation.lying(Float.MAX_VALUE);
    assertTrue(huge.from>=0&&huge.from<=2&&huge.to>=0&&huge.to<=2&&huge.mix>=0&&huge.mix<=1);
 }
}
