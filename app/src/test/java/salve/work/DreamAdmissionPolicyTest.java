package salve.work;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static salve.work.DreamAdmissionPolicy.Decision.*;

public class DreamAdmissionPolicyTest {
    @Test public void manualRequestDoesNotDisappearWhenConversationStillActive() {
        for (int attempt = 0; attempt < DreamAdmissionPolicy.MAX_RETRIES; attempt++)
            assertEquals(RETRY, DreamAdmissionPolicy.onDeferred(true, false, attempt));
        assertEquals(EXHAUSTED, DreamAdmissionPolicy.onDeferred(true, false, DreamAdmissionPolicy.MAX_RETRIES));
    }
    @Test public void periodicDeferralDoesNotCreateAnotherWorker() {
        assertEquals(SKIP_PERIODIC, DreamAdmissionPolicy.onDeferred(false, false, 0));
        assertEquals(SKIP_PERIODIC, DreamAdmissionPolicy.onDeferred(false, true, 0));
    }
    @Test public void explicitPauseIsRespectedEvenBeforeRetryLimit() {
        assertEquals(PAUSED, DreamAdmissionPolicy.onDeferred(true, true, 0));
        assertEquals(PAUSED, DreamAdmissionPolicy.onDeferred(true, true, 9));
        assertEquals(EXHAUSTED, DreamAdmissionPolicy.onDeferred(true, false, -1));
    }
}
