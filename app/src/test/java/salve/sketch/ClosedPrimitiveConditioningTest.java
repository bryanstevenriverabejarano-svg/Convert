package salve.sketch;
import org.junit.Test;
import static org.junit.Assert.*;
public class ClosedPrimitiveConditioningTest {
    @Test public void actualTaskGivesMeaningAndFeasibleRegionsWithoutSupplyingCoordinates(){
        String brief="Dibuja una composicion original de dos figuras separadas: un triangulo a la izquierda y un circulo a la derecha.";
        String prompt=OriginalSketchRequest.prompt(brief,"");
        assertTrue(prompt.contains("1. circle cx cy radio"));
        assertTrue(prompt.contains("mitad derecha (x > 50)"));
        assertTrue(prompt.contains("2. poly x1 y1 x2 y2 x3 y3"));
        assertTrue(prompt.contains("tres vértices distintos no alineados"));
        assertTrue(prompt.contains("mitad izquierda (x < 50)"));
        assertTrue(prompt.contains("Tú eliges todas las coordenadas"));
        assertTrue(prompt.contains("responde none"));
        assertFalse(prompt.matches("(?s).*\\b(?:circle|poly|rect) [0-9].*"));
        assertTrue(CompositionGeometryEvidence.closedPrimitiveGrammar(brief).contains("\"none\""));
        assertNull(CompositionGeometryEvidence.fitClosedList(brief,ShapeProgram.parse("none")));
    }
    @Test public void actualControlUsesSameConditioningWithDifferentPrimitive(){
        String brief="Dibuja una composicion original de dos figuras separadas: un cuadrado a la izquierda y un circulo a la derecha.";
        String prompt=OriginalSketchRequest.prompt(brief,"");
        assertTrue(prompt.contains("1. circle cx cy radio"));
        assertTrue(prompt.contains("2. rect x y ancho alto; ancho = alto"));
        assertTrue(prompt.contains("mitad izquierda (x < 50)"));
        assertTrue(prompt.contains("responde none"));
        assertFalse(prompt.matches("(?s).*\\b(?:circle|poly|rect) [0-9].*"));
    }
    @Test public void novelRowsRetainRelativeRegionAndSizeConstraints(){
        String brief="Dibuja una composicion original: dos cuadrados pequenos arriba y un rectangulo grande abajo.";
        String prompt=OriginalSketchRequest.prompt(brief,"");
        assertTrue(prompt.contains("1. rect x y ancho alto; ancho = alto"));
        assertTrue(prompt.contains("2. rect x y ancho alto; ancho = alto"));
        assertTrue(prompt.contains("mitad superior (y < 50); de menor tamaño relativo"));
        assertTrue(prompt.contains("3. rect x y ancho alto; ancho y alto positivos y diferentes"));
        assertTrue(prompt.contains("mitad inferior (y > 50); de mayor tamaño relativo"));
        assertFalse(prompt.matches("(?s).*\\b(?:circle|poly|rect) [0-9].*"));
    }
    @Test public void arbitraryArtDoesNotBecomeAClosedCoordinateTask(){
        String brief="Dibuja una composicion original: un mundo de nubes y un castillo.";
        assertEquals("",CompositionGeometryEvidence.closedPrimitiveGuide(brief));
        assertEquals("",CompositionGeometryEvidence.closedPrimitiveGrammar(brief));
        assertTrue(OriginalSketchRequest.prompt(brief,"").contains("ENCARGO COMPLETO"));
    }
}
