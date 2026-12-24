package salve.core.conversation;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.*;
import salve.core.ModelResult;
public class Audit06AReviewRegressionTest {
    @Test public void discardedPartNeverSurvivesRetryAndStorageIsBounded() {
        LiveDraft d = new LiveDraft(null, 300);
        d.append("Primera parte.");
        d.nextPart();
        d.append("MARCADOR DESCARTADO.");
        d.restartPart();
        d.append("Segunda parte definitiva.");
        assertEquals("Primera parte.\n\nSegunda parte definitiva.", d.visible());
        for (int i = 0; i < 1000; i++) d.append("abcdefghij");
        assertTrue(d.retained() <= 300 + LiveDraft.HOLD_CHARS);
        d.restart();
        assertEquals("", d.visible());
        assertEquals(0, d.received());
    }
    @Test public void changingAlreadySpokenPrefixInvalidatesStreamingRatherThanSkippingByOffset() {
        LiveDraft d = new LiveDraft(raw -> raw.contains("REVISE") ? "Different prefix. New ending." : raw, 1000);
        d.append("Original prefix. " + String.join("", Collections.nCopies(300, "a")));
        assertNotNull(d.nextSpeech(false));
        d.append("REVISE");
        assertNull(d.nextSpeech(true));
        assertTrue(d.speechInvalidated());
    }
    @Test public void emptyRewriteAndNewMemoryIssueNeverWin() {
        ReplyReviewer.Review original = ReplyReviewer.review("I am glad to see you again today and I hope you are well.", "Hola", Collections.emptyList(), null, true);
        ReplyReviewer.Review empty = ReplyReviewer.review("", "Hola", Collections.emptyList(), null, true);
        assertTrue(empty.needsRewrite());
        assertFalse(ReplyReviewer.better(empty, original));
        ReplyReviewer.Review mistake = ReplyReviewer.review("Hola.", "Hola", Collections.emptyList(), null, true, "Memoria no comprobada");
        assertFalse(ReplyReviewer.better(mistake, original));
    }
    @Test public void codeQuotesAndIdentityStatementsStayIntact() {
        String code = "Código:\n\n```python\n    print(\"Salve puede hacerlo\")\n```";
        assertEquals(code, ReplyStyle.clean(code));
        assertEquals(code, ResponseCritic.firstPerson(code));
        String quote = "Ella dijo: «Salve puede hacerlo».";
        assertEquals(quote, ResponseCritic.firstPerson(quote));
        String label = "Como modelo de lenguaje, tengo limitaciones.";
        assertEquals(label, ReplyStyle.clean(label));
        assertEquals("", ResponseLimiter.limit("😀a", 1));
    }
    @Test public void substantiveRepetitionAndOppositeMeaningAreNotDiscarded() {
        String a = "Puedes tomar el medicamento de acuerdo con la pauta indicada.";
        String b = "No puedes tomar el medicamento de acuerdo con la pauta indicada.";
        assertFalse(ReplyStyle.echoes(b, Collections.singletonList(a)));
        assertFalse(TurnThought.same(TurnThought.key(a), TurnThought.key(b)));
        String answer = a + " Consulta el prospecto.";
        assertEquals(answer, ReplyStyle.dropEchoes(answer, Collections.singletonList(a)));
        assertFalse(ReplyReviewer.review(answer, "Repite exactamente", Collections.singletonList(answer), null, true).repeats);
    }
    @Test public void literalStatementsOfSavingAreNotConfusedWithQuotationsOrDenial() {
        assertTrue(TurnChecks.claimsSaving("He guardado el cuento."));
        assertFalse(TurnChecks.claimsSaving("No he guardado el cuento."));
        assertFalse(TurnChecks.claimsSaving("Ella dijo «He guardado el cuento»."));
    }
    @Test public void existingCodeDoesNotLeaveLocalControllerByFallback() {
        AtomicInteger remote = new AtomicInteger();
        AuthorReviewerCodeCoordinator.Provider provider = new AuthorReviewerCodeCoordinator.Provider() {
            public String name() { return "remote"; }
            public ModelResult generate(String p) { remote.incrementAndGet(); return ModelResult.success("int x;", 1); }
        };
        AuthorReviewerCodeCoordinator c = new AuthorReviewerCodeCoordinator(() -> false, null, null, provider, provider);
        assertEquals(AuthorReviewerCodeCoordinator.Status.AUTHOR_FAILED, c.generate("Corrige este código", "int privado;").status);
        assertEquals(0, remote.get());
    }
}
