package salve.devices;

import org.junit.Test;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

public class EarCaptureDeliveryTest {
    private static EarCapture.Listener listener(List<String> events) {
        return new EarCapture.Listener() {
            @Override public void onSpeechStarted() { events.add("speech"); }
            @Override public void onPhrase(byte[] wav) {
                assertArrayEquals(new byte[] {1, 2}, wav);
                events.add("inference");
            }
            @Override public void onNoSpeech() { events.add("silence"); }
            @Override public void onError(String error) { events.add(error); }
        };
    }

    @Test public void phraseDispatchedAfterCaptureResourceCloses() {
        List<String> events = new ArrayList<>();
        EarCapture.Listener listener = listener(events);
        EarCapture.captureAndDeliver(() -> {
            events.add("record");
            try {
                listener.onSpeechStarted();
                return EarCapture.Outcome.phrase(new byte[] {1, 2});
            } finally { events.add("release"); }
        }, () -> false, listener);
        assertEquals(Arrays.asList("record", "speech", "release", "inference"), events);
    }

    @Test public void silenceAndFailureDispatchedAfterRelease() {
        List<String> events = new ArrayList<>();
        for (EarCapture.Outcome outcome : Arrays.asList(
                EarCapture.Outcome.noSpeech(), EarCapture.Outcome.error("failure"))) {
            EarCapture.captureAndDeliver(() -> {
                try { return outcome; }
                finally { events.add("release"); }
            }, () -> false, listener(events));
        }
        assertEquals(Arrays.asList("release", "silence", "release", "failure"), events);
    }

    @Test public void cancellationAtReleaseSuppressesLatePhrase() {
        List<String> events = new ArrayList<>();
        AtomicBoolean cancelled = new AtomicBoolean(false);
        EarCapture.captureAndDeliver(() -> {
            try { return EarCapture.Outcome.phrase(new byte[] {1, 2}); }
            finally {
                cancelled.set(true);
                events.add("release");
            }
        }, cancelled::get, listener(events));
        assertEquals(Arrays.asList("release"), events);
    }

    @Test public void cancelledCaptureWithoutOutcomeDoesNotDispatch() {
        List<String> events = new ArrayList<>();
        EarCapture.captureAndDeliver(() -> null, () -> true, listener(events));
        assertTrue(events.isEmpty());
    }
}
