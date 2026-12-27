package salve.sketch;
import org.junit.Test;
import static org.junit.Assert.*;
public class ThreePrimitiveLayoutTest {
    private static final String ACTUAL="Dibuja una composicion original con tres figuras separadas: un circulo a la izquierda, un triangulo en el centro y un cuadrado a la derecha.";
    @Test public void actualThreeSeparateFiguresHaveExactModelGrammarAndRegions(){
        assertTrue(CompositionGeometryEvidence.isClosedList(ACTUAL));
        assertEquals("root ::= \"none\" | circle \"\\n\" rect \"\\n\" triangle \"\\n\"?",CompositionGeometryEvidence.closedPrimitiveGrammar(ACTUAL).split("\n")[0]);
        String prompt=OriginalSketchRequest.prompt(ACTUAL,"");
        assertTrue(prompt.contains("tercio izquierdo (x < 33)"));
        assertTrue(prompt.contains("tercio central (33 < x < 67)"));
        assertTrue(prompt.contains("tercio derecho (x > 67)"));
        assertFalse(prompt.matches("(?s).*\\b(?:circle|poly|rect) [0-9].*"));
        assertTrue(prompt.contains("responde none"));
    }
    @Test public void modelThreeOverlappingPrimitivesAreRepositionedWithoutInventing(){
        ShapeProgram.Result raw=ShapeProgram.parse("circle 45 45 14\nrect 40 40 24 24\npoly 50 30 30 60 70 60");
        float[] before=raw.strokes.get(2).clone();
        assertTrue(CompositionGeometryEvidence.check(ACTUAL,raw.strokes).failures()>0);
        ShapeProgram.Result result=CompositionGeometryEvidence.fitClosedList(ACTUAL,raw);
        assertNotNull(result);assertEquals(3,result.shapes);
        assertEquals(0,CompositionGeometryEvidence.check(ACTUAL,result.strokes).failures());
        assertEquals(7,CompositionGeometryEvidence.check(ACTUAL,result.strokes).checks);
        assertArrayEquals(before,raw.strokes.get(2),0f);
        assertEquals(raw.strokes.get(2).length,result.strokes.get(2).length);
        assertNotNull(SketchScene.originalPreview(result));
    }
    @Test public void actualDuplicateCategoriesAndNovelAmbiguitiesAreRejected(){
        ShapeProgram.Result duplicate=ShapeProgram.parse("circle 20 30 5\ncircle 50 30 5\npoly 50 40 30 70 70 70\nrect 70 25 15 15\nrect 70 60 15 15\nrect 5 5 12 20");
        assertNull(CompositionGeometryEvidence.fitClosedList(ACTUAL,duplicate));
        assertNull(CompositionGeometryEvidence.fitClosedList(ACTUAL,ShapeProgram.parse("circle 20 30 5\nrect 70 25 15 15")));
        assertNull(CompositionGeometryEvidence.fitClosedList(ACTUAL,ShapeProgram.parse("none")));
        String novel="Dibuja una composicion original con tres figuras separadas: un cuadrado a la izquierda, un rectangulo en el centro y un circulo a la derecha.";
        ShapeProgram.Result ready=CompositionGeometryEvidence.fitClosedList(novel,ShapeProgram.parse("rect 10 35 15 15\nrect 40 32 20 15\ncircle 82 43 9"));
        assertNotNull(ready);assertEquals(0,CompositionGeometryEvidence.check(novel,ready.strokes).failures());
        assertFalse(CompositionGeometryEvidence.isClosedList("Dibuja una composicion original con cuatro figuras separadas: un circulo a la izquierda, un triangulo en el centro y un cuadrado a la derecha."));
        assertFalse(CompositionGeometryEvidence.isClosedList("Dibuja una composicion original con tres figuras separadas: un circulo a la izquierda, un circulo en el centro y un cuadrado a la derecha."));
        assertFalse(CompositionGeometryEvidence.isClosedList(ACTUAL+" Añade un árbol."));
        assertFalse(CompositionGeometryEvidence.isClosedList("Dibuja una composicion original: una casa y un bosque."));
    }
}
