package salve.avatar;

import org.junit.Test;
import static org.junit.Assert.*;

public class AvatarManifestationTimelineTest {
    @Test public void visibleSequenceHasPlatformThenBodyThenNoPlatform() {
        AvatarManifestationTimeline t = new AvatarManifestationTimeline();
        assertEquals(0f, t.advance(1000, true, true).reveal, 0f);
        assertEquals(0f, t.advance(1200, true, true).reveal, 0f);
        AvatarManifestationTimeline.Frame at650 = t.advance(1650, true, true);
        assertEquals(1f, at650.platform, 0f);
        assertEquals(0f, at650.reveal, 0f);
        AvatarManifestationTimeline.Frame middle = t.advance(2350, true, true);
        assertTrue(middle.reveal > 0 && middle.reveal < 1);
        assertEquals(1f, t.advance(3000, true, true).reveal, 0f);
        assertTrue(t.advance(3400, true, true).platform < 1f);
        assertNull(t.advance(3600, true, true));
        assertNull(t.advance(10000, true, true));
    }
    @Test public void missingArtworkNeverKeepsScreenBlank() {
        AvatarManifestationTimeline t = new AvatarManifestationTimeline();
        assertEquals(0f, t.advance(50, true, false).reveal, 0f);
        assertNull(t.advance(900, true, false));
        assertNull(t.advance(1000, true, true));
    }
    @Test public void motionOrUserTouchImmediatelyRestoresPortrait() {
        AvatarManifestationTimeline t = new AvatarManifestationTimeline();
        t.advance(0, true, true);
        assertNull(t.advance(300, false, true));
        assertNull(t.advance(400, true, true));
        AvatarManifestationTimeline u = new AvatarManifestationTimeline();
        u.advance(0, true, true);
        u.cancel();
        assertNull(u.advance(700, true, true));
    }
    @Test public void reducedMotionOrNonIdleNeverStarts() {
        AvatarManifestationTimeline t = new AvatarManifestationTimeline();
        assertNull(t.advance(0, false, true));
        assertTrue(t.finished());
    }
    @Test public void assetsChangingDuringEntranceFailOpen() {
        AvatarManifestationTimeline t = new AvatarManifestationTimeline();
        t.advance(0, true, true);
        assertNull(t.advance(1000, true, false));
    }
    @Test public void allTimelineValuesRemainBounded() {
        float previous = 0;
        for (long i = 0; i <= 2600; i += 10) {
            AvatarManifestationTimeline.Frame f = AvatarManifestationTimeline.sample(i);
            assertTrue(f.platform >= 0 && f.platform <= 1);
            assertTrue(f.reveal >= previous && f.reveal <= 1);
            assertTrue(f.energy >= 0 && f.energy <= 1);
            previous = f.reveal;
        }
    }
}
