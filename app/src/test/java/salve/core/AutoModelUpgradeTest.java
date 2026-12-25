package salve.core;

import static org.junit.Assert.*;
import org.junit.Test;

public class AutoModelUpgradeTest {
    @Test public void defaultDownloadKeepsUncensoredE2BWithMatchingVisionAndAudio() {
        assertEquals(LocalModelPolicy.UNCENSORED_E2B, LocalModelPolicy.DEFAULT_DOWNLOAD);
        assertEquals(LocalModelPolicy.UNCENSORED_E2B_VISION,
                LocalModelPolicy.visionFor(LocalModelPolicy.DEFAULT_DOWNLOAD));
        assertEquals(LocalModelPolicy.UNCENSORED_E2B_VISION_FILE,
                LocalModelPolicy.visionFileFor(LocalModelPolicy.DEFAULT_DOWNLOAD));
        assertNotEquals(LocalModelPolicy.UNCENSORED_VISION_FILE,
                LocalModelPolicy.visionFileFor(LocalModelPolicy.DEFAULT_DOWNLOAD));
    }
}
