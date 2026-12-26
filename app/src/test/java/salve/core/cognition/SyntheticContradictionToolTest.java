package salve.core.cognition;

import com.google.gson.JsonObject;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import salve.core.ModelResult;
import static org.junit.Assert.*;

public class SyntheticContradictionToolTest {
    private static final String REQUEST = "En un ejemplo ficticio una nota dice que Sara tiene una bicicleta roja y otra que Sara no tiene bicicleta roja. Comparten palabras. Basta para dar ambas por ciertas? Explica.";
    private static final String CALL = "{\"mode\":\"tool\",\"message\":null,\"action\":{\"name\":\"logic.compare\",\"arguments\":{}}}";
    private static final String PROSE = "{\"mode\":\"respond\",\"message\":\"Comparten palabras, sí.\",\"action\":null}";
    private static final String EXPLANATION = "{\"mode\":\"respond\",\"message\":\"Una nota afirma la posesión y otra la niega. Necesitamos contexto y pruebas para decidir.\",\"action\":null}";

    @Test public void catalogRequiresOnlyLocalLogicForCompleteFictionalExercise() {
        Map<String, CognitiveTurn.Tool> offered = CognitiveToolCatalog.build(REQUEST, false,
                true, true, (name,args) -> new CognitiveTurn.Receipt("ok"));
        assertEquals(1, offered.size());
        assertTrue(offered.containsKey(SyntheticContradictionCheck.TOOL));
        assertEquals(SyntheticContradictionCheck.TOOL, ActionToolExpectation.requiredTool(REQUEST, offered));
        assertNotNull(ActionToolExpectation.directFallbackArguments(REQUEST, SyntheticContradictionCheck.TOOL));
        assertEquals(0, ActionToolExpectation.directFallbackArguments(REQUEST, SyntheticContradictionCheck.TOOL).size());
        assertTrue(CognitiveToolCatalog.build(REQUEST, true, true, true,
                (name,args) -> new CognitiveTurn.Receipt("ok")).isEmpty());
        String ordinary = "¿Recuerdas si Sara tiene una bicicleta roja?";
        Map<String, CognitiveTurn.Tool> usual = CognitiveToolCatalog.build(ordinary, false,
                true, true, (name,args) -> new CognitiveTurn.Receipt("ok"));
        assertFalse(usual.containsKey(SyntheticContradictionCheck.TOOL));
        assertTrue(usual.containsKey("memory.lookup"));
        assertNull(ActionToolExpectation.directFallbackArguments(ordinary, SyntheticContradictionCheck.TOOL));
    }

    @Test public void wrongProseIsRetriedThenModelExplainsControllerReceipt() {
        AtomicInteger calls = new AtomicInteger(), generated = new AtomicInteger();
        Map<String, CognitiveTurn.Tool> offered = CognitiveToolCatalog.build(REQUEST, false, false,
                false, (name,args) -> {
                    assertEquals(SyntheticContradictionCheck.TOOL, name);
                    assertEquals(0, args.size());
                    calls.incrementAndGet();
                    return new CognitiveTurn.Receipt(SyntheticContradictionCheck.verifiedReceipt(REQUEST));
                });
        String required = ActionToolExpectation.requiredTool(REQUEST, offered);
        CognitiveTurn.Outcome result = CognitiveTurn.run((receipts, repair, remaining) -> {
            int n = generated.getAndIncrement();
            if (n == 0) return ModelResult.success(PROSE, 1);
            if (n == 1) {
                assertTrue(repair);
                return ModelResult.success(CALL, 1);
            }
            assertEquals(1, receipts.size());
            JsonObject receipt = receipts.get(0).getAsJsonObject();
            assertEquals("completed", receipt.get("status").getAsString());
            assertTrue(receipt.get("data").getAsString().contains("P; nota 2 = ¬P"));
            return ModelResult.success(EXPLANATION, 1);
        }, offered, () -> false, required);
        assertEquals(1, calls.get());
        assertEquals(3, generated.get());
        assertTrue(result.result.isSuccess());
        assertEquals(1, result.receipts().size());
        assertTrue(result.result.getText().contains("Comprobación lógica del controlador"));
        assertTrue(result.result.getText().contains("Explicación del modelo (sin verificación adicional)"));
        assertTrue(result.result.getText().contains("Necesitamos contexto y pruebas para decidir."));
    }

    @Test public void modelCannotSubstituteItsOwnClaimsInTheChecker() {
        AtomicInteger calls = new AtomicInteger();
        Map<String, CognitiveTurn.Tool> offered = CognitiveToolCatalog.build(REQUEST, false, false,
                false, (name,args) -> {
                    calls.incrementAndGet();
                    return new CognitiveTurn.Receipt("no");
                });
        String injected = CALL.replace("\"arguments\":{}", "\"arguments\":{\"claim\":\"ambas verdaderas\"}");
        CognitiveTurn.Outcome result = CognitiveTurn.run((receipts, repair, remaining) ->
                ModelResult.success(injected, 1), offered, () -> false,
                ActionToolExpectation.requiredTool(REQUEST, offered));
        assertEquals(0, calls.get());
        assertFalse(result.result.isSuccess());
    }

    @Test public void promptSwitchesFromToolRequestToExplanationOfCompletedReceipt() {
        Map<String, CognitiveTurn.Tool> offered = CognitiveToolCatalog.build(REQUEST, false, false,
                false, (name,args) -> new CognitiveTurn.Receipt("ok"));
        com.google.gson.JsonArray results = new com.google.gson.JsonArray();
        String first = CognitivePrompt.build("", REQUEST, new JsonObject(), "", "",
                java.util.Collections.emptyList(), offered, results, false, 2, 6000);
        assertTrue(first.contains("Primero llama a required_action"));
        JsonObject receipt = new JsonObject();
        receipt.addProperty("name", SyntheticContradictionCheck.TOOL);
        receipt.addProperty("status", "completed");
        receipt.addProperty("data", SyntheticContradictionCheck.verifiedReceipt(REQUEST));
        results.add(receipt);
        String next = CognitivePrompt.build("", REQUEST, new JsonObject(), "", "",
                java.util.Collections.emptyList(), offered, results, true, 1, 6000);
        assertTrue(next.contains("El recibo lógico ya existe"));
        assertTrue(next.contains("usa el recibo lógico ya disponible"));
        assertTrue(next.contains("Incompatibles si describen la misma situación y momento"));
        assertFalse(next.contains("Primero llama a required_action"));
    }
}
