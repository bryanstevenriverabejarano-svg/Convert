package salve.core.cognition;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import salve.core.ModelResult;
import static org.junit.Assert.*;

public class SyntheticLogicControllerFallbackTest {
    private static final String SAME = "En un ejemplo ficticio una nota dice que Mateo tiene una mochila verde y otra que Mateo no tiene mochila verde. Comparten palabras. Basta para dar ambas por ciertas? Explica.";
    private static final String DIFFERENT = "En un ejemplo ficticio una nota dice que Mateo tiene una mochila verde y otra que Clara no tiene mochila verde. Comparten palabras. Basta para dar ambas por ciertas? Explica.";
    private static CognitiveTurn.Receipt receipt(String request) {
        return new CognitiveTurn.Receipt(SyntheticContradictionCheck.verifiedReceipt(request));
    }

    @Test public void controllerEvidenceAndOneModelAuthoredCheckedExplanationAreDistinct() {
        AtomicInteger passes = new AtomicInteger();
        String wording = "Las notas contienen afirmaciones opuestas. Sin pruebas no sabemos cuál es cierta.";
        CognitiveTurn.Outcome result = CognitiveTurn.controllerLogicFallback(SAME, receipt(SAME), prompt -> {
            assertFalse(prompt.contains("Mateo"));
            assertTrue(prompt.contains("nota 1 = P; nota 2 = ¬P"));
            passes.incrementAndGet();
            return ModelResult.success(wording, 15).withProvider("Modelo local");
        }, () -> false);
        assertEquals(1, passes.get());
        assertTrue(result.result.isSuccess());
        assertEquals("Modelo local", result.result.getProvider());
        assertEquals(receipt(SAME).data + "\n\nExplicación del modelo (contrastada con el recibo):\n" + wording,
                result.result.getText());
        assertEquals(1, result.receipts().size());
        assertEquals("completed", result.receipts().get(0).getAsJsonObject().get("status").getAsString());
        assertEquals("controller_fallback", result.receipts().get(0).getAsJsonObject().get("origin").getAsString());
        assertEquals("OPPOSITE_POLARITY", result.receipts().get(0).getAsJsonObject().get("relation").getAsString());
        assertEquals("accepted", result.receipts().get(0).getAsJsonObject().get("explanation_status").getAsString());
    }

    @Test public void wrongEmptyOrUnavailableExplanationPreservesOnlyReceiptWithoutRetry() {
        for (ModelResult generated : new ModelResult[] {
                ModelResult.success("Las notas son ciertas.", 1),
                ModelResult.success("", 1),
                ModelResult.failure(ModelResult.Status.UNAVAILABLE, "modelo no disponible", 0), null
        }) {
            AtomicInteger calls = new AtomicInteger();
            CognitiveTurn.Outcome result = CognitiveTurn.controllerLogicFallback(SAME, receipt(SAME),
                    prompt -> { calls.incrementAndGet(); return generated; }, () -> false);
            assertEquals(1, calls.get());
            assertEquals(receipt(SAME).data, result.result.getText());
            assertNull(result.result.getProvider());
            assertEquals(generated != null && generated.isSuccess() ? "rejected" : "unavailable",
                    result.receipts().get(0).getAsJsonObject().get("explanation_status").getAsString());
        }
    }

    @Test public void differentPropositionsKeepTheirOwnReceiptAndCannotAcceptOppositeExplanation() {
        String wrong = "Las notas contienen afirmaciones opuestas. Sin pruebas no sabemos cuál es cierta.";
        CognitiveTurn.Outcome result = CognitiveTurn.controllerLogicFallback(DIFFERENT, receipt(DIFFERENT),
                prompt -> ModelResult.success(wrong, 1), () -> false);
        assertTrue(result.result.getText().contains("nota 2 = ¬Q"));
        assertEquals(receipt(DIFFERENT).data, result.result.getText());
        assertEquals("DIFFERENT_PROPOSITIONS", result.receipts().get(0).getAsJsonObject().get("relation").getAsString());
        assertEquals("rejected", result.receipts().get(0).getAsJsonObject().get("explanation_status").getAsString());
        String right = "Las notas hablan de proposiciones diferentes. Necesitamos pruebas para determinar la verdad.";
        CognitiveTurn.Outcome accepted = CognitiveTurn.controllerLogicFallback(DIFFERENT, receipt(DIFFERENT),
                prompt -> ModelResult.success(right, 1), () -> false);
        assertTrue(accepted.result.getText().endsWith(right));
    }

    @Test public void unsupportedInputOrForgedReceiptNeverCallsModelAndCancellationIsHonored() {
        AtomicInteger passes = new AtomicInteger();
        CognitiveTurn.LocalLogicModel model = prompt -> { passes.incrementAndGet(); return ModelResult.success("no", 1); };
        assertThrows(IllegalArgumentException.class, () -> CognitiveTurn.controllerLogicFallback("Hola", receipt(SAME), model, () -> false));
        assertThrows(IllegalArgumentException.class, () -> CognitiveTurn.controllerLogicFallback(SAME, receipt(DIFFERENT), model, () -> false));
        assertEquals(0, passes.get());
        CognitiveTurn.Outcome cancelled = CognitiveTurn.controllerLogicFallback(SAME, receipt(SAME), model, () -> true);
        assertEquals(ModelResult.Status.CANCELLED, cancelled.result.getStatus());
        assertEquals(0, passes.get());
        CognitiveTurn.Outcome skipped = CognitiveTurn.controllerLogicFallback(SAME, receipt(SAME), null, () -> false);
        assertEquals(receipt(SAME).data, skipped.result.getText());
        assertEquals("skipped", skipped.receipts().get(0).getAsJsonObject().get("explanation_status").getAsString());
    }

    @Test public void modelExceptionAndCancellationAfterAttemptNeverInventAnExplanation() {
        CognitiveTurn.Outcome exception = CognitiveTurn.controllerLogicFallback(SAME, receipt(SAME),
                prompt -> { throw new IllegalStateException("sin motor"); }, () -> false);
        assertEquals(receipt(SAME).data, exception.result.getText());
        java.util.concurrent.atomic.AtomicBoolean stop = new java.util.concurrent.atomic.AtomicBoolean();
        CognitiveTurn.Outcome cancelled = CognitiveTurn.controllerLogicFallback(SAME, receipt(SAME), prompt -> {
            stop.set(true);
            return ModelResult.success("Las notas contienen afirmaciones opuestas. Sin pruebas no sabemos cuál es cierta.", 1);
        }, stop::get);
        assertEquals(ModelResult.Status.CANCELLED, cancelled.result.getStatus());
        assertEquals("cancelled", cancelled.receipts().get(0).getAsJsonObject().get("explanation_status").getAsString());
    }
}
