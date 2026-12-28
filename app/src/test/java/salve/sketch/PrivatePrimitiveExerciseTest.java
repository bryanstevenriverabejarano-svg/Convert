package salve.sketch;
import org.junit.Test;
import static org.junit.Assert.*;
public class PrivatePrimitiveExerciseTest {
    private static final String ACTUAL="Ejercicio ficticio de dibujo: dibuja tres figuras sin guardar en recuerdos, un triangulo arriba a la izquierda, un circulo abajo a la derecha y un cuadrado pequeno en el centro.";
    @Test public void actualLocalTemporaryExerciseNeverUsesRepertoireSearch(){
        assertTrue(CompositionGeometryEvidence.explicitPrimitiveExercise(ACTUAL));
        assertTrue(CompositionGeometryEvidence.isClosedList(ACTUAL));
        assertEquals(ACTUAL,OriginalSketchRequest.brief(ACTUAL));
        assertTrue(ObservedSketchIntent.forbidsSearch(ACTUAL));
        assertEquals("root ::= \"none\" | circle \"\\n\" rect \"\\n\" triangle \"\\n\"?",CompositionGeometryEvidence.closedPrimitiveGrammar(ACTUAL).split("\n")[0]);
        String prompt=OriginalSketchRequest.prompt(ACTUAL,"");
        assertTrue(prompt.contains("tercio izquierdo (x < 33); tercio superior (y < 33)"));
        assertTrue(prompt.contains("tercio derecho (x > 67); tercio inferior (y > 67)"));
        assertTrue(prompt.contains("tercio central vertical (33 < y < 67)"));
        assertTrue(prompt.contains("responde none"));
        assertFalse(prompt.matches("(?s).*\\b(?:circle|poly|rect) [0-9].*"));
    }
    @Test public void realProposedStrokesCanBeMeasuredAndRepositionedWithoutInventing(){
        ShapeProgram.Result raw=ShapeProgram.parse("circle 50 50 14\nrect 40 40 10 10\npoly 50 30 30 60 70 60");
        float[] before=raw.strokes.get(0).clone();
        assertTrue(CompositionGeometryEvidence.check(ACTUAL,raw.strokes).failures()>0);
        ShapeProgram.Result actual=CompositionGeometryEvidence.fitClosedList(ACTUAL,raw);
        assertNotNull(actual);assertEquals(3,actual.shapes);
        assertEquals(0,CompositionGeometryEvidence.check(ACTUAL,actual.strokes).failures());
        assertNotNull(SketchScene.originalPreview(actual));
        assertArrayEquals(before,raw.strokes.get(0),0f);
        assertNull(CompositionGeometryEvidence.fitClosedList(ACTUAL,ShapeProgram.parse("circle 50 50 14\nrect 40 40 50 50\npoly 50 30 30 60 70 60")));
        assertNull(CompositionGeometryEvidence.fitClosedList(ACTUAL,ShapeProgram.parse("none")));
    }
    @Test public void unknownOrContradictoryListIsLocalButNotPromoted(){
        String ambiguous="Ejercicio ficticio de dibujo: dibuja cuatro figuras sin guardar en recuerdos, un triangulo arriba a la izquierda, un circulo abajo a la derecha y un cuadrado pequeno en el centro.";
        assertTrue(CompositionGeometryEvidence.explicitPrimitiveExercise(ambiguous));
        assertFalse(CompositionGeometryEvidence.isClosedList(ambiguous));
        assertTrue(ObservedSketchIntent.forbidsSearch(ambiguous));
        assertFalse(CompositionGeometryEvidence.explicitPrimitiveExercise(ACTUAL+" Busca referencias en internet."));
        assertFalse(CompositionGeometryEvidence.explicitPrimitiveExercise("Dibuja una casa y un bosque."));
        String novel="Dibuja tres figuras: un rectangulo abajo a la izquierda, un circulo en el centro y un triangulo arriba a la derecha.";
        assertTrue(CompositionGeometryEvidence.isClosedList(novel));
        ShapeProgram.Result actual=CompositionGeometryEvidence.fitClosedList(novel,ShapeProgram.parse("circle 45 45 12\nrect 25 30 25 12\npoly 45 30 25 60 65 60"));
        assertNotNull(actual);assertEquals(0,CompositionGeometryEvidence.check(novel,actual.strokes).failures());
    }
}
