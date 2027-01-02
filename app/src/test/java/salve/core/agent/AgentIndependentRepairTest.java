package salve.core.agent;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.junit.Test;
import salve.core.ModelResult;
import static org.junit.Assert.*;

/** Exercises the actual engine with a serialized journal and isolated deterministic fixtures. */
public class AgentIndependentRepairTest {
    private static final String A = "https://example.org/ficha-a";
    private static final String B = "https://example.net/ficha-b";

    private static final class Journal implements AgentEngine.Store {
        String snapshot;
        Journal(String goal) {
            AgentRun run = new AgentRun();
            run.id = "test-run";
            run.goal = goal;
            snapshot = run.encode();
        }
        public AgentRun get(String id) { return AgentRun.decode(snapshot); }
        public AgentRun claim(String id, String owner, long now) {
            AgentRun run = get(id);
            if (!"QUEUED".equals(run.status)) return null;
            run.owner = owner;
            run.status = "RUNNING";
            save(run, now);
            return run;
        }
        public boolean owns(String id, String owner) { return get(id).owner.equals(owner); }
        public boolean save(AgentRun run, long now) { snapshot = run.encode(); return true; }
        public boolean finish(AgentRun run, long now) { return save(run, now); }
        public void release(String id, String owner, long now) {
            AgentRun run = get(id);
            if (!owns(id, owner)) return;
            run.status = "QUEUED";
            run.owner = "";
            save(run, now);
        }
    }

    private static final class Fixtures implements AgentEngine.Tools {
        final List<String> calls = new ArrayList<>();
        public String capabilities(AgentRun run) { return "web.read, math.compute"; }
        public AgentRun.Observation execute(AgentRun run, AgentRun.Pending call, BooleanSupplier stopped) {
            calls.add(call.input);
            if (call.tool.equals("math.compute")) {
                long exact = AgentArithmeticTask.parse(run.goal).calculateLocally();
                return new AgentRun.Observation(call.id, call.tool, "SUCCESS", "RESULTADO_ARITMETICO=" + exact);
            }
            AgentRun.Observation observed = new AgentRun.Observation(call.id, call.tool, "SUCCESS", "Ficha sintética");
            if (call.tool.equals("web.read")) observed.sources.add(call.input);
            return observed;
        }
    }
    private static JsonObject data(String prompt) {
        return JsonParser.parseString(prompt.substring(prompt.indexOf("\nDATOS=") + 7)).getAsJsonObject();
    }
    private static ModelResult tool(String tool, String input) {
        JsonObject decision = new JsonObject();
        decision.addProperty("tool", tool);
        decision.addProperty("input", input);
        return ModelResult.success(decision.toString(), 0);
    }
    private static ModelResult answer(String value, JsonArray observations) {
        JsonObject decision = new JsonObject();
        decision.addProperty("answer", value);
        JsonArray evidence = new JsonArray();
        for (int i = 0; i < observations.size(); i++)
            evidence.add(observations.get(i).getAsJsonObject().get("id").getAsString());
        decision.add("evidence", evidence);
        return ModelResult.success(decision.toString(), 0);
    }
    private static ModelResult pass() {
        return ModelResult.success("{\"verdict\":\"pass\",\"issue\":\"\"}", 0);
    }

    @Test public void fillsMissingSecondReadWithoutRepeatingFirstOrReviewingFalseSuccess() {
        Journal journal = new Journal("Lee " + A + " y " + B);
        Fixtures tools = new Fixtures();
        int[] reviews = {0};
        AgentEngine.Model model = prompt -> {
            JsonObject input = data(prompt);
            JsonArray receipts = input.getAsJsonArray("observaciones");
            if (input.has("respuesta")) {
                reviews[0]++;
                assertEquals(2, receipts.size());
                return pass();
            }
            if (receipts.isEmpty()) return tool("web.read", A);
            if (receipts.size() == 1 && !input.get("correccion").getAsString().isEmpty()) return tool("web.read", B);
            return answer("He leído ambas fichas.", receipts);
        };
        AgentRun result = new AgentEngine(journal, model, tools, () -> 1000).run("test-run", () -> false);
        assertEquals("SUCCEEDED", result.status);
        assertEquals("VERIFIED", result.goalVerification);
        assertEquals(1, result.revisions);
        assertEquals(1, reviews[0]);
        assertEquals(java.util.Arrays.asList(A, B), tools.calls);
        assertEquals(2, result.verificationEvidenceIds.size());
    }

    @Test public void unsupportedClaimStopsAfterTwoRepairsAndNeverBecomesSucceeded() {
        Journal journal = new Journal("Lee " + A + " y " + B);
        Fixtures tools = new Fixtures();
        AgentEngine.Model model = prompt -> {
            JsonObject input = data(prompt);
            assertFalse(input.has("respuesta"));
            JsonArray receipts = input.getAsJsonArray("observaciones");
            return receipts.isEmpty() ? tool("web.read", A) : answer("He leído ambas fichas.", receipts);
        };
        AgentRun result = new AgentEngine(journal, model, tools, () -> 1000).run("test-run", () -> false);
        assertEquals("PARTIAL", result.status);
        assertEquals("PARTIAL", result.goalVerification);
        assertEquals(2, result.revisions);
        assertEquals(java.util.Collections.singletonList(A), tools.calls);
        assertTrue(result.verificationEvidenceIds.isEmpty());
    }

    @Test public void exactTwoOperationAnswerCanBeCorrectedAgainstTheSameLocalReceipt() {
        String goal = "Calcula 18 - (5 * 4)";
        Journal journal = new Journal(goal);
        Fixtures tools = new Fixtures();
        AgentEngine.Model model = prompt -> {
            JsonObject input = data(prompt);
            if (input.has("respuesta")) return pass();
            JsonArray receipts = input.getAsJsonArray("observaciones");
            if (receipts.isEmpty()) return tool("math.compute", goal);
            return answer(input.get("correccion").getAsString().isEmpty() ? "52" : "-2", receipts);
        };
        AgentRun result = new AgentEngine(journal, model, tools, () -> 1000).run("test-run", () -> false);
        assertEquals("VERIFIED", result.goalVerification);
        assertEquals("SUCCEEDED", result.status);
        assertEquals("-2", result.answer);
        assertEquals(1, result.revisions);
        assertEquals(java.util.Collections.singletonList(goal), tools.calls);
    }

    @Test public void interruptedCorrectionResumesWithReceiptsAndOriginalBudget() {
        Journal journal = new Journal("Lee " + A + " y " + B);
        Fixtures tools = new Fixtures();
        java.util.concurrent.atomic.AtomicBoolean stop = new java.util.concurrent.atomic.AtomicBoolean();
        AgentEngine.Model model = prompt -> {
            JsonObject input = data(prompt);
            if (input.has("respuesta")) return pass();
            JsonArray receipts = input.getAsJsonArray("observaciones");
            if (receipts.isEmpty()) return tool("web.read", A);
            if (receipts.size() == 1 && !input.get("correccion").getAsString().isEmpty()) {
                stop.set(true);
                return tool("web.read", B);
            }
            return answer("He leído ambas fichas.", receipts);
        };
        AgentRun paused = new AgentEngine(journal, model, tools, () -> 1000).run("test-run", stop::get);
        assertEquals("QUEUED", paused.status);
        assertEquals(1, paused.revisions);
        assertEquals(1, paused.observations.size());
        assertTrue(paused.answer.isEmpty());
        assertEquals(java.util.Collections.singletonList(A), tools.calls);
        AgentEngine.Model resume = prompt -> {
            JsonObject input = data(prompt);
            if (input.has("respuesta")) return pass();
            JsonArray receipts = input.getAsJsonArray("observaciones");
            return receipts.size() == 1 ? tool("web.read", B) : answer("He leído ambas fichas.", receipts);
        };
        AgentRun done = new AgentEngine(journal, resume, tools, () -> 1001).run("test-run", () -> false);
        assertEquals("SUCCEEDED", done.status);
        assertEquals("VERIFIED", done.goalVerification);
        assertEquals(1, done.revisions);
        assertEquals(java.util.Arrays.asList(A, B), tools.calls);
    }

    @Test public void reviewerCorrectionKeepsLeaseAndUsesExistingReceipt() {
        Journal journal = new Journal("Resume la ficha local");
        Fixtures tools = new Fixtures();
        int[] reviews = {0};
        AgentEngine.Model model = prompt -> {
            JsonObject input = data(prompt);
            JsonArray receipts = input.getAsJsonArray("observaciones");
            if (input.has("respuesta")) {
                if (reviews[0]++ == 0) return revise();
                assertEquals("Resumen corregido", input.get("respuesta").getAsString());
                return pass();
            }
            if (receipts.isEmpty()) return tool("memory.lookup", "ficha");
            String correction = input.get("correccion").getAsString();
            if (!correction.isEmpty()) assertEquals("Aclara el resultado.", correction);
            return answer(correction.isEmpty() ? "Primer borrador" : "Resumen corregido", receipts);
        };
        AgentRun result = new AgentEngine(journal, model, tools, () -> 1000).run("test-run", () -> false);
        assertEquals("SUCCEEDED", result.status);
        assertEquals("Resumen corregido", result.answer);
        assertEquals(1, result.revisions);
        assertEquals(2, reviews[0]);
        assertEquals(java.util.Collections.singletonList("ficha"), tools.calls);
    }

    @Test public void interruptionDuringReviewerCorrectionPreservesFeedbackAndReceipt() {
        Journal journal = new Journal("Resume la ficha local");
        Fixtures tools = new Fixtures();
        java.util.concurrent.atomic.AtomicBoolean stop = new java.util.concurrent.atomic.AtomicBoolean();
        AgentEngine.Model model = prompt -> {
            JsonObject input = data(prompt);
            JsonArray receipts = input.getAsJsonArray("observaciones");
            if (input.has("respuesta")) return revise();
            if (receipts.isEmpty()) return tool("memory.lookup", "ficha");
            if (!input.get("correccion").getAsString().isEmpty()) stop.set(true);
            return answer("Primer borrador", receipts);
        };
        AgentRun paused = new AgentEngine(journal, model, tools, () -> 1000).run("test-run", stop::get);
        assertTrue(stop.get()); // An actual interruption, not the reviewer giving up the worker.
        assertEquals("QUEUED", paused.status);
        assertEquals("Aclara el resultado.", paused.feedback);
        assertEquals(1, paused.revisions);
        assertEquals(1, paused.observations.size());
        assertTrue(paused.answer.isEmpty());

        AgentEngine.Model resume = prompt -> {
            JsonObject input = data(prompt);
            if (input.has("respuesta")) return pass();
            assertEquals("Aclara el resultado.", input.get("correccion").getAsString());
            return answer("Resumen corregido", input.getAsJsonArray("observaciones"));
        };
        AgentRun done = new AgentEngine(journal, resume, tools, () -> 1001).run("test-run", () -> false);
        assertEquals("SUCCEEDED", done.status);
        assertEquals("Resumen corregido", done.answer);
        assertEquals(1, done.revisions);
        assertEquals(java.util.Collections.singletonList("ficha"), tools.calls);
    }

    @Test public void persistentReviewerRejectionStopsAfterTwoCorrections() {
        Journal journal = new Journal("Resume la ficha local");
        Fixtures tools = new Fixtures();
        int[] reviews = {0};
        AgentEngine.Model model = prompt -> {
            JsonObject input = data(prompt);
            if (input.has("respuesta")) { reviews[0]++; return revise(); }
            JsonArray receipts = input.getAsJsonArray("observaciones");
            return receipts.isEmpty() ? tool("memory.lookup", "ficha") : answer("Borrador", receipts);
        };
        AgentRun result = new AgentEngine(journal, model, tools, () -> 1000).run("test-run", () -> false);
        assertEquals("PARTIAL", result.status);
        assertEquals(2, result.revisions);
        assertEquals(3, reviews[0]);
        assertEquals(java.util.Collections.singletonList("ficha"), tools.calls);
    }

    @Test public void revisionAtToolLimitCanRewriteButCannotRunAnotherTool() {
        for (boolean triesAnotherTool : new boolean[]{false, true}) {
            Journal journal = new Journal("Resume la ficha local");
            AgentRun queued = journal.get("test-run");
            for (int i = 0; i < AgentEngine.MAX_STEPS; i++)
                queued.observations.add(new AgentRun.Observation("receipt-" + i, "memory.lookup", "SUCCESS", "Ficha"));
            journal.save(queued, 1000);
            Fixtures tools = new Fixtures();
            int[] reviews = {0};
            AgentEngine.Model model = prompt -> {
                JsonObject input = data(prompt);
                if (input.has("respuesta")) return reviews[0]++ == 0 ? revise() : pass();
                boolean correcting = !input.get("correccion").getAsString().isEmpty();
                if (correcting && triesAnotherTool) return tool("memory.lookup", "otra ficha");
                return answer(correcting ? "Resumen corregido" : "Primer borrador",
                        input.getAsJsonArray("observaciones"));
            };
            AgentRun result = new AgentEngine(journal, model, tools, () -> 1000).run("test-run", () -> false);
            assertEquals(triesAnotherTool ? "PARTIAL" : "SUCCEEDED", result.status);
            assertEquals(1, result.revisions);
            assertEquals(AgentEngine.MAX_STEPS, result.observations.size());
            assertTrue(tools.calls.isEmpty());
        }
    }

    @Test public void unavailableModelCompletesExactArithmeticWithOneLocalReceipt() {
        String goal = "Calcula 18 - (5 * 4)";
        Journal journal = new Journal(goal);
        Fixtures tools = new Fixtures();
        AgentRun result = new AgentEngine(journal, prompt -> unavailable(), tools, () -> 1000)
                .run("test-run", () -> false);
        assertEquals("SUCCEEDED", result.status);
        assertEquals("VERIFIED", result.goalVerification);
        assertEquals("-2", result.answer);
        assertEquals(java.util.Collections.singletonList(goal), tools.calls);
        assertEquals(1, result.observations.size());
    }

    @Test public void unavailableModelAfterRestartReusesTheExactPublicReadWithoutAnotherCall() {
        Journal journal = new Journal("Lee " + A);
        Fixtures tools = new Fixtures();
        java.util.concurrent.atomic.AtomicBoolean stop = new java.util.concurrent.atomic.AtomicBoolean();
        AgentEngine.Model model = prompt -> {
            if (data(prompt).getAsJsonArray("observaciones").isEmpty()) return tool("web.read", A);
            stop.set(true);
            return unavailable();
        };
        AgentRun paused = new AgentEngine(journal, model, tools, () -> 1000).run("test-run", stop::get);
        assertEquals("QUEUED", paused.status);
        assertEquals(1, paused.observations.size());
        String originalReceipt = paused.observations.get(0).id;
        AgentRun done = new AgentEngine(journal, prompt -> unavailable(), tools, () -> 1001)
                .run("test-run", () -> false);
        assertEquals("SUCCEEDED", done.status);
        assertEquals("PUBLIC_READ", done.verificationCriterion);
        assertEquals(originalReceipt, done.verificationEvidence);
        assertTrue(done.answer.contains("No generé un resumen"));
        assertEquals(java.util.Collections.singletonList(A), tools.calls);
    }

    @Test public void unavailableModelCannotSubstituteFailedUnrelatedOrIncompleteReads() {
        for (String goal : new String[]{"Lee " + A, "Lee " + A + " y " + B, "Haz un análisis de astronomía"}) {
            Journal journal = new Journal(goal);
            AgentRun queued = journal.get("test-run");
            AgentRun.Observation unrelated = new AgentRun.Observation("receipt", "web.read", "SUCCESS", "Ficha");
            unrelated.fingerprint = AgentExperience.fingerprint("web.read", B);
            unrelated.sources.add(B);
            queued.observations.add(unrelated);
            AgentRun.Observation partial = new AgentRun.Observation("partial", "web.read", "PARTIAL", "Ficha parcial");
            partial.fingerprint = AgentExperience.fingerprint("web.read", A);
            partial.sources.add(A);
            queued.observations.add(partial);
            journal.save(queued, 1000);
            Fixtures tools = new Fixtures();
            AgentRun done = new AgentEngine(journal, prompt -> unavailable(), tools, () -> 1001)
                    .run("test-run", () -> false);
            assertEquals("BLOCKED", done.status);
            assertNotEquals("VERIFIED", done.goalVerification);
            assertTrue(tools.calls.isEmpty()); // No new public read during model fallback.
        }
    }

    @Test public void unavailableReviewerDoesNotLoseAlreadyCheckedArithmetic() {
        String goal = "Calcula 18 - (5 * 4)";
        Journal journal = new Journal(goal);
        Fixtures tools = new Fixtures();
        AgentEngine.Model model = prompt -> {
            JsonObject input = data(prompt);
            JsonArray receipts = input.getAsJsonArray("observaciones");
            if (input.has("respuesta")) return unavailable();
            if (receipts.isEmpty()) return tool("math.compute", goal);
            return answer("-2", receipts);
        };
        AgentRun done = new AgentEngine(journal, model, tools, () -> 1000).run("test-run", () -> false);
        assertEquals("SUCCEEDED", done.status);
        assertEquals("VERIFIED", done.goalVerification);
        assertEquals(java.util.Collections.singletonList(goal), tools.calls);
    }

    private static ModelResult unavailable() {
        return ModelResult.failure(ModelResult.Status.ERROR, "modelo de prueba no disponible", 0);
    }

    private static ModelResult revise() {
        return ModelResult.success("{\"verdict\":\"revise\",\"issue\":\"Aclara el resultado.\"}", 0);
    }

    @Test public void unconfirmedCodeReceiptCannotTriggerNewInvocationId() {
        Journal journal = new Journal("Prueba sintética de cálculo aislado");
        AgentRun initial = journal.get("test-run");
        initial.codeAllowed = true;
        initial.bridge = "https://example.org";
        journal.save(initial, 0);
        int[] calls = {0};
        AgentEngine.Tools tools = new AgentEngine.Tools() {
            public String capabilities(AgentRun run) { return "code.python"; }
            public AgentRun.Observation execute(AgentRun run, AgentRun.Pending call, BooleanSupplier stopped)
                    throws Exception {
                calls[0]++;
                throw new AgentReceiptRecovery.Unconfirmed();
            }
        };
        AgentEngine.Model model = prompt -> tool("code.python", "print(2+2)");
        AgentRun finalRun = new AgentEngine(journal, model, tools, () -> 1000L)
                .run("test-run", () -> false);
        assertEquals(1, calls[0]);
        assertEquals("BLOCKED", finalRun.status);
        assertEquals(1, finalRun.observations.size());
        assertEquals("BLOCKED", finalRun.observations.get(0).status);
        assertFalse(finalRun.observations.get(0).useful());
        assertTrue(finalRun.observations.get(0).text.contains("resultado es desconocido"));
    }
}
