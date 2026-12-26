package salve.sketch;

import org.junit.Test;
import static org.junit.Assert.*;

public class SketchPaintSceneTest {
    @Test public void paintPreviewPreservesExistingGeometryAndDoesNotReplaceIt() {
        SketchScene original=SketchScene.originalPreview(ShapeProgram.parse("rect 10 10 40 30\ncircle 60 60 15\nline 15 50 85 50"));
        assertNotNull(original);
        SketchPaintProgram.Result result=SketchPaintProgram.parse("fill #4488BB 10 10 50 10 50 40 10 40");
        SketchScene colored=SketchScene.paintedPreview(original,result);
        assertNotNull(colored);
        assertNotEquals(original.key,colored.key);
        assertTrue(colored.isObservedPreview());
        assertSame(colored,TransientSketchPreview.resolve(colored.key));
        assertEquals(1,colored.paintRegions.size());
        assertTrue(original.paintRegions.isEmpty());
        assertEquals(original.strokes.size(),colored.strokes.size());
        for(int i=0;i<original.strokes.size();i++) {
            assertArrayEquals(original.strokes.get(i),colored.strokes.get(i),0f);
            assertNotSame(original.strokes.get(i),colored.strokes.get(i));
        }
    }
}
