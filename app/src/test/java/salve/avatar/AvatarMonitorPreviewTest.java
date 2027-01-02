package salve.avatar;
import org.junit.Test;
import static org.junit.Assert.*;
import static salve.avatar.AvatarGrowthTimeline.Stage;
import static salve.avatar.GrowthGalleryGesture.Result;
public class AvatarMonitorPreviewTest {
 @Test public void visitsFiveStagesWithoutWrapping(){
  AvatarMonitorPreview p=new AvatarMonitorPreview();
  assertEquals(Stage.ADULT,p.stage());assertFalse(p.active());
  assertTrue(p.handle(Result.STAGE_PREVIOUS,true));assertEquals(Stage.TEEN,p.stage());
  assertTrue(p.handle(Result.STAGE_PREVIOUS,true));assertEquals(Stage.CHILD,p.stage());
  assertTrue(p.handle(Result.STAGE_PREVIOUS,true));assertEquals(Stage.INFANT,p.stage());
  assertFalse(p.handle(Result.STAGE_PREVIOUS,true));
  assertTrue(p.handle(Result.STAGE_NEXT,true));assertEquals(Stage.CHILD,p.stage());
  assertTrue(p.handle(Result.STAGE_NEXT,true));assertEquals(Stage.TEEN,p.stage());
  assertTrue(p.handle(Result.STAGE_NEXT,true));assertEquals(Stage.ADULT,p.stage());assertFalse(p.active());
  assertTrue(p.handle(Result.STAGE_NEXT,true));assertEquals(Stage.MATURE_ADULT,p.stage());
  assertFalse(p.handle(Result.STAGE_NEXT,true));
 }
 @Test public void partialChildUsesActualViewsAndResetsAngle(){
  AvatarMonitorPreview p=new AvatarMonitorPreview();p.handle(Result.STAGE_PREVIOUS,true);p.handle(Result.STAGE_PREVIOUS,true);
  p.handle(Result.TURN_NEXT,true);assertEquals(45,AvatarGrowthTurnaround.frame(p.stage(),p.angleIndex()).angle);
  p.handle(Result.TURN_NEXT,true);assertEquals(180,AvatarGrowthTurnaround.frame(p.stage(),p.angleIndex()).angle);
  p.handle(Result.STAGE_PREVIOUS,true);assertEquals(0,p.angleIndex());
 }
 @Test public void liveRotationAndBusyActionsNotReplaced(){
  AvatarMonitorPreview p=new AvatarMonitorPreview();assertFalse(p.handle(Result.TURN_NEXT,true));
  p.handle(Result.STAGE_PREVIOUS,true);assertTrue(p.active());
  p.handle(Result.NONE,false);assertFalse(p.active());
  assertFalse(p.handle(Result.STAGE_PREVIOUS,false));
  assertFalse(AvatarMonitorPreview.eligible(true,false,false,false,false));
  assertFalse(AvatarMonitorPreview.eligible(true,false,true,true,false));
  assertFalse(AvatarMonitorPreview.eligible(true,false,true,false,true));
  assertFalse(AvatarMonitorPreview.eligible(false,false,true,false,false));
  assertFalse(AvatarMonitorPreview.eligible(true,true,true,false,false));
  assertTrue(AvatarMonitorPreview.eligible(true,false,true,false,false));
 }
 @Test public void stagedSizeOrdered(){
  assertTrue(AvatarMonitorPreview.heightRatio(Stage.INFANT)<AvatarMonitorPreview.heightRatio(Stage.CHILD));
  assertTrue(AvatarMonitorPreview.heightRatio(Stage.CHILD)<AvatarMonitorPreview.heightRatio(Stage.TEEN));
  assertTrue(AvatarMonitorPreview.heightRatio(Stage.TEEN)<AvatarMonitorPreview.heightRatio(Stage.ADULT));
 }
}
