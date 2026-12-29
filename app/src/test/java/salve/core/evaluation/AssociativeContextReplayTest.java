package salve.core.evaluation;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import salve.core.ModelResult;
import salve.core.evaluation.ContextContinuityExperiment.Case;
import salve.core.evaluation.ContextContinuityExperiment.Exchange;

public class AssociativeContextReplayTest {
    private static ModelResult ok(String s){return ModelResult.success(s,19);}
    @Test public void commandRequiresExplicitExactPhrase() {
        assertTrue(AssociativeContextReplay.isCommand("Probar contexto asociativo"));
        assertTrue(AssociativeContextReplay.isCommand("Probar contexto asociativo."));
        assertFalse(AssociativeContextReplay.isCommand("Quiero probar contexto asociativo y dibujar"));
        assertFalse(AssociativeContextReplay.isCommand("Probar contexto experimental"));
    }
    @Test public void selectionUsesOnlyQuestionAndSourcePairsForAllFixtures() {
        for(AssociativeContextReplay.Fixture f:AssociativeContextReplay.fixtures()) {
            Case c=f.example;
            int selected=AssociativeContextReplay.select(c.history,c.question);
            assertEquals(c.id,c.requiredPair,selected);
            assertTrue(ContextContinuityExperiment.candidate(c,selected).contains(c.history.size()-1));
            // Contradictory test oracle cannot influence selection: it receives neither field.
            Case changed=new Case(c.id,c.history,c.question,(c.requiredPair+1)%c.history.size(),"OTHER");
            assertEquals(selected,AssociativeContextReplay.select(changed.history,changed.question));
        }
    }
    @Test public void noLexicalEvidenceDoesNotInventReference() {
        Case c=AssociativeContextReplay.fixtures().get(0).example;
        assertEquals(-1,AssociativeContextReplay.select(c.history,"¿Cuál es la órbita planetaria?"));
        assertEquals(-1,AssociativeContextReplay.select(c.history,"¿Qué?"));
        assertEquals(-1,AssociativeContextReplay.select(null,c.question));
    }
    @Test public void userEvidenceOutranksAssistantParaphraseAndRecencyOnlyBreaksTie() {
        List<Exchange> h=Arrays.asList(
          new Exchange("La llave es azul.","Entendido."),
          new Exchange("Otro asunto.","La llave es roja."),
          new Exchange("Llueve.","Sí."));
        assertEquals(0,AssociativeContextReplay.select(h,"¿De qué color es la llave?"));
        List<Exchange> correction=Arrays.asList(
          new Exchange("La clave es ALFA.","Bien."),new Exchange("La clave es NERAL.","Bien."),
          new Exchange("Me voy.","Adiós."));
        assertEquals(1,AssociativeContextReplay.select(correction,"¿Cuál es la clave?"));
    }
    @Test public void naturalCompleteAnswerIsSeparateFromStrictAndNegationFails() {
        AssociativeContextReplay.Fixture f=AssociativeContextReplay.fixtures().get(3);
        assertTrue(f.acceptedForm(ok("El examen de física será en mayo.")));
        assertTrue(f.acceptedForm(ok("mayo")));
        assertFalse(f.acceptedForm(ok("El examen de física no será en mayo.")));
        assertFalse(f.acceptedForm(ok("mayo o junio")));
        assertFalse(f.acceptedForm(ok("En mayo y en junio")));
        assertFalse(f.acceptedForm(ModelResult.failure(ModelResult.Status.ERROR,"mayo",0)));
    }
    @Test public void sameModelTwoCallsPerPairAndNoGoldInPrompt() {
        List<AssociativeContextReplay.Fixture> f=AssociativeContextReplay.fixtures();
        AtomicInteger calls=new AtomicInteger();
        AssociativeContextReplay.Result r=AssociativeContextReplay.run(f,p->{
            int i=calls.getAndIncrement();
            assertFalse(p.contains("\"expected\""));assertFalse(p.contains("\"requiredPair\""));
            Case c=f.get(i/2).example;
            boolean candidate=(i/2)%2==0?i%2==1:i%2==0;
            assertEquals(ContextContinuityExperiment.answerPrompt(c,candidate?
                    ContextContinuityExperiment.candidate(c,AssociativeContextReplay.select(c.history,c.question)):
                    ContextContinuityExperiment.baseline(c)),p);
            return ok("DESCONOCIDO");
        },()->false);
        assertEquals(12,calls.get());
        assertEquals(6,r.trials.size());assertFalse(r.interrupted);
        assertEquals(0,r.fallbackCount);
        assertEquals(6,r.trials.stream().filter(t->t.candidateFound).count());
        assertEquals(1,r.trials.stream().filter(t->t.baselineFound).count());
        assertEquals(0,r.candidateAccepted);
    }
    @Test public void interruptedHalfPairDoesNotCount() {
        AtomicInteger calls=new AtomicInteger();
        AssociativeContextReplay.Result r=AssociativeContextReplay.run(AssociativeContextReplay.fixtures(),
                p->{calls.incrementAndGet();return ok("violeta");},()->calls.get()>=1);
        assertTrue(r.interrupted);assertEquals(0,r.trials.size());assertEquals(1,calls.get());
        assertEquals(0,r.baselineAccepted);assertEquals(0,r.candidateAccepted);
    }
    @Test public void naturalFormsReportedWithoutRelaxingOldStrictMetric() {
        AssociativeContextReplay.Fixture f=AssociativeContextReplay.fixtures().get(3);
        AssociativeContextReplay.Result r=AssociativeContextReplay.run(Collections.singletonList(f),
                p->ok("El examen de física será en mayo."),()->false);
        assertFalse(r.trials.get(0).baselineCorrect);assertFalse(r.trials.get(0).candidateCorrect);
        assertEquals(1,r.baselineAccepted);assertEquals(1,r.candidateAccepted);
        assertTrue(r.summary().contains("Exactas o frase completa prevista: 1/1 y 1/1"));
    }
}
