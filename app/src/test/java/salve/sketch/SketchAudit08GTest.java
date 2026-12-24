package salve.sketch;

import static org.junit.Assert.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;

public class SketchAudit08GTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private static List<float[]> line() { return Collections.singletonList(new float[]{0,0,100,100}); }
    @Test public void photoNamingAloneDoesNotLearnAndNegationWins() {
        assertEquals(PhotoSketchRequest.Kind.NONE, PhotoSketchRequest.parse("esto es mi taza",true).kind);
        assertEquals(PhotoSketchRequest.Kind.NONE, PhotoSketchRequest.parse("esto es un gato, no lo dibujes",true).kind);
        assertEquals(PhotoSketchRequest.Kind.DRAW, PhotoSketchRequest.parse("esto es un mueble, dibújame uno",true).kind);
        assertEquals(PhotoSketchRequest.Kind.DRAW, PhotoSketchRequest.parse("esto es un gato, dibújalo",true).kind);
        assertEquals(PhotoSketchRequest.Kind.DRAW, PhotoSketchRequest.parse("esto es un gato, dibújalo",false).kind);
        assertEquals(PhotoSketchRequest.Kind.LEARN, PhotoSketchRequest.parse("aprende que esto es un gato",true).kind);
        assertEquals(PhotoSketchRequest.Kind.LEARN, PhotoSketchRequest.parse("guarda esto es un gato",true).kind);
        assertEquals(PhotoSketchRequest.Kind.DRAW, PhotoSketchRequest.parse("dibuja esta foto, no la guardes",true).kind);
        assertEquals(PhotoSketchRequest.Kind.NONE, PhotoSketchRequest.parse("aprende que esto es un gato, no lo guardes",true).kind);
    }
    @Test public void improvementIsNotPermissionToSearch() throws Exception {
        SketchLibrary lib=SketchTestAssets.library();
        assertFalse(SketchRequest.parse("dibuja un gato con más detalle",lib).references);
        assertFalse(SketchRequest.parse("dibuja un gato sin buscar referencias",lib).references);
        assertTrue(SketchRequest.parse("dibuja un gato, busca referencias",lib).references);
        assertEquals(SketchRequest.Kind.NONE,SketchRequest.parse("no lo dibujes",lib).kind);
        assertFalse(SelfPortraitRequest.of("no me dibujes, Salve", "mi").any());
    }
    @Test public void uncertainModelTextIsNotPositiveOrCrop() {
        assertEquals(SketchTalk.Verdict.UNKNOWN,SketchTalk.parseLook("PARECE_OBJETIVO: silencio").verdict);
        assertEquals(SketchTalk.Verdict.UNKNOWN,SketchTalk.parseThumbnail("ES_OBJETIVO: siguiente").verdict);
        assertNull(SketchTalk.parseBox("CAJA: 20 -10 70 95"));
        assertNull(SketchTalk.parseBox("CAJA: 20 10 170 95"));
        assertArrayEquals(new float[]{.2f,.1f,.7f,.95f},SketchTalk.parseBox("CAJA: 20 10 70 95"),.001f);
    }
    @Test public void unknownJournalVersionRemainsByteIdentical() throws Exception {
        File dir=temp.newFolder(), file=new File(dir,"journal.json");
        byte[] raw="{\"version\":99,\"subjects\":{}}".getBytes(StandardCharsets.UTF_8); Files.write(file.toPath(),raw);
        assertFalse(new SketchJournal(dir).feedback("gato","sintetico"));
        assertArrayEquals(raw,Files.readAllBytes(file.toPath()));
    }
    @Test public void journalCopiesAndFailedSaveDoesNotClaimSuccess() throws Exception {
        File dir=temp.newFolder(); SketchJournal j=new SketchJournal(dir);
        SketchJournal.Attempt a=new SketchJournal.Attempt(); a.how="original"; assertTrue(j.record("gato",a));
        a.how="alterado"; assertEquals("original", j.latest("gato").how);
        j.latest("gato").how="otro"; assertEquals("original",j.latest("gato").how);
        assertEquals("original",new SketchJournal(dir).latest("gato").how);
        File bad=new File(temp.newFolder(),"not_directory"); Files.write(bad.toPath(),new byte[]{1});
        SketchJournal broken=new SketchJournal(bad); assertFalse(broken.record("gato",a));assertNull(broken.latest("gato"));
    }
    @Test public void learnedUnknownVersionOrDamageCannotBeOverwritten() throws Exception {
        File dir=temp.newFolder(), file=new File(dir,"learned.json");
        for (String invalid : Arrays.asList("{\"version\":99,\"motifs\":[]}", "{")) {
            byte[] raw=invalid.getBytes(StandardCharsets.UTF_8); Files.write(file.toPath(),raw);
            try { new LearnedSketches(dir).learn("gato",line(),1,"hand"); fail(); } catch(IOException expected) { }
            assertArrayEquals(raw,Files.readAllBytes(file.toPath()));
        }
    }
    @Test public void learnedCollisionAndInvalidCoordinatesKeepOriginal() throws Exception {
        File dir=temp.newFolder(); LearnedSketches store=new LearnedSketches(dir);
        store.learn("ab c",line(),1,"hand");
        try { store.learn("a bc",line(),1,"hand"); fail(); } catch(IOException expected) { }
        assertFalse(store.forget("a bc")); assertEquals("ab c",store.all().get(0).name);
        try { store.learn("gato",Collections.singletonList(new float[]{0,0,Float.NaN,10}),1,"hand"); fail(); } catch(IllegalArgumentException expected) { }
        try { store.learn("salve",line(),1,"hand"); fail(); } catch(IOException expected) { }
        assertEquals(1,new LearnedSketches(dir).all().size());
    }
    @Test public void finiteAspectAndStrictPointBudget() {
        try { SketchLibrary.parse("{\"motifs\":[{\"id\":\"nn\",\"name\":\"nn\",\"words\":[\"nn\"],\"strokes\":[[0,0,10,10]],\"aspect\":\"NaN\"}]}"); fail(); }
        catch(IllegalArgumentException expected) { }
        List<float[]> strokes=new ArrayList<>(); for(int i=0;i<400;i++) strokes.add(new float[100]);
        int points=0; for(float[] s:LearnedSketches.budget(strokes)) points+=s.length/2;
        assertTrue(points<=LearnedSketches.MAX_POINTS);
    }
    @Test public void learnedRevocationPreventsPublication() throws Exception {
        File dir=temp.newFolder(), file=new File(dir,"learned.json");
        LearnedSketches store=new LearnedSketches(dir); store.learn("gato",line(),1,"hand");
        byte[] before=Files.readAllBytes(file.toPath());
        java.util.concurrent.atomic.AtomicInteger checks=new java.util.concurrent.atomic.AtomicInteger();
        try { store.learn("perro",line(),1,"hand",null,()->checks.incrementAndGet()<4); fail(); }
        catch(IOException expected) { }
        assertArrayEquals(before,Files.readAllBytes(file.toPath()));
        checks.set(0);
        try { store.forget("gato",()->checks.incrementAndGet()<4); fail(); } catch(IOException expected) { }
        assertArrayEquals(before,Files.readAllBytes(file.toPath()));
    }
    @Test public void privateStoresHideDataAndRejectRevokedOwner() throws Exception {
        File dir=temp.newFolder(); java.util.concurrent.atomic.AtomicBoolean owner=new java.util.concurrent.atomic.AtomicBoolean(true);
        LearnedSketches store=new LearnedSketches(dir,owner::get); SketchJournal journal=new SketchJournal(dir,owner::get);
        store.learn("gato",line(),1,"hand"); SketchJournal.Attempt a=new SketchJournal.Attempt(); a.how="original"; assertTrue(journal.record("gato",a));
        owner.set(false); assertTrue(store.all().isEmpty()); assertNull(journal.latest("gato"));
        assertFalse(journal.record("gato",a));
        try { store.forget("gato"); fail(); } catch(IOException expected) { }
        owner.set(true); assertEquals(1,store.all().size()); assertEquals("original",journal.latest("gato").how);
    }
    @Test public void fullRepertoireDoesNotSilentlyDeleteOldest() throws Exception {
        File dir=temp.newFolder(); LearnedSketches store=new LearnedSketches(dir);
        for(int i=0;i<LearnedSketches.MAX_MOTIFS;i++) store.learn("figura "+i,line(),1,"hand");
        File file=new File(dir,"learned.json"); byte[] before=Files.readAllBytes(file.toPath());
        try { store.learn("nueva",line(),1,"hand"); fail(); } catch(IOException expected) { }
        assertArrayEquals(before,Files.readAllBytes(file.toPath()));
        assertEquals(LearnedSketches.MAX_MOTIFS,new LearnedSketches(dir).all().size());
    }
    @Test public void protocolAndStyleRejectMalformedInputs() {
        assertEquals("",SketchProtocol.literalText(null));
        assertEquals(0,SketchProtocol.extract("[[salve_draw:gato]]",null).scenes.size());
        assertTrue(SketchStyle.ownVersion(null, -1).strokes.isEmpty());
        assertTrue(SketchStyle.ownVersion(Collections.singletonList(new float[]{0,0,10,10,Float.NaN,30}),10).strokes.isEmpty());
    }
}
