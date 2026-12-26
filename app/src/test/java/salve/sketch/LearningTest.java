package salve.sketch;

import static org.junit.Assert.*;
import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class LearningTest {
    private static List<float[]> square() { return Arrays.asList(new float[]{0, 0, 1000, 0, 1000, 1000, 0, 1000, 0, 0}); }

    @Test public void learnedMotifsPersistAndJoinTheRepertoire() throws Exception {
        File dir = Files.createTempDirectory("sketch").toFile();
        LearnedSketches store = new LearnedSketches(dir);
        SketchLibrary.Motif m = store.learn("Un mueble", square(), 1.2f, "photo");
        assertEquals("mueble", m.id);
        assertEquals("un mueble", m.name);
        assertTrue(m.learned());
        // Otra instancia lee el archivo.
        List<SketchLibrary.Motif> again = new LearnedSketches(dir).all();
        assertEquals(1, again.size());
        SketchLibrary lib = SketchTestAssets.library().withLearned(again);
        assertEquals("mueble", lib.find("muebles").id);
        assertEquals(SketchRequest.Kind.DRAW, SketchRequest.parse("dibújame un mueble", lib).kind);
        assertNotNull(lib.byId("arbol"));
        // Enseñarle "casa" sustituye a la casa de serie.
        store.learn("una casa", square(), 1f, "hand");
        lib = SketchTestAssets.library().withLearned(store.all());
        assertEquals("hand", lib.find("casa").source);
        assertTrue(store.forget("la casa"));
        assertEquals("builtin", SketchTestAssets.library().withLearned(store.all()).find("casa").source);
    }

    @Test public void handDrawingIsNormalizedAndKeepsDots() {
        HandDrawing.Result r = HandDrawing.normalize(Arrays.asList(
                new float[]{100, 100, 300, 100, 300, 200}, new float[]{200, 150}));
        assertEquals(2, r.strokes.size());
        assertEquals(2f, r.aspect, .05f);
        for (float[] s : r.strokes) for (float v : s) assertTrue(v >= -1 && v <= 1001);
    }

    @Test public void shapeProgramAcceptsOnlyItsGrammar() {
        ShapeProgram.Result r = ShapeProgram.parse("Claro, aquí va:\nrect 10 40 80 8\nline 15 48 15 90\nline 85 48 85 90\n"
                + "circle 50 20 10\narc 50 60 10 0 180\nborra el teléfono\nrect 10 10 -5 4\n");
        assertEquals(5, r.shapes);
        assertEquals(1, r.rejected);
        assertTrue(r.isUsable());
        for (float[] s : r.strokes) for (float v : s) assertTrue(v >= -1 && v <= 1001);
        assertFalse(ShapeProgram.parse("No sé dibujar eso.").isUsable());
        assertTrue(ShapeProgram.prompt("una lámpara").endsWith("Ahora «una lámpara»:\n"));
    }

    @Test public void photoRequestsNameWhatTheyTeach() {
        PhotoSketchRequest r = PhotoSketchRequest.parse("Esto es un mueble, dibújame uno", true);
        assertEquals(PhotoSketchRequest.Kind.LEARN, r.kind);
        assertEquals("un mueble", r.name);
        assertEquals("mi taza", PhotoSketchRequest.parse("esto es mi taza", true).name);
        assertEquals("una silla", PhotoSketchRequest.parse("aprende que esto es una silla", false).name);
        assertEquals(PhotoSketchRequest.Kind.DRAW, PhotoSketchRequest.parse("dibújalo", false).kind);
        assertEquals(PhotoSketchRequest.Kind.DRAW, PhotoSketchRequest.parse("Dibuja esta foto", true).kind);
        assertEquals(PhotoSketchRequest.Kind.NONE, PhotoSketchRequest.parse("¿qué es esto?", true).kind);
        assertEquals(PhotoSketchRequest.Kind.NONE, PhotoSketchRequest.parse("describe la foto", true).kind);
        assertEquals(PhotoSketchRequest.Kind.NONE, PhotoSketchRequest.parse("esto es increíble", false).kind);
        assertEquals("toby", PhotoSketchRequest.parse("este se llama Toby, dibújalo", true).name);
        assertEquals(PhotoSketchRequest.Kind.NONE, PhotoSketchRequest.parse("dibújame un árbol", false).kind);
    }

    @Test public void detailedWebNamesPersistExactlyWithoutShadowingShortMotifs() throws Exception {
        File dir=Files.createTempDirectory("detailed-sketch").toFile();
        LearnedSketches store=new LearnedSketches(dir);
        String q="casa de campo con porche y tejado inclinado";
        String q2="casa de campo con porche y tejado inclinado rojo";
        SketchLibrary.Motif a=store.learn(q,square(),1f,"web");
        SketchLibrary.Motif b=store.learn(q2,square(),1f,"web");
        assertEquals(q,a.name); assertEquals(q2,b.name);
        assertNotEquals(a.id,b.id); assertTrue(a.id.length()<=32);
        assertEquals(java.util.Collections.singletonList(q),a.words);
        SketchLibrary lib=SketchTestAssets.library().withLearned(new LearnedSketches(dir).all());
        assertEquals(a.id,lib.find(q).id);
        assertEquals(b.id,lib.find(q2).id);
        assertEquals("builtin",lib.find("casa").source);
        assertTrue(store.forget(q));
        assertEquals(1,new LearnedSketches(dir).all().size());
        assertEquals(b.id,new LearnedSketches(dir).all().get(0).id);
    }

    @Test public void detailedWebNameDoesNotSilentlyTruncateOrChangeLegacyIds() throws Exception {
        File dir=Files.createTempDirectory("detailed-sketch").toFile();
        LearnedSketches store=new LearnedSketches(dir);
        String tooLong="casa "+String.join("", java.util.Collections.nCopies(20,"detalle "));
        try { store.learn(tooLong,square(),1f,"web"); fail(); }
        catch(IllegalArgumentException expected) { }
        assertEquals("mueble",store.learn("un mueble",square(),1f,"hand").id);
        assertEquals(1,new LearnedSketches(dir).all().size());
    }

    @Test public void legacyLongSubjectJournalMigratesOnlyExactName() throws Exception {
        File dir=Files.createTempDirectory("detailed-journal").toFile();
        String q="casa de campo con porche y tejado inclinado";
        String old=LearnedSketches.legacySlug(q);
        String fixture="{\"version\":1,\"subjects\":{\""+old+"\":{\"name\":\""+q+"\",\"parts\":[[\"tejado\",\"inclinado\"]],\"usedReferences\":[\"https://example.org/ref.png\"]}}}";
        Files.write(new File(dir,"journal.json").toPath(),fixture.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        SketchJournal journal=new SketchJournal(dir);
        assertNotNull(journal.concept(q));
        assertNull(journal.concept(q+" rojo"));
        SketchJournal.Attempt a=new SketchJournal.Attempt();a.source="web";journal.record(q,a);
        assertTrue(new SketchJournal(dir).usedReferences(q).contains("https://example.org/ref.png"));
        assertNotNull(new SketchJournal(dir).concept(q));
    }
}
