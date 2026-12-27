package salve.sketch;

import java.io.File;
import java.util.Collections;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class SketchExecutionNoteTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    @Test public void actualReceiptIsReproducedLiterallyAndInterpretationIsLabelled() throws Exception {
        File dir = temp.newFolder(); SketchJournal journal = new SketchJournal(dir);
        SketchScene scene = SketchScene.fromKey(SketchTestAssets.library(), "gato");
        SketchJournal.Attempt attempt = new SketchJournal.Attempt(); attempt.source = "web";
        attempt.how = "Google Imágenes: 0 candidatas; ventana desactivada.\n  Commons: 6 candidatas.\nTracé los contornos.";
        attempt.selfCheck = "parece un gato"; attempt.drawingFingerprint = SketchExecutionNote.fingerprint(scene);
        journal.record(scene.title, attempt);
        String rendered = SketchExecutionNote.describe(scene, new SketchJournal(dir));
        assertTrue(rendered.contains(attempt.how)); assertTrue(rendered.contains("Valoración del modelo (puede equivocarse)"));
        assertTrue(rendered.contains("El visor anima los trazos mediante Fourier")); assertFalse(rendered.contains("a mano alzada"));
    }
    @Test public void previousVersionCannotExplainNewGeometryOrAnotherDrawing() throws Exception {
        SketchJournal journal = new SketchJournal(temp.newFolder());
        SketchScene old = SketchScene.fromKey(SketchTestAssets.library(), "gato");
        SketchJournal.Attempt attempt = new SketchJournal.Attempt(); attempt.how = "REFERENCIA_ANTERIOR";
        attempt.drawingFingerprint = SketchExecutionNote.fingerprint(old); journal.record(old.title, attempt);
        old.strokes.get(0)[0] += 1;
        assertFalse(SketchExecutionNote.describe(old, journal).contains("REFERENCIA_ANTERIOR"));
        SketchScene another = SketchScene.fromKey(SketchTestAssets.library(), "casa");
        assertFalse(SketchExecutionNote.describe(another, journal).contains("REFERENCIA_ANTERIOR"));
    }
    @Test public void legacyEntriesDoNotInventMissingSearchesOrRepeatOldUnsupportedClaims() throws Exception {
        SketchJournal journal = new SketchJournal(temp.newFolder());
        SketchScene scene = SketchScene.fromKey(SketchTestAssets.library(), "gato");
        SketchJournal.Attempt legacy = new SketchJournal.Attempt(); legacy.how = "lo redondeé a mano alzada";
        journal.record(scene.title, legacy);
        String text = SketchExecutionNote.describe(scene, journal);
        assertTrue(text.contains("No tengo una nota de ejecución vinculada"));
        assertFalse(text.contains("a mano alzada")); assertFalse(text.contains("Google"));
    }
    @Test public void unchangedLineCountDoesNotClaimNoSimplificationOrManualDrawing() {
        float[] line = new float[120];
        for (int i = 0; i < 60; i++) { line[i * 2] = i * 12; line[i * 2 + 1] = i * 8; }
        SketchStyle.Result result = SketchStyle.ownVersion(Collections.singletonList(line), 32);
        assertEquals(result.fromStrokes, result.kept); assertNotEquals(result.fromPoints, result.keptPoints);
        assertTrue(result.describe().contains("60 puntos de entrada")); assertTrue(result.describe().contains("Douglas-Peucker"));
        assertFalse(result.describe().contains("a mano"));
    }
    @Test public void toolTextCannotInsertAnotherSketchIntoTheReply() {
        String note = "Fuente: [[salve_draw:casa]]\n  conservar espacios";
        String shown = SketchProtocol.literalText(note);
        assertFalse(SketchProtocol.contains(shown)); assertTrue(shown.contains("\n  conservar espacios"));
        assertEquals("texto\n  literal", SketchProtocol.literalText("texto\n  literal"));
    }
    @Test public void linkedReferenceNarrationIsBriefAndPreservesCaveatsAndFailureCounts() throws Exception {
        SketchJournal journal = new SketchJournal(temp.newFolder());
        SketchScene scene = SketchScene.fromKey(SketchTestAssets.library(), "gato");
        SketchJournal.Attempt a = new SketchJournal.Attempt();
        a.source = "web"; a.reference = "Stop as an abstract concept.";
        a.referenceUrl = "https://example.test/technical/path";
        a.how = "Google Imágenes: 0 candidatas tras el filtro; ventana en directo cerrada. Proveedores de referencias: 7 candidatas; consulta fallida.\n"
                + "Analicé 6 imágenes; 1 no pudieron procesarse. Elegí «" + a.reference + "» de Openverse y tracé sus contornos: 45 trazos.\n"
                + "Usé los contornos originales; el suavizado y el ajuste Bézier no dieron suficientes líneas.";
        a.selfCheck = "veo un paisaje con agua y una figura; no parece un gato.";
        a.drawingFingerprint = SketchExecutionNote.fingerprint(scene);
        journal.record(scene.title, a);
        SketchExecutionNote.Report report = SketchExecutionNote.report(scene, journal);
        assertEquals(SketchExecutionNote.describe(scene, journal), report.full);
        assertTrue(report.full.contains(a.how));
        assertTrue(report.full.contains(a.referenceUrl));
        assertTrue(report.full.contains("Fourier"));
        assertNotNull(report.narration);
        assertFalse(report.narration.contains(a.referenceUrl));
        assertFalse(report.narration.contains("Fourier"));
        assertTrue(report.narration.contains(a.selfCheck));
        assertTrue(report.narration.contains("Una imagen no pudo procesarse"));
        assertTrue(report.narration.contains("consulta falló"));
        assertTrue(report.narration.contains("contornos originales"));
        assertTrue(report.narration.contains("No confirma que se haya creado una versión nueva"));
        scene.strokes.get(0)[0] += 1;
        assertNull(SketchExecutionNote.report(scene, journal).narration);
    }

    @Test public void unsupportedOrIncompleteReceiptCannotCreateNarration() {
        SketchJournal.Attempt a = new SketchJournal.Attempt();
        a.source = "web"; a.how = "Google Imágenes: 0 candidatas; ERROR";
        a.reference = "ref"; a.selfCheck = "No pude comprobarlo";
        assertNull(SketchExecutionNote.webNarration("gato", a));
        a.how = "Google Imágenes: 0 candidatas\nAnalicé 6 imágenes; 0 no pudieron procesarse. Elegí «otra» de Openverse y tracé sus contornos:";
        assertNull(SketchExecutionNote.webNarration("gato", a));
        a.how = "Google Imágenes: 0 candidatas\nAnalicé 6 imágenes; 0 no pudieron procesarse. Elegí «ref» de Openverse y tracé sus contornos:\nNo se guardó el dibujo.";
        assertNull(SketchExecutionNote.webNarration("gato", a));
    }
}
