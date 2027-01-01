package salve.avatar;

import org.junit.Test;
import static org.junit.Assert.*;

public class AvatarStageLayoutTest {
    @Test public void fullArtworkFitsNarrowTallAndLandscapeStagesThroughoutWalking() {
        float[][] sizes = {{280, 420}, {360, 620}, {412, 760}, {760, 220}, {280, 100}, {900, 1000}};
        for (float[] size : sizes) for (float position : new float[]{-1, 0, .3f, .7f, 1, 2}) {
            AvatarStageLayout layout = AvatarStageLayout.fit(size[0], size[1], position);
            assertTrue(layout.floor - layout.height >= 0);
            assertTrue(layout.floor <= size[1]);
            assertTrue(layout.centerX - layout.height * .38f >= 0);
            assertTrue(layout.centerX + layout.height * .38f <= size[0]);
            assertTrue(layout.bedCenterX - 105 * layout.bedScale >= 0);
            assertTrue(layout.bedCenterX + 105 * layout.bedScale <= size[0]);
            assertTrue(layout.floor - 116 * layout.bedScale >= 0);
        }
    }
    @Test public void sleepingSceneStaysVisibleAndMovesAwayFromBottomOfTallPhones() {
        for (float[] size : new float[][]{{280, 100}, {360, 620}, {412, 900}, {760, 220}}) {
            AvatarStageLayout layout = AvatarStageLayout.fit(size[0], size[1], .7f);
            float bedFloor = layout.bedFloor(size[1], true);
            assertTrue(bedFloor - 100 * layout.bedScale >= 0);
            assertTrue(bedFloor + 8 * layout.bedScale <= size[1]);
        }
        AvatarStageLayout tall = AvatarStageLayout.fit(412, 900, .7f);
        assertTrue(tall.bedFloor(900, true) < tall.floor - 150);
    }
    @Test public void phonePortraitGivesCharacterMostOfAvailableHeight() {
        AvatarStageLayout layout = AvatarStageLayout.fit(360, 560, .3f);
        assertTrue(layout.height > 400);
    }
    @Test public void presenceRingsTrackAvatarAndRemainInsideStage() {
        for (float[] size : new float[][]{{280, 100}, {360, 560}, {1080, 1699}, {760, 220}}) {
            for (float position : new float[]{0f, .5f, 1f}) {
                AvatarStageLayout l = AvatarStageLayout.fit(size[0], size[1], position);
                float outer = l.presenceOuterRadius(size[1]);
                assertTrue(outer > 0);
                assertEquals(112f / 152f, l.presenceInnerRadius(size[1]) / outer, .0001f);
                assertEquals(l.centerX, l.presenceCenterX(false), 0);
                assertEquals(l.bedCenterX, l.presenceCenterX(true), 0);
                for (boolean inBed : new boolean[]{false, true}) {
                    float x = l.presenceCenterX(inBed), y = l.presenceCenterY(size[1], inBed);
                    assertTrue(x - outer >= -.001f && x + outer <= size[0] + .001f);
                    assertTrue(y - outer >= -.001f && y + outer <= size[1] + .001f);
                }
            }
        }
        AvatarStageLayout left = AvatarStageLayout.fit(1080, 1699, 0), right = AvatarStageLayout.fit(1080, 1699, 1);
        assertTrue(right.presenceCenterX(false) > left.presenceCenterX(false));
        assertEquals(left.presenceCenterX(true), right.presenceCenterX(true), 0);
        assertEquals(left.floor - .75f * left.height, left.presenceCenterY(1699, false), .01f);
    }
    @Test public void zeroViewportProducesNoCharacter() {
        assertEquals(0, AvatarStageLayout.fit(0, 0, .3f).height, 0);
    }
}
