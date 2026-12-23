package salve.core.agent;

import org.junit.Test;
import static org.junit.Assert.*;
import salve.core.identity.SensitiveRequest;
import salve.core.identity.SessionIdentity;
import salve.core.goals.BackgroundWorkGate;

public class AgentAuditRegressionTest {
    private AgentRun run(String goal) { AgentRun r = new AgentRun(); r.id = "audit"; r.goal = goal; return r; }

    @Test public void privateCommandsRequireOwnerButStoppingDoesNot() {
        for (String command : new String[]{"mis planes", "resultado de mi último plan", "reanuda plan 12345678",
                "planifica y ejecuta: comida semanal", "mis vigilancias", "mis tareas", "reanuda tu autonomía"})
            assertTrue(command, SensitiveRequest.needsVerification(command, false));
        assertFalse(AgentCommand.parse("cancela plan 12345678").requiresOwner());
        assertFalse(AgentCommand.parse("cancela vigilancia 12345678").requiresOwner());
        SessionIdentity identity = new SessionIdentity();
        identity.onVoiceSession(100);
        assertFalse(identity.privateAccess(true, 100)); assertFalse(identity.privateAccess(false, 100));
    }

    @Test public void publicSearchUsesOnlyAnExplicitPublicFragment() {
        AgentRun r = run("Organiza mi semana, mi DNI ficticio 12345678");
        assertNotNull(AgentPolicy.denial(r, "web.search", r.goal)); assertNull(AgentPolicy.publicSearchQuery(r));
        r.goal = "busca en internet: Astronomía de Marte";
        assertNull(AgentPolicy.denial(r, "web.search", r.goal)); assertEquals("Astronomía de Marte", AgentPolicy.publicSearchQuery(r));
        assertNotNull(AgentPolicy.denial(r, "web.search", "texto inventado"));
        r.goal = "Clase con internet: mi dirección"; assertNotNull(AgentPolicy.denial(r, "web.search", r.goal));
        r.goal = "Clase con internet: álgebra"; assertEquals("álgebra", AgentPolicy.publicSearchQuery(r));
    }

    @Test public void strictJsonRejectsDuplicateKeysAndTrailingContent() {
        assertThrows(IllegalArgumentException.class, () -> AgentDecision.parse("{\"tool\":\"memory.lookup\",\"tool\":\"web.search\",\"input\":\"x\"}"));
        assertThrows(IllegalArgumentException.class, () -> AgentDecision.parse("{\"tool\":\"memory.lookup\",\"input\":\"x\"}{}"));
        assertEquals("memory.lookup", AgentDecision.parse("{\"tool\":\"memory.lookup\",\"input\":\"x\"}").tool);
    }

    @Test public void earlierErrorDoesNotShadowLaterSuccessfulRead() {
        String url = "https://example.org/a"; AgentRun r = run("Compara " + url + " y https://example.org/b");
        AgentRun.Observation error = new AgentRun.Observation("old", "web.read", "ERROR", "offline");
        error.fingerprint = AgentExperience.fingerprint("web.read", url); r.observations.add(error);
        AgentRun.Observation success = new AgentRun.Observation("new", "web.read", "SUCCESS", "public source");
        success.fingerprint = error.fingerprint; success.sources.add(url); r.observations.add(success);
        assertSame(success, AgentMultiStepVerifier.readReceipt(r, url));
    }

    @Test public void modelReviewedAnswerIsNotAnArchivedFact() {
        AgentRun r = run("Organiza una semana"); r.status = "SUCCEEDED"; r.answer = "Semana terminada.";
        assertFalse(r.archivable()); assertTrue(r.displayStatus().contains("sin verificación"));
    }

    @Test public void continuationIsBoundedAndPreservesReceiptsAndTotalCounters() {
        AgentRun r = run("Organiza una semana"); r.status = "PARTIAL"; r.modelCalls = AgentEngine.MAX_MODEL_CALLS;
        r.observations.add(new AgentRun.Observation("old", "memory.lookup", "SUCCESS", "dato"));
        assertTrue(r.canResume()); r.beginContinuation();
        assertEquals(0, r.stageModelCalls()); assertEquals(0, r.stageObservations());
        assertEquals(AgentEngine.MAX_MODEL_CALLS, r.modelCalls);
        assertEquals(1, AgentRun.decode(r.encode()).observations.size()); assertFalse(r.canResume());
        assertThrows(IllegalStateException.class, r::beginContinuation);
    }

    @Test public void backgroundWorkNeverOverlapsAndConversationBlocksNewWork() {
        BackgroundWorkGate gate = new BackgroundWorkGate();
        assertTrue(gate.tryBackground()); assertFalse(gate.tryBackground());
        gate.beginConversation(); assertTrue(gate.conversationActive());
        gate.endBackground(); assertFalse(gate.tryBackground());
        gate.endConversation(); assertTrue(gate.tryBackground()); gate.endBackground();
    }
    @Test public void threeNewReadTargetsRequireThreeDistinctCitations() {
        String a = "https://example.org/new-x", b = "https://example.net/new-y", c = "https://example.edu/new-z";
        AgentRun r = run("Lee " + a + " y " + b + " y " + c);
        r.answer = "Leídas"; r.status = "SUCCEEDED";
        for (String url : new String[]{a,b,c}) {
            AgentRun.Observation o = new AgentRun.Observation("receipt-" + r.observations.size(), "web.read", "SUCCESS", "Fuente pública");
            o.fingerprint = AgentExperience.fingerprint("web.read", url); o.sources.add(url); r.observations.add(o);
            if (!url.equals(c)) r.evidence.add(o.id);
        }
        assertEquals(AgentGoalVerifier.Verdict.PARTIAL, AgentGoalVerifier.evaluate(r).verdict);
        r.evidence.add(r.observations.get(2).id);
        AgentGoalVerifier.Result verified = AgentGoalVerifier.evaluate(r);
        assertEquals(AgentGoalVerifier.Verdict.VERIFIED, verified.verdict);
        assertEquals(3, verified.evidenceIds.size());
        r.goalVerification = verified.verdict.name(); r.verificationCriterion = verified.criterion;
        r.verificationEvidence = verified.evidenceId; r.verificationEvidenceIds = verified.evidenceIds;
        assertTrue(AgentRun.decode(r.encode()).archivable());
    }
}
