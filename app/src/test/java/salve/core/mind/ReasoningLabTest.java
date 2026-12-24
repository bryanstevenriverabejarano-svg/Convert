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

    @Test public void chessEvidenceNominatesTestsButCannotInstallAnUntestedMethod() {
        String evidence = "a".repeat(64);
        assertEquals(LOGIC,lab.nextChessDomain("gemma",null,evidence));
        assertEquals("",lab.hint("gemma","Un acertijo"));
        for(int i=0;i<3;i++) {
            String expected=ReasoningLab.problem(LOGIC,10001+i).expected;
            String result=lab.compareFromChess(LOGIC,evidence,"Observación sintética",()->"gemma",prompt->
                    prompt.startsWith("A partir") ? "SIMULATION" : prompt.startsWith("Simula") ? expected : "999",()->false);
            assertTrue(result.contains("Transferencia investigada"));
            if(i<2) assertEquals("",lab.hint("gemma","Un acertijo"));
        }
        ReasoningLab restored=new ReasoningLab(disk);
        assertTrue(restored.hint("gemma","Un acertijo").contains("Simula"));
        assertEquals("",restored.hint("gemma","Calcula una suma"));
        assertEquals("",restored.hint("otro","Un acertijo"));
        assertEquals(MATH,restored.nextChessDomain("gemma",null,evidence));
        assertTrue(restored.report("gemma").contains("Transferencia desde ajedrez"));
        String archive=restored.exportChessEvidence();
        assertTrue(archive.contains(evidence));
        assertTrue(archive.contains("SIMULATION"));
        assertFalse(archive.contains("gemma"));
        assertFalse(archive.contains("Observación sintética"));
        String newEvidence="b".repeat(64);
        assertEquals(LOGIC,restored.nextChessDomain("gemma",null,newEvidence));
        String expected=ReasoningLab.problem(LOGIC,10004).expected;
        restored.compareFromChess(LOGIC,newEvidence,"Nuevo patrón",()->"gemma",prompt->
                prompt.startsWith("A partir") ? "CRITIC" : prompt.startsWith("Busca") ? expected : "999",()->false);
        assertEquals("",restored.hint("gemma","Un acertijo"));
        restored.reset("gemma");
        assertEquals("",restored.hint("gemma","Un acertijo"));
    }

    @Test public void onlyExactCommandsOpenTheLab() {
        assertTrue(MindCommand.laboratory("Salve, compara tus estrategias de cálculo"));
        assertTrue(MindCommand.laboratory("Revisa tus contradicciones"));
        assertTrue(MindCommand.laboratory("Muéstrame tus experimentos"));
        assertTrue(MindCommand.laboratory("Salve, analiza tus partidas"));
        assertTrue(MindCommand.laboratory("transfiere lo aprendido del ajedrez"));
        assertFalse(MindCommand.laboratory("Explícame qué significa compara tus estrategias"));
    }
}
