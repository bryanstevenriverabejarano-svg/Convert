package salve.presentation.ui;

import org.junit.Test;
import static org.junit.Assert.*;

public class DownloadBannerVisibilityTest {
    @Test public void oldSuccessDoesNotCoverTheStageAtStartup() {
        DownloadBannerVisibility policy = new DownloadBannerVisibility();
        assertFalse(policy.shouldShow(DownloadBannerVisibility.State.SUCCESS));
        assertFalse(policy.shouldShow(DownloadBannerVisibility.State.SUCCESS));
    }
    @Test public void activeDownloadAndItsFreshCompletionStayVisible() {
        DownloadBannerVisibility policy = new DownloadBannerVisibility();
        assertFalse(policy.shouldShow(DownloadBannerVisibility.State.IDLE));
        assertTrue(policy.shouldShow(DownloadBannerVisibility.State.RUNNING));
        assertTrue(policy.shouldShow(DownloadBannerVisibility.State.RUNNING));
        assertTrue(policy.shouldShow(DownloadBannerVisibility.State.SUCCESS));
        assertFalse(policy.shouldShow(DownloadBannerVisibility.State.SUCCESS));
    }
    @Test public void previousErrorAndRetryAreNotSilenced() {
        DownloadBannerVisibility policy = new DownloadBannerVisibility();
        assertTrue(policy.shouldShow(DownloadBannerVisibility.State.ERROR));
        assertTrue(policy.shouldShow(DownloadBannerVisibility.State.RUNNING));
        assertTrue(policy.shouldShow(DownloadBannerVisibility.State.ERROR));
        assertFalse(policy.shouldShow(DownloadBannerVisibility.State.SUCCESS));
    }
}
