package salve.sketch;

import org.junit.Test;
import static org.junit.Assert.*;

/** Geometry validation of model-produced shapes, independent of Android and model inference. */
public class ShapeProgramGeometryTest {
    @Test public void threeCoincidentShapesCannotPassAsADrawing() {
        ShapeProgram.Result result = ShapeProgram.parse("path 20 20 20 20\n"
                + "curve 20 20 20 20 20 20 20 20\nblob 20 20 20 20 20 20");
        assertEquals(0, result.shapes);
        assertEquals(3, result.rejected);
        assertTrue(result.strokes.isEmpty());
        assertFalse(result.isUsable());
    }

    @Test public void polygonsAndBlobsNeedARealClosedContour() {
        ShapeProgram.Result result = ShapeProgram.parse("poly 0 0 40 40\n"
                + "poly 0 0 40 40 0 0\npoly 0 0 20 20 40 40\n"
                + "blob 0 0 40 40 0 0\nblob 0 0 20 20 40 40");
        assertEquals(0, result.shapes);
        assertEquals(5, result.rejected);
        assertFalse(result.isUsable());
    }

    @Test public void straightShortAndLoopedStrokesRemainValid() {
        ShapeProgram.Result result = ShapeProgram.parse("line 0 0 0 90\n"
                + "path 12 12 12 12 12.001 12\n"
                + "curve 50 50 80 50 50 80 50 50\n"
                + "circle 30 30 0.001\nellipse 25 25 0.001 0.002\n"
                + "poly 0 0 10 0 10 0 0 10 0 0\n"
                + "blob 5 5 5 5 10 10 5 10 5 5");
        assertEquals(7, result.shapes);
        assertEquals(0, result.rejected);
        assertTrue(result.isUsable());
        assertEquals(7, result.strokes.size());
    }

    @Test public void invalidStrokeDoesNotCorruptPartRanges() {
        ShapeProgram.Result result = ShapeProgram.parse("# contorno\n"
                + "rect 10 10 80 80\npath 20 20 20 20\n"
                + "# detalles\ncircle 35 40 5\ncircle 65 40 5");
        assertTrue(result.isUsable());
        assertEquals(3, result.shapes);
        assertEquals(1, result.rejected);
        assertEquals(2, result.parts.size());
        assertEquals(0, result.parts.get(0).from);
        assertEquals(1, result.parts.get(0).to);
        assertEquals(1, result.parts.get(1).from);
        assertEquals(3, result.parts.get(1).to);
    }

    @Test public void spanishPrimitiveAliasesUseSameChecks() {
        ShapeProgram.Result result = ShapeProgram.parse("camino 0 0 0 0\n"
                + "curva 1 1 1 1 1 1 1 1\npolígono 0 0 10 10\n"
                + "mancha 3 3 3 3 3 3");
        assertEquals(4, result.rejected);
        assertFalse(result.isUsable());
    }

    @Test public void validExampleCanStillBeCombinedWithObservedLayout() {
        ObservedComposition composition = ObservedComposition.from(
                salve.core.visual.SceneGraph.parse("{\"objetos\":[{\"nombre\":\"objeto\",\"caja\":[5,5,95,95]},"
                        + "{\"nombre\":\"detalle\",\"caja\":[15,20,30,40]}]}"), 1f);
        assertNotNull(composition);
        // Detail group omitted by geometry validation; no fabricated replacement.
        assertNull(composition.place(ShapeProgram.parse("# pieza a\nrect 10 10 80 80\n"
                + "line 20 20 80 80\ncircle 50 50 15\n# pieza b\npath 50 50 50 50")));
        assertNotNull(composition.place(ShapeProgram.parse("# pieza a\nrect 10 10 80 80\n"
                + "line 20 20 80 80\n# pieza b\ncircle 50 50 15")));
    }
}
