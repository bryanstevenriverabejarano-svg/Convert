package salve.core.memory;
import org.junit.Test;
import static org.junit.Assert.*;

public class MapEarFlightTest {
    @Test public void actualReadinessRequiredBeforeStopOrDecode() {
        MapEarFlight f = new MapEarFlight();
        assertFalse(f.requestFinish()); assertFalse(f.startDecode());
        assertTrue(f.startCapture()); assertFalse(f.startCapture());
        assertFalse(f.requestFinish()); assertFalse(f.startDecode());
        assertTrue(f.captureReady()); assertFalse(f.captureReady());
        assertTrue(f.requestFinish()); assertFalse(f.requestFinish());
        assertTrue(f.startDecode()); assertFalse(f.startDecode()); assertTrue(f.allowsResult());
        assertTrue(f.terminate()); assertFalse(f.terminate()); assertFalse(f.allowsResult());
    }
    @Test public void cancellationBeforePreparationCannotOpenMicrophone() {
        MapEarFlight f = new MapEarFlight(); f.cancel();
        assertTrue(f.stopped()); assertFalse(f.startCapture()); assertFalse(f.captureReady());
        assertFalse(f.startDecode()); assertFalse(f.allowsResult());
        assertTrue(f.terminate()); f.cancel(); assertEquals(MapEarFlight.Phase.TERMINATED, f.phase());
    }
    @Test public void cancellationDuringCaptureCannotDeliverLatePcm() {
        MapEarFlight f = new MapEarFlight(); assertTrue(f.startCapture()); f.cancel();
        assertFalse(f.captureReady()); assertFalse(f.requestFinish()); assertFalse(f.startDecode());
        assertTrue(f.terminate()); assertFalse(f.terminate());
    }
    @Test public void cancellationDuringInferenceRejectsLateProposal() {
        MapEarFlight f = new MapEarFlight(); f.startCapture(); f.captureReady(); f.startDecode();
        f.cancel(); assertFalse(f.allowsResult()); assertTrue(f.terminate());
    }
    @Test public void boundedClipCanDecodeAfterReadyWithoutFinishClick() {
        MapEarFlight f = new MapEarFlight(); f.startCapture(); f.captureReady();
        assertTrue(f.startDecode()); assertTrue(f.allowsResult());
    }
    @Test public void terminalResultAndCancellationAreDecidedAtomically() {
        MapEarFlight f = new MapEarFlight(); f.startCapture(); f.captureReady(); f.startDecode();
        f.cancel(); assertEquals(MapEarFlight.Terminal.CANCELLED,f.finish());
        assertEquals(MapEarFlight.Terminal.ALREADY,f.finish());
        MapEarFlight next = new MapEarFlight(); next.startCapture(); next.captureReady(); next.startDecode();
        assertEquals(MapEarFlight.Terminal.RESULT,next.finish());
        next.cancel(); assertEquals(MapEarFlight.Terminal.ALREADY,next.finish());
    }
}
