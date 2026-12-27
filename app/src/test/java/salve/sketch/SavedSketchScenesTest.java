package salve.sketch;

import static org.junit.Assert.*;
import org.junit.Test;
import java.io.File;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;

public class SavedSketchScenesTest {
    private static SketchScene scene(int end) {
        String json = "{\"motifs\":[{\"id\":\"conceptodesalve\",\"name\":\"concepto de salve\",\"place\":\"any\","
                + "\"aspect\":1,\"words\":[\"concepto de salve\"],\"strokes\":[[10,20," + end + ",500],[25,30,600,800]],"
                + "\"parts\":[{\"name\":\"anillos\",\"description\":\"parte registrada\",\"from\":0,\"to\":2}]}]}";
        return SketchScene.fromKey(SketchLibrary.parse(json), "conceptodesalve");
    }

    @Test public void capturesExactSceneAndReplaysEvenAfterRelearningSameSubject() throws Exception {
        File directory = Files.createTempDirectory("saved-sketch-test").toFile();
        SavedSketchScenes archive = new SavedSketchScenes(new File(directory, "saved"));
        SketchScene original = scene(500), updated = scene(750);
        String first = archive.save(original);
        String second = archive.save(updated);
        assertNotEquals(first, second);
        assertEquals(first, archive.save(original));
        SavedSketchScenes reopened = new SavedSketchScenes(new File(directory, "saved"));
        SketchScene old = reopened.find(first);
        assertNotNull(old);
        assertEquals(first, old.key);
        assertEquals(original.title, old.title);
        assertEquals(original.width, old.width, 0f);
        assertEquals(original.height, old.height, 0f);
        assertEquals(original.strokes.size(), old.strokes.size());
        for (int i = 0; i < original.strokes.size(); i++)
            assertArrayEquals(original.strokes.get(i), old.strokes.get(i), 0f);
        assertEquals(original.parts.get(0).name, old.parts.get(0).name);
        assertArrayEquals(updated.strokes.get(0), reopened.find(second).strokes.get(0), 0f);
        SketchLibrary library = SketchLibrary.parse("{\"motifs\":[{\"id\":\"conceptodesalve\",\"name\":\"concepto de salve\",\"place\":\"any\",\"aspect\":1,\"words\":[\"concepto de salve\"],\"strokes\":[[10,20,900,500]]}]}");
        library.useSavedScenes(reopened);
        LearnedSketches learned = new LearnedSketches(new File(directory, "learned"));
        SketchLibrary.Motif changed = learned.learn("concepto de salve",
                Arrays.asList(new float[]{10,20,950,500}), 1f, "model");
        SketchLibrary newLibrary = library.withLearned(Collections.singletonList(changed));
        assertArrayEquals(original.strokes.get(0), SketchScene.fromKey(newLibrary, first).strokes.get(0), 0f);
        assertEquals(1, SketchScene.fromKey(newLibrary, "conceptodesalve").strokes.size());
        assertTrue(SketchProtocol.segments(SketchProtocol.tag(old)).get(0)[1].equals(first));
        SketchProtocol.Extraction extracted = SketchProtocol.extract(SketchProtocol.tag(old), newLibrary);
        assertTrue(extracted.hasSketches());
        assertArrayEquals(original.strokes.get(0), extracted.scenes.get(0).strokes.get(0), 0f);
    }

    @Test public void corruptionAndMissingArchiveNeverFallBackOrOverwrite() throws Exception {
        File directory = Files.createTempDirectory("saved-sketch-damage").toFile();
        SavedSketchScenes archive = new SavedSketchScenes(directory);
        SketchScene original = scene(500);
        String first = archive.save(original);
        File file = new File(directory, first + ".json");
        Files.write(file.toPath(), "damaged".getBytes(StandardCharsets.UTF_8));
        assertNull(archive.find(first));
        try { archive.save(original); fail("must not overwrite a damaged archive"); }
        catch (java.io.IOException expected) { }
        assertEquals("damaged", new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
        assertNull(archive.find("savedv1" + new String(new char[64]).replace('\0','a')));
        SketchLibrary library = SketchLibrary.parse("{\"motifs\":[{\"id\":\"conceptodesalve\",\"name\":\"concepto de salve\",\"place\":\"any\",\"aspect\":1,\"words\":[\"concepto de salve\"],\"strokes\":[[10,20,950,500]]}]}");
        library.useSavedScenes(archive);
        assertNull(SketchScene.fromKey(library, first));
        assertNull(SketchScene.fromKey(library, "savedv1invalid"));
    }
    @Test public void temporaryPreviewCannotBecomePersistentThroughArchive() throws Exception {
        File directory = Files.createTempDirectory("saved-sketch-preview").toFile();
        SavedSketchScenes archive = new SavedSketchScenes(directory);
        ShapeProgram.Result result = new ShapeProgram.Result(Arrays.asList(
                new float[]{10,20,100,200}, new float[]{20,30,200,300}, new float[]{30,40,300,400}), 3, 0, 1f);
        SketchScene preview = SketchScene.observedPreview(result);
        assertTrue(preview.isObservedPreview());
        try { archive.save(preview); fail("temporary preview must not be persisted"); }
        catch (java.io.IOException expected) { }
        assertEquals(0, directory.list().length);
    }

    @Test public void reviewedLocalOriginalCanBeExplicitlyArchivedButNotPromotedAutomatically() throws Exception {
        File directory = Files.createTempDirectory("promoted-original").toFile();
        SavedSketchScenes archive = new SavedSketchScenes(directory);
        String brief = "Crea un dibujo original de un triángulo grande arriba y dos círculos separados abajo.";
        ShapeProgram.Result result = ShapeProgram.parse("poly 20 30 50 0 80 30\ncircle 25 75 12\ncircle 75 75 12");
        SketchTalk.Look review = new SketchTalk.Look(SketchTalk.Verdict.YES, "Triángulo y dos círculos separados");
        SketchScene scene = SketchScene.reviewedOriginalPreview(result, brief, review, false);
        assertTrue(scene.canPromoteOriginal());
        assertEquals(0, directory.list().length); // only explicit archive.save persists
        String key = archive.save(scene);
        assertEquals(key, archive.save(scene));
        assertEquals(1, directory.list().length);
        SketchScene saved = new SavedSketchScenes(directory).find(key);
        assertNotNull(saved);
        assertFalse(saved.isObservedPreview());
        SketchScene expired = SketchScene.reviewedOriginalPreview(result, brief, review, false);
        TransientSketchPreview.expire(expired.key);
        assertFalse(expired.canPromoteOriginal());
        try { archive.save(expired); fail("expired preview"); } catch (java.io.IOException expected) {}
        assertNotNull(archive.find(key));
        for (int i=0;i<scene.strokes.size();i++) assertArrayEquals(scene.strokes.get(i), saved.strokes.get(i), 0);
        // Same preview whose exact geometry changed cannot reuse its receipt.
        scene.strokes.get(0)[0] += 1;
        assertFalse(scene.canPromoteOriginal());
        try { archive.save(scene); fail("mutated receipt"); } catch (java.io.IOException expected) {}
    }

    @Test public void incompleteHeatObservedAndPaintedCannotBePromoted() throws Exception {
        File directory = Files.createTempDirectory("unpromoted-original").toFile();
        SavedSketchScenes archive = new SavedSketchScenes(directory);
        String brief = "Crea un dibujo original de un triángulo grande arriba y dos círculos separados abajo.";
        ShapeProgram.Result good = ShapeProgram.parse("poly 20 30 50 0 80 30\ncircle 25 75 12\ncircle 75 75 12");
        ShapeProgram.Result bad = ShapeProgram.parse("poly 20 30 50 0 80 30\ncircle 25 75 12\ncircle 25 75 12");
        SketchTalk.Look yes = new SketchTalk.Look(SketchTalk.Verdict.YES, "triángulo y círculos");
        SketchScene original = SketchScene.reviewedOriginalPreview(good, brief, yes, false);
        SketchPaintProgram.Result paint = new SketchPaintProgram.Result(java.util.Collections.singletonList(
                new SketchPaintProgram.Region(0xff00ff00, new float[]{0,0,10,0,10,10})),0);
        for (SketchScene scene : Arrays.asList(SketchScene.reviewedOriginalPreview(good, brief, yes, true),
                SketchScene.reviewedOriginalPreview(bad, brief, yes, false),
                SketchScene.reviewedOriginalPreview(good, brief, null, false),
                SketchScene.originalPreview(good), SketchScene.observedPreview(good),
                SketchScene.paintedPreview(original, paint))) {
            assertFalse(scene.canPromoteOriginal());
            try { archive.save(scene); fail("unverified temporary preview"); } catch (java.io.IOException expected) {}
        }
        assertEquals(0, directory.list().length);
    }

}
