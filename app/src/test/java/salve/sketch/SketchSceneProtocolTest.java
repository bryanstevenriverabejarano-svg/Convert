package salve.sketch;

import static org.junit.Assert.*;
import org.junit.Test;

public class SketchSceneProtocolTest {
    @Test public void sceneKeepsSkyAboveGroundInsideTheCanvas() throws Exception {
        SketchScene scene = SketchScene.fromKey(SketchTestAssets.library(), "casa+luna");
        assertEquals("casa+luna", scene.key);
        assertEquals("una casa y la luna", scene.title);
        float skyBottom = 0, groundTop = Float.MAX_VALUE;
        int moonStrokes = SketchTestAssets.library().byId("luna").strokeCount();
        int houseStrokes = SketchTestAssets.library().byId("casa").strokeCount();
        // Se colocan por lugar: primero la fila del cielo (luna), después la del suelo (casa).
        for (int i = 0; i < scene.strokes.size(); i++) {
            float[] s = scene.strokes.get(i);
            for (int k = 0; k < s.length; k += 2) {
                assertTrue(s[k] >= -1 && s[k] <= scene.width + 1);
                assertTrue(s[k + 1] >= -1 && s[k + 1] <= scene.height + 1);
                if (i < moonStrokes) skyBottom = Math.max(skyBottom, s[k + 1]);
                else groundTop = Math.min(groundTop, s[k + 1]);
            }
        }
        assertEquals(houseStrokes + moonStrokes, scene.strokes.size());
        assertTrue("la luna queda encima", skyBottom <= groundTop + 30);
    }

    @Test public void extractionCleansVoiceAndKeepsCanonicalTagsForChat() throws Exception {
        SketchLibrary lib = SketchTestAssets.library();
        SketchProtocol.Extraction e = SketchProtocol.extract(
                "Mira esto.\n[[salve_draw:Árbol]]\nY ahora [salve_draw roto] la luna [[salve_draw:luna + estrella]].", lib);
        assertEquals("Mira esto.\nY ahora la luna .", e.clean);
        assertEquals(2, e.scenes.size());
        assertTrue(e.display.contains("[[salve_draw:arbol]]"));
        assertTrue(e.display.contains("[[salve_draw:luna+estrella]]"));
        assertFalse(e.display.contains("roto"));
        assertTrue(e.historyNote().contains("un árbol"));
        assertEquals(5, SketchProtocol.segments(e.display).size());
    }

    @Test public void unknownMotifTagsAreDropped() throws Exception {
        SketchProtocol.Extraction e = SketchProtocol.extract("Hola [[salve_draw:ornitorrinco]]", SketchTestAssets.library());
        assertFalse(e.hasSketches());
        assertEquals("Hola", e.clean);
        assertEquals("Hola", e.display);
    }

    @Test public void animationSpendsMoreTimeOnLongerStrokesAndFinishes() throws Exception {
        SketchAnimation a = new SketchAnimation(SketchScene.fromKey(SketchTestAssets.library(), "arbol"));
        assertTrue(a.duration() >= 2.8f && a.duration() <= 7.5f);
        assertEquals(0, a.strokeAt(0));
        assertEquals(a.strokes.size(), a.strokeAt(a.duration() + .01f));
        assertTrue(a.finished(a.duration()));
        SketchAnimation self = new SketchAnimation(SketchScene.fromKey(SketchTestAssets.library(), "salve"));
        assertTrue(self.scene.isSelfPortrait());
        assertTrue(self.duration() > 9f);
    }

    @Test public void chessGridUsesEighteenFourierStrokesAndExactSquares() {
        SketchScene grid = SketchScene.chessGrid();
        assertEquals(800f, grid.width, 0);
        assertEquals(800f, grid.height, 0);
        assertEquals(18, grid.strokes.size());
        for (int i = 0; i <= 8; i++) {
            assertArrayEquals(new float[]{i * 100f, 0, i * 100f, 800}, grid.strokes.get(2*i), 0);
            assertArrayEquals(new float[]{0, i * 100f, 800, i * 100f}, grid.strokes.get(2*i+1), 0);
        }
        SketchAnimation animation = new SketchAnimation(grid);
        assertEquals(18, animation.strokes.size());
        assertTrue(animation.duration() > 0);
        assertTrue(animation.finished(animation.duration() + .01f));
    }


    @Test public void quotedAndCodeMarkersAreLiteralNotDrawings() throws Exception {
        SketchLibrary library=SketchTestAssets.library();
        for(String quoted : new String[]{"«[[salve_draw:gato]]»","\"[[salve_draw:gato]]\"","`[[salve_draw:gato]]`"}) {
            SketchProtocol.Extraction e=SketchProtocol.extract(quoted, library);
            assertFalse(e.hasSketches());
            assertFalse(SketchProtocol.contains(e.display));
        }
    }

}
