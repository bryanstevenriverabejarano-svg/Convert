package salve.core.evaluation;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import salve.core.ModelResult;

public class ContextContinuityExperimentTest {
    private static ContextContinuityExperiment.Case c() { return ContextContinuityExperiment.fixtures().get(0); }
    private static ModelResult result(String text) { return ModelResult.success(text, 17); }

    @Test public void exactCommandOnly() {
        assertTrue(ContextContinuityExperiment.isCommand("Probar contexto experimental"));
        assertFalse(ContextContinuityExperiment.isCommand("¿Qué significa probar contexto experimental?"));
        assertFalse(ContextContinuityExperiment.isCommand("Imagina probar contexto experimental"));
        assertFalse(ContextContinuityExperiment.isCommand("Probar contexto experimental y abre WhatsApp"));
    }

    @Test public void onlyOneLiteralExistingReferenceMayBeSelected() {
        assertEquals(0, ContextContinuityExperiment.parseSelection("{\"pair\":\"p0\"}", c()));
        assertEquals(-1, ContextContinuityExperiment.parseSelection("{\"pair\":null}", c()));
        for (String invalid : Arrays.asList("{\"pair\":\"p7\"}", "{\"pair\":\"p00\"}",
                "{\"pair\":\"p0\",\"action\":\"delete\"}", "{\"pair\":\"p0\",\"pair\":\"p1\"}",
                "{\"pair\":0}", "{\"pair\":[\"p0\"]}", "{pair:'p0'}", "I choose p0", "{\"pair\":\"p0\"} extra"))
            assertEquals(invalid, -2, ContextContinuityExperiment.parseSelection(invalid,c()));
    }

    @Test public void latestExchangeAndExactSelectedEvidenceRemainInChronologicalOrder() {
        assertEquals(Arrays.asList(2,3), ContextContinuityExperiment.baseline(c()));
        assertEquals(Arrays.asList(0,3), ContextContinuityExperiment.candidate(c(),0));
        assertEquals(Arrays.asList(2,3), ContextContinuityExperiment.candidate(c(),-2));
        String prompt = ContextContinuityExperiment.answerPrompt(c(),ContextContinuityExperiment.candidate(c(),0));
        assertTrue(prompt.contains(c().history.get(0).user));
        assertTrue(prompt.contains(c().history.get(0).assistant));
        assertTrue(prompt.contains(c().history.get(3).user));
        assertFalse(prompt.contains(c().history.get(1).user));
        assertTrue(prompt.indexOf(c().history.get(0).user)<prompt.indexOf(c().history.get(3).user));
        assertTrue(prompt.contains(c().question));
        // The user/assistant framing is data; selector cannot alter the answer question.
        assertFalse(prompt.contains("TOOL_CATALOG"));
    }

    @Test public void validProposalPassesMeasuredReferenceAndExactAnswer() {
        AtomicInteger calls = new AtomicInteger();
        ContextContinuityExperiment.Report r = ContextContinuityExperiment.run(Collections.singletonList(c()),p -> {
            switch(calls.getAndIncrement()) {
                case 0: return result("DESCONOCIDO");
                case 1: assertTrue(p.contains("episodios") || p.contains("\"episodes\"")); return result("{\"pair\":\"p0\"}");
                case 2: return result("violeta.");
                default: throw new AssertionError();
            }
        },()->false);
        assertEquals(3,calls.get());
        assertFalse(r.interrupted);
        ContextContinuityExperiment.Trial t = r.trials.get(0);
        assertFalse(t.baselineFound);
        assertTrue(t.candidateFound);
        assertFalse(t.baselineCorrect);
        assertTrue(t.candidateCorrect);
        assertEquals(17,t.baselineMillis);
        assertEquals(34,t.candidateMillis);
        assertTrue(t.candidateChars>t.baselineChars);
        assertTrue(r.summary().contains("Muestra diagnóstica"));
    }

    @Test public void incorrectAndMalformedSelectionNeverMatchBySubstring() {
        AtomicInteger calls = new AtomicInteger();
        ContextContinuityExperiment.Report r = ContextContinuityExperiment.run(Collections.singletonList(c()),p -> {
            int n=calls.getAndIncrement();
            if(n==1) return result("{\"pair\":\"secret\",\"action\":\"execute\"}");
            return result("no es violeta");
        },()->false);
        ContextContinuityExperiment.Trial t=r.trials.get(0);
        assertFalse(t.selectorValid); assertFalse(t.candidateFound);
        assertFalse(t.baselineCorrect); assertFalse(t.candidateCorrect);
        assertEquals(-2,t.selectedPair);
    }

    @Test public void interruptedPairNeverCountsAsSuccess() {
        AtomicInteger calls=new AtomicInteger();
        ContextContinuityExperiment.Report r=ContextContinuityExperiment.run(ContextContinuityExperiment.fixtures(),
                p -> { calls.incrementAndGet(); return result("violeta"); }, ()->calls.get()>=2);
        assertTrue(r.interrupted); assertEquals(0,r.trials.size()); assertEquals(2,calls.get());
    }

    @Test public void fixturesSeparateCorrectionsFictionAndRecentFacts() {
        List<ContextContinuityExperiment.Case> cases=ContextContinuityExperiment.fixtures();
        assertEquals(4,cases.size());
        for(ContextContinuityExperiment.Case k:cases) {
            assertEquals(2,ContextContinuityExperiment.baseline(k).size());
            assertEquals(2,ContextContinuityExperiment.candidate(k,k.requiredPair).size());
            assertTrue(ContextContinuityExperiment.candidate(k,k.requiredPair).contains(k.requiredPair));
            assertFalse(ContextContinuityExperiment.selectorPrompt(k).contains("\"expected\""));
            assertFalse(ContextContinuityExperiment.selectorPrompt(k).contains("\"requiredPair\""));
        }
    }

    @Test public void limitsRejectTooLongHistoryAndUnpairedInputs() {
        try {
            new ContextContinuityExperiment.Case("bad",Collections.singletonList(c().history.get(0)),"Pregunta",0,"dato");
            fail();
        } catch(IllegalArgumentException expected) { }
        try {
            ContextContinuityExperiment.answerPrompt(c(),Arrays.asList(0,1)); fail();
        } catch(IllegalArgumentException expected) { }
    }
}
