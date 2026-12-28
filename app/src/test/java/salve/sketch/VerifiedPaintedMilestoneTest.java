package salve.sketch;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.*;

public class VerifiedPaintedMilestoneTest {
    private static SketchScene paint() throws Exception {
        SketchScene apple=SketchScene.fromKey(SketchTestAssets.library(),"manzana");
        SingleContourPaintRequest q=SingleContourPaintRequest.parse("Pinta la manzana de rojo.");
        assertNotNull(q);
        SketchScene painted=q.preview(apple);
        assertNotNull(painted);
        return painted;
    }

    @Test public void actualAppleArchiveRoundTripKeepsColorsAndOriginalStrokes() throws Exception {
        SketchScene painted=paint();
        File d=Files.createTempDirectory("painted-milestone").toFile();
        SavedSketchScenes store=new SavedSketchScenes(d);
        try { store.save(painted); fail("generic temporary archive veto must stay"); }
        catch(IOException expected) { }
        String id=store.saveVerifiedPainted(painted,()->true);
        assertEquals(id,store.saveVerifiedPainted(painted,()->true));
        assertEquals(1,d.list().length);
        SketchScene saved=new SavedSketchScenes(d).find(id);
        assertNotNull(saved); assertEquals(id,saved.key); assertFalse(saved.isObservedPreview());
        assertEquals(painted.title,saved.title);
        assertEquals(painted.strokes.size(),saved.strokes.size());
        for(int i=0;i<saved.strokes.size();i++)assertArrayEquals(painted.strokes.get(i),saved.strokes.get(i),0);
        assertEquals(1,saved.paintRegions.size());
        assertEquals(0xFFFF0000,saved.paintRegions.get(0).argb);
        assertArrayEquals(painted.paintRegions.get(0).points(),saved.paintRegions.get(0).points(),0);
        SketchScene original=SketchScene.fromKey(SketchTestAssets.library(),"manzana");
        assertTrue(original.paintRegions.isEmpty());
        TransientSketchPreview.expire(painted.key);
        assertNotNull(new SavedSketchScenes(d).find(id));
        try { store.saveVerifiedPainted(painted,()->true); fail("expired preview cannot initiate another save"); }
        catch(IOException expected) { }
    }

    @Test public void genericPaintAndRevokedOrModifiedPreviewCannotArchive() throws Exception {
        File d=Files.createTempDirectory("painted-milestone-denied").toFile();
        SavedSketchScenes store=new SavedSketchScenes(d);
        SketchScene apple=SketchScene.fromKey(SketchTestAssets.library(),"manzana");
        SketchScene unverified=SketchScene.paintedPreview(apple,SketchPaintProgram.parse("rect #FF0000 20 20 40 30"));
        try {store.saveVerifiedPainted(unverified,()->true); fail("unverified approximate paint");}
        catch(IOException expected) {}
        SketchScene painted=paint();
        try {store.saveVerifiedPainted(painted,()->false); fail("not authorized");}
        catch(IOException expected) {}
        AtomicInteger checks=new AtomicInteger();
        try {store.saveVerifiedPainted(painted,()->checks.incrementAndGet()<4); fail("revoked before archive commit");}
        catch(IOException expected) {}
        painted.strokes.get(0)[0]+=1;
        try {store.saveVerifiedPainted(painted,()->true); fail("mutation must invalidate receipt");}
        catch(IOException expected) {}
        assertEquals(0,d.list().length);
    }

    @Test public void explicitLaterSaveIsRequired() {
        assertTrue(salve.core.mind.Milestones.explicitPaintedSave("Guarda este dibujo como hito."));
        assertTrue(salve.core.mind.Milestones.explicitPaintedSave("Guardalo como hito."));
        assertFalse(salve.core.mind.Milestones.explicitPaintedSave("Este dibujo es importante."));
        assertFalse(salve.core.mind.Milestones.explicitPaintedSave("Guarda este dibujo como hito. No lo guardes."));
        assertFalse(salve.core.mind.Milestones.explicitPaintedSave("¿Es importante este dibujo?"));
        assertFalse(salve.core.mind.Milestones.explicitPaintedSave("Guarda este dibujo como hito si resulta importante."));
        assertFalse(salve.core.mind.Milestones.explicitPaintedSave("Guarda este dibujo como hito, pero no quiero que lo almacenes."));
    }
}
