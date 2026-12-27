package salve.sketch;
import org.junit.Test;
import static org.junit.Assert.*;
public class ClosedGeometryLayoutTest {
    private static final String ACTUAL="Dibuja una composicion original de prueba, usando tu propia imaginacion y sin buscar en internet: un triangulo arriba y un cuadrado abajo. Llamala Ensayo K7.";
    @Test public void actualOverspecifiedDraftKeepsOnlyUniqueRequestedStrokes(){
        ShapeProgram.Result raw=ShapeProgram.parse("poly 50 5 30 55 70 55\nrect 25 45 50 50\ncircle 12 12 5\ncircle 80 20 5\ncircle 80 80 5\nrect 1\nrect 2\nrect 3");
        float[] before=raw.strokes.get(0).clone();
        assertEquals(5,raw.shapes);assertEquals(3,raw.rejected);
        assertTrue(CompositionGeometryEvidence.check(ACTUAL,raw.strokes).failures()>0);
        ShapeProgram.Result result=CompositionGeometryEvidence.fitClosedList(ACTUAL,raw);
        assertNotNull(result);assertTrue(result.isUsable());assertEquals(2,result.strokes.size());
        assertEquals(0,CompositionGeometryEvidence.check(ACTUAL,result.strokes).failures());
        assertArrayEquals(before,raw.strokes.get(0),0f);assertEquals(5,raw.strokes.size());
        assertNotNull(SketchScene.originalPreview(result));
        assertFalse(OriginalSketchRequest.prompt(ACTUAL,"").contains("Ejemplo"));
    }
    @Test public void unseenExactTwoRowsWithoutExtraShapes(){
        String brief="Dibuja una composicion original: dos circulos arriba y un rectangulo abajo.";
        ShapeProgram.Result raw=ShapeProgram.parse("circle 20 35 9\ncircle 50 35 9\nrect 8 20 80 25");
        ShapeProgram.Result result=CompositionGeometryEvidence.fitClosedList(brief,raw);
        assertNotNull(result);assertEquals(3,result.shapes);
        assertEquals(0,CompositionGeometryEvidence.check(brief,result.strokes).failures());
    }
    @Test public void uncertainOrIncompleteDrawingsNeverGetPromoted(){
        ShapeProgram.Result duplicate=ShapeProgram.parse("poly 50 5 30 55 70 55\npoly 20 10 5 30 35 30\nrect 25 45 50 50");
        assertNull(CompositionGeometryEvidence.fitClosedList(ACTUAL,duplicate));
        ShapeProgram.Result missing=ShapeProgram.parse("circle 20 35 9\ncircle 50 35 9\nrect 8 20 80 25");
        assertNull(CompositionGeometryEvidence.fitClosedList(ACTUAL,missing));
        ShapeProgram.Result two=ShapeProgram.parse("poly 50 5 30 55 70 55\nrect 25 45 50 50");
        assertFalse(two.isUsable());assertNotNull(CompositionGeometryEvidence.fitClosedList(ACTUAL,two));assertFalse(two.isUsable());
        assertNull(CompositionGeometryEvidence.fitClosedList("Dibuja una composicion original: un triangulo arriba y un cuadrado abajo con una puerta.",two));
        assertNull(CompositionGeometryEvidence.fitClosedList("Dibuja una composicion original: un triangulo arriba y un cuadrado abajo. Añade un árbol.",two));
        assertNull(CompositionGeometryEvidence.fitClosedList("Dibuja una casa: un triangulo arriba y un cuadrado abajo.",two));
    }
}
