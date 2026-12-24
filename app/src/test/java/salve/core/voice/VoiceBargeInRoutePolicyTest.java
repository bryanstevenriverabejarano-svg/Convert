package salve.core.voice;

import org.junit.Test;
import static org.junit.Assert.*;

/** Integer route classification only; no PCM, microphone or playback. */
public class VoiceBargeInRoutePolicyTest {
    @Test public void mixedUnknownOrMissingRouteNeverAuthorizes() {
        assertFalse(VoiceBargeInRoutePolicy.exactlyOneSupported(null));
        assertFalse(VoiceBargeInRoutePolicy.exactlyOneSupported(new int[0]));
        for (int type : new int[]{1, 2, 8, 27, -1, 99})
            assertFalse(VoiceBargeInRoutePolicy.exactlyOneSupported(new int[]{type}));
        for (int type : new int[]{3, 4, 7, 22, 23, 26}) {
            assertTrue(VoiceBargeInRoutePolicy.exactlyOneSupported(new int[]{type}));
            assertFalse(VoiceBargeInRoutePolicy.exactlyOneSupported(new int[]{2, type}));
            assertFalse(VoiceBargeInRoutePolicy.exactlyOneSupported(new int[]{type, type}));
        }
    }
}
