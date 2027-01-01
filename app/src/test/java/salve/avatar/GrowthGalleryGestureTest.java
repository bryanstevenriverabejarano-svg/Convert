package salve.avatar;
import org.junit.Test;
import static org.junit.Assert.*;
import static salve.avatar.GrowthGalleryGesture.Result.*;
public class GrowthGalleryGestureTest {
 @Test public void shortTurnsAndLongSwipesEachDirection(){
  assertEquals(TURN_NEXT,GrowthGalleryGesture.classify(-100,8,900,2.7f));
  assertEquals(TURN_PREVIOUS,GrowthGalleryGesture.classify(100,8,900,2.7f));
  assertEquals(STAGE_NEXT,GrowthGalleryGesture.classify(-500,8,900,2.7f));
  assertEquals(STAGE_PREVIOUS,GrowthGalleryGesture.classify(500,8,900,2.7f));
 }
 @Test public void scrollTapAndDiagonalDoNotChangeStage(){
  assertEquals(VERTICAL,GrowthGalleryGesture.classify(50,600,900,2.7f));
  assertEquals(VERTICAL,GrowthGalleryGesture.classify(500,450,900,2.7f));
  assertEquals(NONE,GrowthGalleryGesture.classify(10,8,900,2.7f));
  assertEquals(NONE,GrowthGalleryGesture.classify(Float.NaN,8,900,2.7f));
 }
 @Test public void clampDoesNotWrapHistoricalStages(){
  assertEquals(0,GrowthGalleryGesture.stage(0,-1,5));
  assertEquals(4,GrowthGalleryGesture.stage(4,1,5));
  assertEquals(3,GrowthGalleryGesture.stage(2,1,5));
  assertEquals(1,GrowthGalleryGesture.stage(2,-1,5));
  assertEquals(4,GrowthGalleryGesture.stage(3,Integer.MAX_VALUE,5));
 }
}
