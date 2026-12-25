package salve.core.mind;

import org.junit.Test;
import static org.junit.Assert.*;
import static salve.core.mind.ReasoningLab.Domain.*;

public class ReasoningLabTest {
    static final class Store implements SelfModelJournal.Store {
        String data;
        boolean fail;
        public String read() { return data; }
        public void write(String json) {
            if (fail) throw new IllegalStateException();
            data = json;
        }
    }
    private final Store disk = new Store();
    private final ReasoningLab lab = new ReasoningLab(disk);

    @Test public void onlyVerifiedPairedWinsChangeHintAndOnlyForThisEngineAndFamily() {
        for (int i = 0; i < 3; i++) {
            assertEquals("", lab.hint("gemma", "Un acertijo"));
            String answer = new String[]{"6", "12", "8"}[i];
            int[] calls = {0};
            lab.compare(LOGIC, () -> "gemma", prompt -> {
                calls[0]++;
                return prompt.startsWith("Simula") ? answer : "999";
            }, () -> false);
            assertEquals(7, calls[0]);
        }
        ReasoningLab loaded = new ReasoningLab(disk);
        assertTrue(loaded.hint("gemma", "Un acertijo").contains("Simula"));
        assertEquals("", loaded.hint("dolphin", "Un acertijo"));
        assertEquals("", loaded.hint("gemma", "Calcula 3 + 4"));
        assertEquals("", loaded.hint("gemma", "¿Quién eres?"));
        assertFalse(disk.data.contains("gemma"));
        assertFalse(disk.data.contains("Lía"));
        loaded.reset("dolphin");
        assertFalse(loaded.hint("gemma", "Un acertijo").isEmpty());
        loaded.reset("gemma");
        assertEquals("", new ReasoningLab(disk).hint("gemma", "Un acertijo"));
    }

    @Test public void simplerControlRequiresDistinctPairsAndNeverDeletesAComponent() {
        int i = 0;
        for (String expected : new String[]{"17", "8", "45"}) {
            String result = lab.compare(MATH, () -> "A", prompt -> expected, () -> false);
            assertEquals(++i == 3, result.contains("Se puede omitir"));
        }
        assertEquals("", lab.hint("A", "Calcula un total"));
        assertTrue(lab.report("A").contains("3 pares correctos"));
        assertFalse(lab.report("A").contains("3 casos emparejados.\nsin pista 2/"));
    }

    @Test public void failureCancelOrSwitchNeverCommitsPartialResults() {
        int[] calls = {0};
        lab.compare(LOGIC, () -> "a", p -> { calls[0]++; return "6"; }, () -> calls[0] == 2);
        assertEquals(2, calls[0]);
        String[] model = {"A"};
        lab.compare(LOGIC, () -> model[0], p -> { model[0] = "B"; return "6"; }, () -> false);
        lab.compare(LOGIC, () -> "a", p -> { throw new Exception(); }, () -> false);
        lab.compare(LOGIC, () -> "a", p -> "", () -> false);
        assertNull(disk.data);
        disk.fail = true;
        lab.compare(LOGIC, () -> "a", p -> "6", () -> false);
        assertTrue(lab.report("a").contains("Lógica sin ensayos"));
    }

    @Test public void neverRewardProseContainingCorrectNumberOrOverwriteBrokenState() {
        lab.compare(LOGIC, () -> "A", p -> "6 o quizá 7", () -> false);
        assertTrue(lab.report("A").contains("sin pista 0/1"));
        disk.data = "bad";
        new ReasoningLab(disk).compare(LOGIC, () -> "A", p -> "6", () -> false);
        assertEquals("bad", disk.data);
    }

    @Test public void deductionChoosesWithTrainingAndRequiresSeparateValidation() {
        for (int n = 0; n < 6; n++) {
            String expected = ReasoningLab.problem(DEDUCTION, n).expected;
            lab.compare(DEDUCTION, () -> "gemma", prompt ->
                prompt.startsWith("Busca un contraejemplo") ? expected : "0", () -> false);
            if (n < 5) assertEquals("", lab.hint("gemma", "Problema de deducción"));
        }
        assertTrue(new ReasoningLab(disk).hint("gemma", "Problema de deducción").contains("contraejemplo"));
        assertEquals("", lab.hint("gemma", "Calcula un total"));
        // Keep the last complete block while a later experiment is unfinished.
        for (int n = 6; n < 11; n++) {
            lab.compare(DEDUCTION, () -> "gemma", prompt -> "0", () -> false);
            assertTrue(new ReasoningLab(disk).hint("gemma", "Problema de deducción").contains("contraejemplo"));
        }
        lab.compare(DEDUCTION, () -> "gemma", prompt -> "0", () -> false);
        assertEquals("", new ReasoningLab(disk).hint("gemma", "Problema de deducción"));
    }

    @Test public void deductionCannotSelectAlternativeAfterSeeingValidation() {
        for (int n = 0; n < 6; n++) {
            final int round = n;
            String expected = ReasoningLab.problem(DEDUCTION, n).expected;
            // LOGIC is the shorter training winner; it fails validation. CRITIC
            // would pass every round, but selecting it using validation is forbidden.
            lab.compare(DEDUCTION, () -> "gemma", prompt ->
                (prompt.startsWith("Deduce") && round < 3) ||
                prompt.startsWith("Busca un contraejemplo") ? expected : "0", () -> false);
        }
        assertEquals("", lab.hint("gemma", "Problema de deducción"));
    }

    @Test public void onlyExactCommandsOpenTheLab() {
        assertTrue(MindCommand.laboratory("Salve, compara tus estrategias de cálculo"));
        assertEquals(MindCommand.Action.COMPARE_DEDUCTION, MindCommand.parse("Compara tus estrategias de deducción"));
        assertTrue(MindCommand.laboratory("Revisa tus contradicciones"));
        assertTrue(MindCommand.laboratory("Muéstrame tus experimentos"));
        assertFalse(MindCommand.laboratory("Explícame qué significa compara tus estrategias"));
    }
}
