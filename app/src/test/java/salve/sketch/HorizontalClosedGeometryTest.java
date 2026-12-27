package salve.sketch;
import org.junit.Test;
import static org.junit.Assert.*;
public class HorizontalClosedGeometryTest {
    private static final String ACTUAL="Dibuja una composicion original de dos figuras separadas: un triangulo a la izquierda y un circulo a la derecha.";
    @Test public void actualTwoRealPrimitivesAreEnoughAndCanBePlaced(){
        ShapeProgram.Result raw=ShapeProgram.parse("poly 45 10 20 60 70 60\ncircle 50 45 22");
        assertFalse(raw.isUsable());
        assertTrue(CompositionGeometryEvidence.isClosedList(ACTUAL));
        assertTrue(CompositionGeometryEvidence.check(ACTUAL,raw.strokes).failures()>0);
        float[] original=raw.strokes.get(0).clone();
        ShapeProgram.Result result=CompositionGeometryEvidence.fitClosedList(ACTUAL,raw);
        assertNotNull(result);assertTrue(result.isUsable());assertEquals(2,result.shapes);
        assertEquals(0,CompositionGeometryEvidence.check(ACTUAL,result.strokes).failures());
        assertArrayEquals(original,raw.strokes.get(0),0f);
        assertTrue(OriginalSketchRequest.prompt(ACTUAL,"").contains("a la izquierda"));
        assertFalse(OriginalSketchRequest.prompt(ACTUAL,"").contains("Ejemplo"));
        assertNotNull(SketchScene.originalPreview(result));
    }
    @Test public void actualMissingOrDuplicatePrimitivesCannotBeInvented(){
        assertNull(CompositionGeometryEvidence.fitClosedList(ACTUAL,ShapeProgram.parse("circle 20 50 15")));
        assertTrue(CompositionGeometryEvidence.closedListDiagnostic(ACTUAL,ShapeProgram.parse("circle 20 50 15")).contains("faltantes=1"));
        assertNull(CompositionGeometryEvidence.fitClosedList(ACTUAL,ShapeProgram.parse("poly 45 10 20 60 70 60\ncircle 50 45 22\ncircle 70 45 22")));
        assertFalse(CompositionGeometryEvidence.isClosedList("Dibuja una composicion original de tres figuras separadas: un triangulo a la izquierda y un circulo a la derecha."));
        assertFalse(CompositionGeometryEvidence.isClosedList("Dibuja una composicion original: un triangulo a la izquierda y un circulo a la derecha con una flecha."));
    }
    @Test public void unseenDifferentHorizontalFormsAndPrivacySafeDiagnostics(){
        String brief="Dibuja una composicion original: un rectangulo a la izquierda y un cuadrado a la derecha.";
        ShapeProgram.Result raw=ShapeProgram.parse("# private text\nrect 40 25 40 12\nrect 20 25 20 20\ninvalid 123\ncircle 50");
        assertTrue(raw.diagnostics().contains("sintaxis rechazada=1"));
        assertTrue(raw.diagnostics().contains("geometría rechazada=1"));
        assertTrue(raw.diagnostics().contains("rect=2"));
        assertFalse(raw.diagnostics().contains("private"));
        ShapeProgram.Result result=CompositionGeometryEvidence.fitClosedList(brief,raw);
        assertNotNull(result);
        assertEquals(0,CompositionGeometryEvidence.check(brief,result.strokes).failures());
    }
}
