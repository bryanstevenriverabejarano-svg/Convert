package salve.core.voice;

import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import salve.core.ModelResult;
import static org.junit.Assert.*;

public class DirectAudioReadinessTest {
    private static DirectAudioReadiness.State state(boolean resident) {
        return new DirectAudioReadiness.State("gemma-e2b", "mmproj-e2b", 7, true, resident, false, true);
    }
    private static final DirectAudioReadiness.Request REQUEST =
            new DirectAudioReadiness.Request("gemma-e2b", "mmproj-e2b", 7, 1000);

    @Test public void coldSelectionLoadsExactlyOnceBeforeItIsAdmitted() {
        AtomicReference<DirectAudioReadiness.State> current = new AtomicReference<>(state(false));
        AtomicInteger loads = new AtomicInteger();
        ModelResult ready = DirectAudioReadiness.prepare(REQUEST, () -> 1001, () -> false, current::get, () -> {
            assertFalse(current.get().resident);
            loads.incrementAndGet();
            current.set(state(true));
        });
        assertTrue(ready.isSuccess());
        assertEquals(1, loads.get());
    }

    @Test public void residentSelectionNeedsNoLoad() {
        ModelResult ready = DirectAudioReadiness.prepare(REQUEST, () -> 1001, () -> false,
                () -> state(true), () -> fail("Should not load a resident model"));
        assertTrue(ready.isSuccess());
    }

    @Test public void missingCompanionBusyResourcesAndSelectionMismatchRejectBeforeLoad() {
        DirectAudioReadiness.State[] cases = {
                new DirectAudioReadiness.State("gemma-e2b", null, 7, true, false, false, true),
                new DirectAudioReadiness.State("gemma-e2b", "mmproj-e2b", 7, true, false, true, true),
                new DirectAudioReadiness.State("gemma-e2b", "mmproj-e2b", 7, true, false, false, false),
                new DirectAudioReadiness.State("gemma-e4b", "mmproj-e4b", 8, true, false, false, true),
                new DirectAudioReadiness.State("gemma-e2b", "mmproj-e2b", 8, true, false, false, true),
                new DirectAudioReadiness.State("gemma-e2b", "mmproj-e2b", 7, false, false, false, true)
        };
        for (DirectAudioReadiness.State s : cases)
            assertEquals(ModelResult.Status.UNAVAILABLE, DirectAudioReadiness.prepare(REQUEST, () -> 1001,
                    () -> false, () -> s, () -> fail("Ineligible model loaded")).getStatus());
    }

    @Test public void selectedButFailedLoadingNeverAdmitsAudio() {
        ModelResult failed = DirectAudioReadiness.prepare(REQUEST, () -> 1001, () -> false,
                () -> state(false), () -> {});
        assertEquals(ModelResult.Status.UNAVAILABLE, failed.getStatus());
    }

    @Test public void cancelAndTimeLimitBeforeLoadOrAfterNativeReturnsDoNotAdmit() {
        AtomicLong clock = new AtomicLong(1001);
        AtomicBoolean cancelled = new AtomicBoolean(true);
        AtomicReference<DirectAudioReadiness.State> current = new AtomicReference<>(state(false));
        assertEquals(ModelResult.Status.CANCELLED, DirectAudioReadiness.prepare(REQUEST, clock::get, cancelled::get,
                current::get, () -> fail("Cancelled loader")).getStatus());
        cancelled.set(false);
        clock.set(1000 + DirectAudioReadiness.PREPARATION_LIMIT_MS);
        assertEquals(ModelResult.Status.TIMEOUT, DirectAudioReadiness.prepare(REQUEST, clock::get, cancelled::get,
                current::get, () -> fail("Expired loader")).getStatus());
        clock.set(1001);
        assertEquals(ModelResult.Status.TIMEOUT, DirectAudioReadiness.prepare(REQUEST, clock::get, cancelled::get,
                current::get, () -> {
                    current.set(state(true));
                    clock.set(1000 + DirectAudioReadiness.PREPARATION_LIMIT_MS);
                }).getStatus());
        current.set(state(false));
        clock.set(1001);
        assertEquals(ModelResult.Status.CANCELLED, DirectAudioReadiness.prepare(REQUEST, clock::get, cancelled::get,
                current::get, () -> { current.set(state(true)); cancelled.set(true); }).getStatus());
    }

    @Test public void changeOfSelectionOrResourcesWhileLoadingRejectsEvenResidentResult() {
        AtomicReference<DirectAudioReadiness.State> current = new AtomicReference<>(state(false));
        assertEquals(ModelResult.Status.UNAVAILABLE, DirectAudioReadiness.prepare(REQUEST, () -> 1001,
                () -> false, current::get, () -> current.set(new DirectAudioReadiness.State(
                        "gemma-e4b", "mmproj-e4b", 8, true, true, false, true))).getStatus());
        current.set(state(false));
        assertEquals(ModelResult.Status.UNAVAILABLE, DirectAudioReadiness.prepare(REQUEST, () -> 1001,
                () -> false, current::get, () -> current.set(new DirectAudioReadiness.State(
                        "gemma-e2b", "mmproj-e2b", 7, true, true, false, false))).getStatus());
    }

    @Test public void loadFailureIsTypedWithoutLeakingNativeDetails() {
        ModelResult failed = DirectAudioReadiness.prepare(REQUEST, () -> 1001, () -> false,
                () -> state(false), () -> { throw new IllegalStateException("private file name"); });
        assertEquals(ModelResult.Status.ERROR, failed.getStatus());
        assertFalse(failed.getError().contains("private"));
        assertEquals(ModelResult.Status.CANCELLED, DirectAudioReadiness.prepare(REQUEST, () -> 1001, () -> false,
                () -> state(false), () -> { throw new CancellationException(); }).getStatus());
    }
}
