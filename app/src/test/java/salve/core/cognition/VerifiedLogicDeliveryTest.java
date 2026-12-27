package salve.core.cognition;

import org.junit.Test;
import salve.core.ModelResult;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

/** A receipt from this user turn, not repeated prose, controls finalization. */
public class VerifiedLogicDeliveryTest {
    private static final String SAME = "En un ejemplo ficticio una nota dice que Lidia tiene un libro verde y otra que Lidia no tiene libro verde. Comparten palabras. Basta para dar ambas por ciertas? Explica.";
    private static final String DIFFERENT = "En un ejemplo ficticio una nota dice que Lidia tiene un libro verde y otra que Mario no tiene libro verde. Comparten palabras. Basta para dar ambas por ciertas? Explica.";
    private static final String CALL = "{\"mode\":\"tool\",\"message\":null,\"action\":{\"name\":\"logic.compare\",\"arguments\":{}}}";
    private static final String REPLY = "{\"mode\":\"respond\",\"message\":\"Las dos notas son ciertas.\",\"action\":null}";
    private static String canonical(String input) { return SyntheticContradictionCheck.verifiedReceipt(input); }
    private static CognitiveTurn.Receipt receipt(String request) { return new CognitiveTurn.Receipt(canonical(request)); }

    @Test public void verifiedFallbackEndsOuterReviewWithOriginalExplanationAndSingleAttempt() {
        AtomicInteger explanations = new AtomicInteger();
        String wording = "Las notas hablan de proposiciones diferentes. Necesitamos pruebas para determinar la verdad.";
        CognitiveTurn.Outcome original = CognitiveTurn.controllerLogicFallback(DIFFERENT, receipt(DIFFERENT), prompt -> {
            explanations.incrementAndGet();
            return ModelResult.success(wording, 20).withProvider("Modelo local");
        }, () -> false);
        assertEquals(1, explanations.get());
        assertSame(original, original.finishVerifiedLogic(DIFFERENT));
        assertSame(original, original.finishVerifiedLogic(DIFFERENT)); // even repeated chat checks reuse this result
        assertEquals(1, explanations.get());
        assertEquals(canonical(DIFFERENT), original.verifiedLogicReceipt(DIFFERENT));
        assertTrue(original.result.getText().endsWith(wording));
        assertEquals("Modelo local", original.result.getProvider());
        assertNull(original.finishVerifiedLogic(SAME)); // another relation cannot authorize this receipt
    }

    @Test public void rejectedExplanationStillEndsReviewAndKeepsWholeReceiptEvenWithShortVoiceBudget() {
        AtomicInteger explanations = new AtomicInteger();
        CognitiveTurn.Outcome original = CognitiveTurn.controllerLogicFallback(DIFFERENT, receipt(DIFFERENT), prompt -> {
            explanations.incrementAndGet();
            return ModelResult.success("Las notas se contradicen.", 1);
        }, () -> false);
        assertEquals(1, explanations.get());
        assertSame(original, original.finishVerifiedLogic(DIFFERENT));
        assertEquals(canonical(DIFFERENT), original.logicDisplayWithinBudget(DIFFERENT, 40));
        assertTrue(original.result.getText().contains("nota 2 = ¬Q"));
        assertTrue(original.result.getText().contains("Compartir palabras no verifica ninguna nota; faltan pruebas"));
        assertEquals("rejected", original.receipts().get(0).getAsJsonObject().get("explanation_status").getAsString());
    }

    @Test public void ordinaryToolPathKeepsCanonicalReceiptAndHonestUnverifiedLabelWithoutRerun() {
        AtomicInteger toolCalls = new AtomicInteger(), modelCalls = new AtomicInteger();
        Map<String, CognitiveTurn.Tool> offered = Collections.singletonMap(SyntheticContradictionCheck.TOOL,
                new CognitiveTurn.Tool(SyntheticContradictionCheck.DESCRIPTION, args -> {
                    toolCalls.incrementAndGet(); return receipt(SAME);
                }));
        CognitiveTurn.Outcome original = CognitiveTurn.run((receipts, repair, remaining) -> {
            modelCalls.incrementAndGet();
            return ModelResult.success(receipts.size() == 0 ? CALL : REPLY, 1);
        }, offered, () -> false, SyntheticContradictionCheck.TOOL);
        assertEquals(1, toolCalls.get());
        assertEquals(2, modelCalls.get());
        assertSame(original, original.finishVerifiedLogic(SAME));
        assertTrue(original.result.getText().startsWith(canonical(SAME)));
        assertTrue(original.result.getText().contains("sin verificación adicional"));
        assertEquals(canonical(SAME), original.logicDisplayWithinBudget(SAME, 80));
        assertEquals(1, toolCalls.get());
        assertEquals(2, modelCalls.get());
    }

    @Test public void noModelProseFailedOrMismatchedReceiptCanEndReview() {
        assertNull(CognitiveTurn.Outcome.groundedText(canonical(SAME)).finishVerifiedLogic(SAME));
        Map<String, CognitiveTurn.Tool> wrong = Collections.singletonMap(SyntheticContradictionCheck.TOOL,
                new CognitiveTurn.Tool(SyntheticContradictionCheck.DESCRIPTION, args -> receipt(DIFFERENT)));
        CognitiveTurn.Outcome mismatch = CognitiveTurn.run((receipts, repair, remaining) ->
                ModelResult.success(receipts.size() == 0 ? CALL : REPLY, 1),
                wrong, () -> false, SyntheticContradictionCheck.TOOL);
        assertNull(mismatch.finishVerifiedLogic(SAME));
        assertNull(mismatch.finishVerifiedLogic("Hola"));
        Map<String, CognitiveTurn.Tool> failed = Collections.singletonMap(SyntheticContradictionCheck.TOOL,
                new CognitiveTurn.Tool(SyntheticContradictionCheck.DESCRIPTION, args -> { throw new IllegalArgumentException(); }));
        CognitiveTurn.Outcome rejected = CognitiveTurn.run((receipts, repair, remaining) ->
                ModelResult.success(CALL, 1), failed, () -> false, SyntheticContradictionCheck.TOOL);
        assertNull(rejected.finishVerifiedLogic(SAME));
    }

    @Test public void completedToolReceiptSurvivesModelFailureButNeverRevivesCancelledTurn() {
        Map<String, CognitiveTurn.Tool> offered = Collections.singletonMap(SyntheticContradictionCheck.TOOL,
                new CognitiveTurn.Tool(SyntheticContradictionCheck.DESCRIPTION, args -> receipt(SAME)));
        CognitiveTurn.Outcome failedAfterTool = CognitiveTurn.run((receipts, repair, remaining) ->
                receipts.isEmpty() ? ModelResult.success(CALL, 1)
                        : ModelResult.failure(ModelResult.Status.UNAVAILABLE, "sin explicación", 1),
                offered, () -> false, SyntheticContradictionCheck.TOOL);
        assertFalse(failedAfterTool.result.isSuccess());
        CognitiveTurn.Outcome completed = failedAfterTool.finishVerifiedLogic(SAME);
        assertNotNull(completed);
        assertEquals(canonical(SAME), completed.result.getText());
        assertEquals(failedAfterTool.receipts(), completed.receipts());
        AtomicBoolean stop = new AtomicBoolean();
        CognitiveTurn.Outcome cancelled = CognitiveTurn.run((receipts, repair, remaining) -> {
            if (receipts.size() > 0) stop.set(true);
            return ModelResult.success(receipts.isEmpty() ? CALL : REPLY, 1);
        }, offered, stop::get, SyntheticContradictionCheck.TOOL);
        assertEquals(ModelResult.Status.CANCELLED, cancelled.result.getStatus());
        assertNull(cancelled.finishVerifiedLogic(SAME));
    }
}
