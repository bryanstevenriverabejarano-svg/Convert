package salve.core.voice;

import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import salve.core.ModelResult;
import salve.core.trace.ExecutionJournal;
import java.io.File;
import java.util.List;
import static org.junit.Assert.*;

public class DirectAudioProbeJournalTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void retainsExactInterpretationOnlyAsUnverifiedLocalDiagnostic() throws Exception {
        File dir = folder.newFolder();
        ExecutionJournal journal = new ExecutionJournal(dir);
        DirectAudioProbeJournal probe = new DirectAudioProbeJournal(journal, "RECOGNITION");
        probe.captureReady("Eco activo, ruido no confirmado.");
        probe.signal("Audio original: 4200 ms; RMS 600.");
        assertEquals("EN_CURSO", journal.recent().get(0).status);
        String literal = "El gato   duerme\njunto a un árbol.";
        probe.complete(ModelResult.success(literal, 1520).withProvider("NPU Hexagon"));
        ExecutionJournal.Task task = new ExecutionJournal(dir).recent().get(0);
        assertEquals("PRUEBA_TERMINADA", task.status);
        assertEquals("INTERPRETACIÓN NO VERIFICADA", task.events.get(4).kind);
        assertEquals(literal, task.events.get(4).text);
        assertEquals(5, task.events.size());
        assertTrue(ExecutionJournal.transcript(task).contains("no guarda audio"));
    }

    @Test public void communicationReceiptAndReleaseAreSeparateFromInterpretation() throws Exception {
        ExecutionJournal journal=new ExecutionJournal(folder.newFolder());
        DirectAudioProbeJournal probe=new DirectAudioProbeJournal(journal,"COMMUNICATION");
        probe.captureReady("Modo efectivo IN_COMMUNICATION; entrada real: micrófono integrado; Enfoque de voz no confirmado.");
        probe.captureCleanup("Liberación de solicitudes propias: realizada; modo al salir: NORMAL.");
        probe.complete(ModelResult.success("frase",100));
        ExecutionJournal.Task task=journal.recent().get(0);
        assertEquals("MICRÓFONO LISTO",task.events.get(1).kind);
        assertEquals("CIERRE DE COMUNICACIÓN",task.events.get(2).kind);
        assertTrue(task.events.get(2).text.contains("NORMAL"));
        assertEquals("INTERPRETACIÓN NO VERIFICADA",task.events.get(4).kind);
    }
    @Test public void cancellationRejectsLateModelResult() throws Exception {
        ExecutionJournal journal = new ExecutionJournal(folder.newFolder());
        DirectAudioProbeJournal probe = new DirectAudioProbeJournal(journal, "COMMUNICATION");
        probe.cancel();
        probe.complete(ModelResult.success("no registrar", 1));
        ExecutionJournal.Task task = journal.recent().get(0);
        assertEquals("CANCELADA", task.status);
        assertEquals(1, task.events.size());
    }

    @Test public void modelFailureDoesNotMasqueradeAsRecognizedSpeech() throws Exception {
        ExecutionJournal journal = new ExecutionJournal(folder.newFolder());
        DirectAudioProbeJournal probe = new DirectAudioProbeJournal(journal, "RECOGNITION");
        probe.complete(ModelResult.failure(ModelResult.Status.ERROR, "internal detail", 22));
        ExecutionJournal.Task task = journal.recent().get(0);
        assertEquals("PRUEBA_FALLIDA", task.status);
        assertEquals(2, task.events.size());
        assertFalse(ExecutionJournal.transcript(task).contains("internal detail"));
        assertFalse(ExecutionJournal.transcript(task).contains("INTERPRETACIÓN NO VERIFICADA"));
    }

    @Test public void readinessSuccessIsSeparateFromInterpretationAndMic() throws Exception {
        ExecutionJournal journal = new ExecutionJournal(folder.newFolder());
        DirectAudioProbeJournal probe = new DirectAudioProbeJournal(journal, "RECOGNITION");
        probe.preparation(ModelResult.success("loaded", 200).withProvider("NPU Hexagon"));
        ExecutionJournal.Task task = journal.recent().get(0);
        assertEquals("EN_CURSO", task.status);
        assertEquals(2, task.events.size());
        assertEquals("PREPARACIÓN DEL MODELO", task.events.get(1).kind);
        assertFalse(ExecutionJournal.transcript(task).contains("MICRÓFONO LISTO"));
        assertFalse(ExecutionJournal.transcript(task).contains("INTERPRETACIÓN NO VERIFICADA"));
        probe.captureReady("Eco activo");
        probe.complete(ModelResult.success("respuesta", 300));
        assertEquals("PRUEBA_TERMINADA", journal.recent().get(0).status);
    }

    @Test public void readinessFailureEndsProbeWithoutMicOrInterpretation() throws Exception {
        ExecutionJournal journal = new ExecutionJournal(folder.newFolder());
        DirectAudioProbeJournal probe = new DirectAudioProbeJournal(journal, "COMMUNICATION");
        probe.preparation(ModelResult.failure(ModelResult.Status.TIMEOUT, "internal detail", 90000));
        probe.captureReady("must not be recorded");
        probe.complete(ModelResult.success("must not be recorded", 1));
        ExecutionJournal.Task task = journal.recent().get(0);
        assertEquals("PRUEBA_FALLIDA", task.status);
        assertEquals(2, task.events.size());
        assertEquals("PREPARACIÓN DEL MODELO", task.events.get(1).kind);
        assertFalse(ExecutionJournal.transcript(task).contains("internal detail"));
        assertFalse(ExecutionJournal.transcript(task).contains("MICRÓFONO LISTO"));
        assertFalse(ExecutionJournal.transcript(task).contains("INTERPRETACIÓN NO VERIFICADA"));
    }

    @Test public void invalidLiteralFormatRecordsOnlyAnHonestFailure() throws Exception {
        ExecutionJournal journal = new ExecutionJournal(folder.newFolder());
        DirectAudioProbeJournal probe = new DirectAudioProbeJournal(journal, "COMMUNICATION");
        probe.complete(ModelResult.failure(ModelResult.Status.ERROR, DirectAudioProbe.FORMAT_ERROR, 12000)
                .withProvider("NPU Hexagon"));
        ExecutionJournal.Task task = journal.recent().get(0);
        assertEquals("PRUEBA_FALLIDA", task.status);
        assertEquals(3, task.events.size());
        assertEquals("FORMATO", task.events.get(2).kind);
        assertEquals(DirectAudioProbe.FORMAT_ERROR, task.events.get(2).text);
        assertFalse(ExecutionJournal.transcript(task).contains("INTERPRETACIÓN NO VERIFICADA"));
    }
}