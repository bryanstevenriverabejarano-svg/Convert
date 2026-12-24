package salve.core.cognition;

import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import salve.core.ModelResult;
import static org.junit.Assert.*;

public class CognitiveEmptyResultTest {
    private static final String TOOL = "{\"mode\":\"tool\",\"message\":null,\"action\":{\"name\":\"runtime.status\",\"arguments\":{}}}";
    @Test public void emptyDecodeRepairsOnceAndIsNotSuccessUntilTextExists() {
        AtomicInteger calls = new AtomicInteger();
        CognitiveTurn.Outcome result = CognitiveTurn.run((r, repair, n) -> {
            assertEquals(calls.getAndIncrement() == 1, repair);
            return ModelResult.success(repair ? "Hola, aquí estoy." : "", 1);
        }, Collections.emptyMap(), () -> false);
        assertTrue(result.result.isSuccess());
        assertEquals("Hola, aquí estoy.", result.result.getText());
        assertEquals(2, calls.get());
    }

    @Test public void repeatedEmptyNeverCountsAsSuccessOrKeepsRetrying() {
        AtomicInteger calls = new AtomicInteger();
        CognitiveTurn.Outcome result = CognitiveTurn.run((r, repair, n) -> {
            calls.incrementAndGet();
            return ModelResult.success(" ", 1);
        }, Collections.emptyMap(), () -> false);
        assertEquals(2, calls.get());
        assertEquals(ModelResult.Status.EMPTY, result.result.getStatus());
        assertFalse(result.result.isSuccess());
        assertTrue(result.receipts().isEmpty());
    }

    @Test public void emptyAfterToolRepairsWithExistingReceiptWithoutRepeatingAction() {
        AtomicInteger calls = new AtomicInteger(), executions = new AtomicInteger();
        CognitiveTurn.Outcome result = CognitiveTurn.run((r, repair, n) -> {
            switch (calls.incrementAndGet()) {
                case 1: return ModelResult.success(TOOL, 1);
                case 2: return ModelResult.success("", 1);
                case 3:
                    assertTrue(repair);
                    assertEquals(1, r.size());
                    return ModelResult.success(TOOL, 1); // model tries repeating the action
                default:
                    assertEquals(0, n);
                    assertEquals(1, r.size());
                    return ModelResult.success(TOOL, 1); // controller already closed tools
            }
        }, Collections.singletonMap("runtime.status", new CognitiveTurn.Tool("{}", a -> {
            executions.incrementAndGet(); return new CognitiveTurn.Receipt("medido");
        })), () -> false);
        assertEquals(1, executions.get());
        assertEquals(1, result.receipts().size());
        assertFalse(result.result.isSuccess());
        assertTrue(calls.get() <= CognitiveTurn.MAX_INFERENCES);
    }

    @Test public void errorsAndTruncationDoNotAcquireAnEmptyOutputRetry() {
        for (ModelResult failed : new ModelResult[]{
                ModelResult.failure(ModelResult.Status.TIMEOUT, "tiempo", 1),
                ModelResult.failure(ModelResult.Status.CANCELLED, "cancelado", 1),
                ModelResult.failure(ModelResult.Status.ERROR, "motor", 1),
                ModelResult.partial("texto cortado", "límite", 1)}) {
            AtomicInteger calls = new AtomicInteger();
            CognitiveTurn.Outcome result = CognitiveTurn.run((r, repair, n) -> {
                calls.incrementAndGet(); return failed;
            }, Collections.emptyMap(), () -> false);
            assertEquals(1, calls.get());
            assertSame(failed, result.result);
        }
    }

    @Test public void handoffIsPendingAndNeverRetriedAsEmpty() {
        AtomicInteger calls = new AtomicInteger();
        CognitiveTurn.Outcome result = CognitiveTurn.run((r, repair, n) -> {
            calls.incrementAndGet(); return ModelResult.success(TOOL, 1);
        }, Collections.singletonMap("runtime.status", new CognitiveTurn.Tool("{}", a -> CognitiveTurn.Receipt.handoff())), () -> false);
        assertTrue(result.handedOff);
        assertFalse(result.result.isSuccess());
        assertEquals(ModelResult.Status.PENDING, result.result.getStatus());
        assertEquals(1, calls.get());
        assertEquals(ModelResult.Status.PENDING, CognitiveTurn.Outcome.controllerHandoff("runtime.status").result.getStatus());
    }
}
