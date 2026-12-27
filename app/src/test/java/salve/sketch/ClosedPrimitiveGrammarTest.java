package salve.sketch;
import org.junit.Test;
import static org.junit.Assert.*;
public class ClosedPrimitiveGrammarTest {
    private static final String ACTUAL="Dibuja una composicion original de dos figuras separadas: un triangulo a la izquierda y un circulo a la derecha.";
    @Test public void actualGrammarRequiresModelCoordinatesAndRequestedKinds(){
        String g=CompositionGeometryEvidence.closedPrimitiveGrammar(ACTUAL);
        String root=g.split("\n")[0];
        assertEquals("root ::= \"none\" | circle \"\\n\" triangle \"\\n\"?",root);
        assertTrue(g.contains("triangle ::= \"poly \" point \" \" point \" \" point"));
        assertTrue(g.contains("circle ::= \"circle \" point \" \" positive"));
        assertTrue(g.contains("point ::= coord \" \" coord"));
        assertFalse(root.contains("rect"));
        assertTrue(OriginalSketchRequest.prompt(ACTUAL,"").contains("ORDEN DE FORMAS: círculo(s), triángulo(s)"));
    }
    @Test public void syntheticActualCategoriesStillRejectAndDoNotSynthesize(){
        StringBuilder text=new StringBuilder("circle 20 30 10\npoly 30 10 15 50 45 50\nrect 40 40 20 20\n");
        for(int i=0;i<11;i++)text.append("incorrecto ").append(i).append("\n");
        ShapeProgram.Result first=ShapeProgram.parse(text.toString());
        assertEquals(3,first.shapes);assertEquals(11,first.rejected);
        assertTrue(first.diagnostics().contains("sintaxis rechazada=11"));
        assertNull(CompositionGeometryEvidence.fitClosedList(ACTUAL,first));
        ShapeProgram.Result second=ShapeProgram.parse("circle 70 30 10\nrect 20 60 20 20");
        assertTrue(CompositionGeometryEvidence.closedListDiagnostic(ACTUAL,second).contains("faltantes=1"));
        assertNull(CompositionGeometryEvidence.fitClosedList(ACTUAL,second));
        assertNull(CompositionGeometryEvidence.fitClosedList(ACTUAL,ShapeProgram.parse("none")));
    }
    @Test public void novelCountsAndModelCoordinatesAreActuallyValidated(){
        String unfamiliar="Dibuja una composicion original: dos circulos arriba y un rectangulo abajo.";
        assertEquals("root ::= \"none\" | circle \"\\n\" circle \"\\n\" rect \"\\n\"?",CompositionGeometryEvidence.closedPrimitiveGrammar(unfamiliar).split("\n")[0]);
        ShapeProgram.Result raw=ShapeProgram.parse("circle 15 25 8\ncircle 60 35 12\nrect 20 65 60 20");
        ShapeProgram.Result verified=CompositionGeometryEvidence.fitClosedList(unfamiliar,raw);
        assertNotNull(verified);assertEquals(3,verified.shapes);
        assertEquals(0,CompositionGeometryEvidence.check(unfamiliar,verified.strokes).failures());
        assertNull(CompositionGeometryEvidence.fitClosedList(ACTUAL,ShapeProgram.parse("circle 20 30 5\npoly 10 10 10 10 10 10")));
        assertEquals("",CompositionGeometryEvidence.closedPrimitiveGrammar("Dibuja una composicion original: un circulo y una figura de fantasia."));
        assertEquals("",CompositionGeometryEvidence.closedPrimitiveGrammar("Dibuja una composicion original: un triangulo arriba y un cuadrado abajo. Añade un árbol."));
    }
}
