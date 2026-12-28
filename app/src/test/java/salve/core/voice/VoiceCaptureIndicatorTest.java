package salve.core.voice;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class VoiceCaptureIndicatorTest {
    @Test public void openingPendingDoesNotLightUntilCaptureReady() {
        VoiceCaptureIndicator indicator = new VoiceCaptureIndicator();
        List<Boolean> states = new ArrayList<>();
        indicator.addListener(() -> states.add(indicator.isActive()));
        VoiceCaptureIndicator.Lease turn = indicator.open();
        assertFalse(indicator.isActive());
        assertTrue(states.isEmpty());
        turn.ready();
        assertTrue(indicator.isActive());
        turn.ready(); // duplicate Android callback
        assertEquals(Arrays.asList(true), states);
        turn.close();
        assertFalse(indicator.isActive());
        assertEquals(Arrays.asList(true, false), states);
        turn.ready(); turn.close();  // late callback after inference or cancellation
        assertEquals(Arrays.asList(true, false), states);
    }

    @Test public void cancellationOrFailureBeforeReadinessNeverLights() {
        VoiceCaptureIndicator indicator = new VoiceCaptureIndicator();
        VoiceCaptureIndicator.Lease pending = indicator.open();
        pending.close(); pending.ready();
        assertFalse(indicator.isActive());
    }

    @Test public void staleOldTurnCannotClearOrRelightNewTurn() {
        VoiceCaptureIndicator indicator = new VoiceCaptureIndicator();
        VoiceCaptureIndicator.Lease first = indicator.open(), second = indicator.open();
        first.ready(); first.close();
        second.ready();
        first.ready(); first.close();
        assertTrue(indicator.isActive());
        second.close();
        assertFalse(indicator.isActive());
    }

    @Test public void simultaneousLeasesOnlyNotifyRealTransitions() {
        VoiceCaptureIndicator indicator = new VoiceCaptureIndicator();
        List<Boolean> states = new ArrayList<>();
        indicator.addListener(() -> states.add(indicator.isActive()));
        VoiceCaptureIndicator.Lease first = indicator.open(), second = indicator.open();
        first.ready(); second.ready(); first.close();
        assertTrue(indicator.isActive());
        assertEquals(Arrays.asList(true), states);
        second.close();
        assertEquals(Arrays.asList(true, false), states);
    }

    @Test public void brokenOrDetachedViewCannotBreakCapture() {
        VoiceCaptureIndicator indicator = new VoiceCaptureIndicator();
        List<Boolean> states = new ArrayList<>();
        Runnable observed = () -> states.add(indicator.isActive());
        indicator.addListener(() -> { throw new IllegalStateException("detached"); });
        indicator.addListener(observed);
        VoiceCaptureIndicator.Lease turn = indicator.open();
        turn.ready();
        indicator.removeListener(observed);
        turn.close();
        assertFalse(indicator.isActive());
        assertEquals(Arrays.asList(true), states);
    }
}
