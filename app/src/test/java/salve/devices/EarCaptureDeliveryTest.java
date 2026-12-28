package salve.devices;

import org.junit.Test;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

public class EarCaptureDeliveryTest {
    @Test public void actualPcmReadyTurnsOnAndStopsBeforeTerminalCallbacks() {
        salve.core.voice.VoiceCaptureIndicator indicator = new salve.core.voice.VoiceCaptureIndicator();
        salve.core.voice.VoiceCaptureIndicator.Lease visual = indicator.open();
        java.util.concurrent.atomic.AtomicInteger reads = new java.util.concurrent.atomic.AtomicInteger();
        EarCapture.Listener listener = new EarCapture.Listener() {
            @Override public void onSpeechStarted() { }
            @Override public void onPhrase(byte[] wav) {
                assertFalse(indicator.isActive()); // no glowing while the caller infers on WAV
                assertNotNull(wav);
            }
            @Override public void onNoSpeech() { fail("unexpected silence"); }
            @Override public void onError(String error) { fail(error); }
        };
        assertFalse(indicator.isActive());
        EarCapture.captureAndDeliver(() -> EarCapture.manualCapture(frame -> {
            int index = reads.getAndIncrement();
            assertEquals(index > 0, indicator.isActive());
            return frame.length;
        }, () -> false, () -> reads.get() >= 10, visual::ready), () -> false, listener, visual);
        assertEquals(10, reads.get());
        assertFalse(indicator.isActive());
    }

    @Test public void terminalFailureAndExceptionClearTheIndicator() {
        salve.core.voice.VoiceCaptureIndicator indicator = new salve.core.voice.VoiceCaptureIndicator();
        salve.core.voice.VoiceCaptureIndicator.Lease visual = indicator.open();
        EarCapture.captureAndDeliver(() -> {
            visual.ready(); return EarCapture.Outcome.error("failure");
        }, () -> false, new EarCapture.Listener() {
            @Override public void onSpeechStarted() { }
            @Override public void onPhrase(byte[] wav) { fail("unexpected phrase"); }
            @Override public void onNoSpeech() { fail("unexpected silence"); }
            @Override public void onError(String error) { assertFalse(indicator.isActive()); }
        }, visual);
        salve.core.voice.VoiceCaptureIndicator.Lease next = indicator.open();
        try {
            EarCapture.captureAndDeliver(() -> {
                next.ready(); throw new IllegalStateException("capture ended");
            }, () -> false, listener(new ArrayList<>()), next);
            fail("exception expected");
        } catch (IllegalStateException expected) { assertFalse(indicator.isActive()); }
    }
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

    @Test public void manualCapturePreservesPausesUntilExplicitFinish() {
        java.util.concurrent.atomic.AtomicInteger frames = new java.util.concurrent.atomic.AtomicInteger();
        EarCapture.Outcome result = EarCapture.manualCapture(frame -> {
            int n = frames.getAndIncrement();
            Arrays.fill(frame, (short)(n < 10 || n >= 100 ? 300 : 0));
            return frame.length;
        }, () -> false, () -> frames.get() >= 120);
        assertNotNull(result.wav);
        assertEquals(44 + 120 * 320 * 2, result.wav.length);
        assertEquals((byte)44, result.wav[44]); // first sample 300, little endian
        assertEquals((byte)0, result.wav[44 + 20 * 320 * 2]); // long silence retained
        assertEquals((byte)44, result.wav[44 + 110 * 320 * 2]); // final speech retained
    }

    @Test public void manualCaptureStopsAtBoundAndCancellationDiscards() {
        java.util.concurrent.atomic.AtomicInteger frames = new java.util.concurrent.atomic.AtomicInteger();
        EarCapture.Outcome result = EarCapture.manualCapture(frame -> {
            frames.incrementAndGet(); return frame.length;
        }, () -> false, () -> false);
        assertEquals(850, frames.get());
        assertEquals(44 + 17 * 16000 * 2, result.wav.length);
        frames.set(0);
        assertNull(EarCapture.manualCapture(frame -> {
            frames.incrementAndGet(); return frame.length;
        }, () -> frames.get() >= 8, () -> false));
    }
    @Test public void manualReadyOnlyAfterFirstValidFrameAndOnce() {
        List<String> events = new ArrayList<>();
        java.util.concurrent.atomic.AtomicInteger reads = new java.util.concurrent.atomic.AtomicInteger();
        EarCapture.Outcome result = EarCapture.manualCapture(frame -> {
            events.add("read");
            reads.incrementAndGet();
            Arrays.fill(frame, (short) 42);
            return frame.length;
        }, () -> false, () -> reads.get() >= 5, () -> events.add("ready"));
        assertNotNull(result.wav);
        assertEquals(Arrays.asList("read", "ready", "read", "read", "read", "read"), events);
        assertEquals((byte)42, result.wav[44]);
    }

    @Test public void failedOrCancelledFirstFrameNeverSignalsReady() {
        List<String> events = new ArrayList<>();
        EarCapture.Outcome failed = EarCapture.manualCapture(frame -> -1,
                () -> false, () -> false, () -> events.add("ready"));
        assertNotNull(failed.error);
        AtomicBoolean cancelled = new AtomicBoolean(false);
        assertNull(EarCapture.manualCapture(frame -> {
            cancelled.set(true);
            return frame.length;
        }, cancelled::get, () -> false, () -> events.add("ready")));
        assertTrue(events.isEmpty());
    }

    @Test public void captureInfoDistinguishesActiveInactiveAndUnknownEffects() {
        EarCapture.CaptureInfo info = new EarCapture.CaptureInfo(EarCapture.Source.COMMUNICATION,
                EarCapture.EffectState.ACTIVE, EarCapture.EffectState.UNKNOWN);
        assertEquals("Fuente: Comunicacion; eco: activo; ruido: no confirmado.", info.summary());
        EarCapture.CaptureInfo baseline = new EarCapture.CaptureInfo(EarCapture.Source.RECOGNITION,
                EarCapture.EffectState.INACTIVE, EarCapture.EffectState.ACTIVE);
        assertEquals("Fuente: Reconocimiento; eco: inactivo; ruido: activo.", baseline.summary());
    }

    private static final class AudioPort implements salve.core.voice.CommunicationAudioSession.Port {
        final List<String> events;
        int mode;
        AudioPort(List<String> events){this.events=events;}
        public int mode(){return mode;}
        public void requestMode(int m){mode=m;events.add("mode:"+m);}
        public int[] outputTypes(){return new int[]{1,2};}
        public int communicationType(){return 2;}
        public int requestSpeaker(){events.add("speaker");return 1;}
        public void releaseSpeaker(){events.add("release-speaker");}
    }
    private static EarCapture.Listener scopedListener(List<String> events) {
        return new EarCapture.Listener() {
            @Override public void onSpeechStarted(){}
            @Override public void onPhrase(byte[] wav){events.add("infer");}
            @Override public void onNoSpeech(){events.add("silence");}
            @Override public void onError(String reason){events.add("error");}
            @Override public void onCaptureCleanup(String info){events.add("cleanup");}
        };
    }
    @Test public void communicationLeaseReleasesBeforeActualDelivery() {
        List<String> events=new ArrayList<>();
        AudioPort port=new AudioPort(events);
        EarCapture.Listener l=scopedListener(events);
        EarCapture.captureAndDeliver(()->EarCapture.communicationCapture(port,true,()->false,session->{
            events.add("capture");
            assertTrue(session.effective());
            return EarCapture.Outcome.phrase(new byte[]{1,2});
        },l),()->false,l);
        assertEquals(Arrays.asList("mode:3","speaker","capture","release-speaker","mode:0","cleanup","infer"),events);
    }
    @Test public void communicationLeaseCancellationAndExternalCallSuppressAudio() {
        List<String> events=new ArrayList<>();
        AudioPort port=new AudioPort(events);
        EarCapture.Listener l=scopedListener(events);
        AtomicBoolean cancelled=new AtomicBoolean(true);
        assertNull(EarCapture.communicationCapture(port,true,cancelled::get,s->{fail("opened microphone");return null;},l));
        assertTrue(events.isEmpty());
        cancelled.set(false);port.mode=2;
        EarCapture.captureAndDeliver(()->EarCapture.communicationCapture(port,true,cancelled::get,s->{fail("joined call");return null;},l),cancelled::get,l);
        assertEquals(Arrays.asList("cleanup","error"),events);
        events.clear();port.mode=0;
        EarCapture.captureAndDeliver(()->EarCapture.communicationCapture(port,false,cancelled::get,s->{
            events.add("capture");cancelled.set(true);return EarCapture.Outcome.phrase(new byte[]{1,2});
        },l),cancelled::get,l);
        assertEquals(Arrays.asList("mode:3","capture","mode:0","cleanup"),events);
    }
    @Test public void communicationModeChangeDiscardsCapturedAudioBeforeInference() {
        List<String> events=new ArrayList<>();
        AudioPort port=new AudioPort(events);
        EarCapture.Listener l=scopedListener(events);
        EarCapture.captureAndDeliver(()->EarCapture.communicationCapture(port,false,()->false,s->{
            events.add("capture");port.mode=2;return EarCapture.Outcome.phrase(new byte[]{1,2});
        },l),()->false,l);
        assertEquals(Arrays.asList("mode:3","capture","mode:0","cleanup","error"),events);
    }
    @Test public void conversationalCaptureBorrowsLeaseExactlyOnceAndKeepsItForReply() {
        List<String> events=new ArrayList<>();AudioPort port=new AudioPort(events);
        EarCapture.Listener l=scopedListener(events);
        try(salve.core.voice.CommunicationAudioSession lease=salve.core.voice.CommunicationAudioSession.enter(port,true)){
            EarCapture.captureAndDeliver(()->EarCapture.borrowedCommunicationCapture(lease,()->false,s->{
                assertSame(lease,s);events.add("record wav");
                return EarCapture.Outcome.phrase(new byte[]{1,2});
            }),()->false,l);
            assertTrue(lease.requested());
            assertEquals(Arrays.asList("mode:3","speaker","record wav","infer"),events);
        }
        assertEquals(Arrays.asList("mode:3","speaker","record wav","infer","release-speaker","mode:0"),events);
    }
    @Test public void borrowedLeaseCannotStartAfterItsOwnerExitsOrAnotherCallTakesOver() {
        List<String> events=new ArrayList<>();AudioPort port=new AudioPort(events);
        salve.core.voice.CommunicationAudioSession lease=salve.core.voice.CommunicationAudioSession.enter(port,true);
        lease.close();
        EarCapture.Outcome denied=EarCapture.borrowedCommunicationCapture(lease,()->false,s->{fail("opened microphone");return null;});
        assertNotNull(denied.error);
        assertNull(EarCapture.borrowedCommunicationCapture(lease,()->true,s->{fail("opened microphone");return null;}));
        try(salve.core.voice.CommunicationAudioSession newLease=salve.core.voice.CommunicationAudioSession.enter(port,false)){
            EarCapture.Outcome discarded=EarCapture.borrowedCommunicationCapture(newLease,()->false,s->{
                port.mode=2;return EarCapture.Outcome.phrase(new byte[]{1,2});
            });
            assertNull(discarded.wav);assertNotNull(discarded.error);
        }
    }
    @Test public void cancelledCaptureWithoutOutcomeDoesNotDispatch() {
        List<String> events = new ArrayList<>();
        EarCapture.captureAndDeliver(() -> null, () -> true, listener(events));
        assertTrue(events.isEmpty());
    }

    @Test public void terminationAlwaysFollowsDeliveryAndIsOnce() {
        List<String> events = new ArrayList<>();
        EarCapture.Listener listener = new EarCapture.Listener() {
            @Override public void onSpeechStarted() {}
            @Override public void onPhrase(byte[] wav) { events.add("infer"); }
            @Override public void onNoSpeech() { events.add("silence"); }
            @Override public void onError(String reason) { events.add("error"); }
            @Override public void onCaptureTerminated() { events.add("terminated"); }
        };
        EarCapture.captureAndDeliver(() -> { events.add("released"); return EarCapture.Outcome.phrase(new byte[]{1,2}); },
                () -> false, listener);
        assertEquals(Arrays.asList("released","infer","terminated"),events);
        events.clear();
        try {
            EarCapture.captureAndDeliver(() -> { throw new IllegalStateException("synthetic capture failure"); }, () -> false, listener);
            fail("exception expected");
        } catch (IllegalStateException expected) { assertEquals(Arrays.asList("terminated"),events); }
    }

    @Test public void cancelledUndeliveredAudioIsWipedAndTerminates() {
        byte[] wav = {1,2,3};
        List<String> events = new ArrayList<>();
        EarCapture.Listener listener = new EarCapture.Listener() {
            @Override public void onSpeechStarted() {}
            @Override public void onPhrase(byte[] wav) { fail("late phrase"); }
            @Override public void onNoSpeech() { fail("late callback"); }
            @Override public void onError(String reason) { fail("late error"); }
            @Override public void onCaptureTerminated() { events.add("terminated"); }
        };
        EarCapture.captureAndDeliver(() -> EarCapture.Outcome.phrase(wav), () -> true, listener);
        assertArrayEquals(new byte[]{0,0,0},wav);
        assertEquals(Arrays.asList("terminated"),events);
        EarCapture.captureAndDeliver(() -> null, () -> true, listener);
        assertEquals(Arrays.asList("terminated","terminated"),events);
    }
}
