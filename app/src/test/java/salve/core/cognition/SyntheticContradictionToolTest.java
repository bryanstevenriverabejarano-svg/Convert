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

    @Test public void actualDifferentSubjectMalformedEnvelopeCanRecoverOnlyFromLiteralRequest() {
        String different = "En un ejemplo ficticio una nota dice que Mateo tiene una mochila verde y otra que Clara no tiene mochila verde. Comparten palabras. Basta para dar ambas por ciertas? Explica.";
        AtomicInteger dispatches = new AtomicInteger();
        CognitiveToolCatalog.Dispatch dispatch = (name, args) -> {
            dispatches.incrementAndGet();
            assertEquals(SyntheticContradictionCheck.TOOL, name);
            assertEquals(0, args.size());
            return new CognitiveTurn.Receipt(SyntheticContradictionCheck.verifiedReceipt(different));
        };
        Map<String, CognitiveTurn.Tool> offered = CognitiveToolCatalog.build(different, false, false, false, dispatch);
        String required = ActionToolExpectation.requiredTool(different, offered);
        String invalid = CALL.replace("\"arguments\":{}", "\"arguments\":{\"conclusion\":\"ambas verdaderas\"}");
        CognitiveTurn.Outcome rejected = CognitiveTurn.run((results, repair, remaining) ->
                ModelResult.success(invalid, 1), offered, () -> false, required);
        assertEquals(0, dispatches.get());
        assertTrue(rejected.rejectedBeforeDispatch(SyntheticContradictionCheck.TOOL));
        assertNull(ActionToolExpectation.directFallbackArguments("Hola", required));
        JsonObject fallback = ActionToolExpectation.directFallbackArguments(different, required);
        assertNotNull(fallback);
        assertEquals(0, fallback.size());
        CognitiveTurn.Outcome repaired = CognitiveTurn.controllerLogicFallback(different,
                dispatch.execute(required, fallback), prompt -> ModelResult.success(
                    "Las notas hablan de proposiciones distintas. Sin pruebas no sabemos cuál es cierta.", 1),
                () -> false);
        assertEquals(1, dispatches.get());
        assertTrue(repaired.result.getText().contains("nota 2 = ¬Q"));
        assertTrue(repaired.result.getText().contains("no se demuestra una contradicción directa"));
        assertEquals("controller_fallback", repaired.receipts().get(0).getAsJsonObject().get("origin").getAsString());
        assertEquals("accepted", repaired.receipts().get(0).getAsJsonObject().get("explanation_status").getAsString());
    }

    @Test public void realVerifierExecutionFailureIsNotMarkedAsPreDispatchRejection() {
        AtomicInteger dispatches = new AtomicInteger();
        Map<String, CognitiveTurn.Tool> offered = CognitiveToolCatalog.build(REQUEST, false, false,
                false, (name,args) -> {
                    dispatches.incrementAndGet();
                    throw new IllegalStateException("simulated executor failure");
                });
        CognitiveTurn.Outcome result = CognitiveTurn.run((receipts, repair, remaining) ->
                ModelResult.success(CALL, 1), offered, () -> false,
                ActionToolExpectation.requiredTool(REQUEST, offered));
        assertEquals(1, dispatches.get());
        assertFalse(result.rejectedBeforeDispatch(SyntheticContradictionCheck.TOOL));
    }
}
