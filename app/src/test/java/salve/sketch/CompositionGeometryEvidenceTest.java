package salve.sketch;

import org.junit.Test;
import static org.junit.Assert.*;

public class CompositionGeometryEvidenceTest {
    private static final String REQUEST = "Dibuja una composición abstracta con un círculo grande arriba, dos cuadrados abajo y una línea diagonal que los conecte.";
    private static CompositionGeometryEvidence.Result check(String request, String program) {
        return CompositionGeometryEvidence.check(request, ShapeProgram.parse(program).strokes);
    }

    @Test public void actualHorizontalStrokeCannotPassAsDiagonalDespiteOtherShapes() {
        CompositionGeometryEvidence.Result evidence=check(REQUEST,
                "circle 50 22 22\nrect 10 70 20 20\nrect 60 70 20 20\nrect 20 50 60 15\nline 10 50 60 50");
        assertEquals(4,evidence.checks);
        assertEquals(1,evidence.failures());
        assertTrue(evidence.summary().contains("diagonal"));
        assertTrue(evidence.summary().contains("tracé 0"));
    }

    @Test public void independentGeometryRecognizesCorrectedPrimitiveCountsNotNamedParts() {
        CompositionGeometryEvidence.Result before=check(REQUEST,
                "# diagonal: declarada pero no trazada\nline 10 20 80 20\ncircle 50 20 10\nrect 10 60 15 15");
        CompositionGeometryEvidence.Result after=check(REQUEST,
                "circle 50 20 10\nrect 10 60 15 15\nrect 60 60 15 15\npath 20 67 40 77 60 87");
        assertEquals(2,before.failures());
        assertEquals(0,after.failures());
        assertTrue(after.summary().contains("no validan toda"));
    }

    @Test public void generalizesToNewCountsAndOtherShapeKinds() {
        CompositionGeometryEvidence.Result result=check("Crea una composición con tres triángulos, un rectángulo y dos líneas diagonales.",
                "poly 10 10 20 10 15 0\npoly 30 10 40 10 35 0\npoly 50 10 60 10 55 0\nrect 10 30 20 10\nline 10 70 20 80\nline 30 70 40 60");
        assertEquals(3,result.checks);
        assertEquals(0,result.failures());
    }

    @Test public void ellipseAndNonSquareRectangleAreNotProofOfRequestedCircleAndSquare() {
        CompositionGeometryEvidence.Result result=check("Dibuja un círculo y un cuadrado.",
                "ellipse 40 40 20 10\nrect 10 10 20 8\nline 0 0 50 50");
        assertEquals(2,result.failures());
    }

    @Test public void unsupportedOrNegatedConstraintsAreNotClaimedAsVerified() {
        assertEquals(0,check("Dibuja una casa de campo con porche.", "rect 10 10 20 20").checks);
        assertEquals(0,check("Dibuja una composición sin un círculo.", "rect 10 10 20 20").checks);
    }

    @Test public void actualExtraCirclesAndOverlappingTriangleFailDespiteVisualReview() {
        String request="Crea un dibujo original de un triángulo grande arriba y dos círculos separados abajo.";
        CompositionGeometryEvidence.Result bad=check(request,
                "poly 50 0 90 0 10 90\ncircle 25 25 16\ncircle 75 25 16\ncircle 35 75 16\ncircle 65 75 16");
        CompositionGeometryEvidence.Result good=check(request,
                "poly 20 30 50 0 80 30\ncircle 25 75 12\ncircle 75 75 12");
        assertTrue(bad.failures()>=3);
        assertTrue(bad.summary().contains("tracé 4"));
        assertTrue(bad.summary().contains("arriba"));
        assertEquals(0,good.failures());
    }

    @Test public void minimumCountIsNotAnExactCount() {
        assertEquals(0,check("Dibuja al menos dos círculos.","circle 10 10 5\ncircle 30 10 5\ncircle 50 10 5").failures());
        assertEquals(0,check("Dibuja dos círculos o más.","circle 10 10 5\ncircle 30 10 5\ncircle 50 10 5").failures());
        assertEquals(1,check("Dibuja dos círculos.","circle 10 10 5\ncircle 30 10 5\ncircle 50 10 5").failures());
    }

    @Test public void circleSeparationAndReverseRowsAreChecked() {
        assertEquals(1, check("Dibuja dos círculos separados.","circle 25 25 20\ncircle 45 25 20").failures());
        assertEquals(1, check("Dibuja un cuadrado arriba y un triángulo abajo.","rect 10 60 15 15\npoly 20 10 30 10 25 0").failures());
    }

    @Test public void rowToolMovesActualShapesWithoutChangingTheirCountsOrProportions() {
        String q="Crea un dibujo original de un triángulo grande arriba y dos círculos separados abajo.";
        ShapeProgram.Result raw=ShapeProgram.parse("poly 40 0 90 60 10 60\ncircle 35 50 12\ncircle 65 50 12");
        assertTrue(CompositionGeometryEvidence.check(q,raw.strokes).failures()>0);
        float[] original=raw.strokes.get(0).clone();
        ShapeProgram.Result corrected=CompositionGeometryEvidence.repairRows(q,raw);
        assertNotNull(corrected);
        assertEquals(0,CompositionGeometryEvidence.check(q,corrected.strokes).failures());
        assertEquals(3,corrected.strokes.size());
        assertArrayEquals(original,raw.strokes.get(0),0f);
        float[] before=PartPlan.bounds(java.util.Collections.singletonList(raw.strokes.get(0)));
        float[] after=PartPlan.bounds(java.util.Collections.singletonList(corrected.strokes.get(0)));
        assertEquals((before[2]-before[0])/(before[3]-before[1]),(after[2]-after[0])/(after[3]-after[1]),.01f);
    }

    @Test public void rowLayoutGeneralizesAndDeclinesIncompleteOrConnectedScenes() {
        String q="Dibuja un cuadrado arriba y tres círculos separados abajo.";
        ShapeProgram.Result raw=ShapeProgram.parse("rect 20 30 30 30\ncircle 25 40 10\ncircle 50 40 10\ncircle 75 40 10");
        assertNotNull(CompositionGeometryEvidence.repairRows(q,raw));
        assertNull(CompositionGeometryEvidence.repairRows(q.replace("tres","dos"),raw));
        assertNull(CompositionGeometryEvidence.repairRows(q+" Conéctalos entre sí.",raw));
        assertNull(CompositionGeometryEvidence.repairRows(q,ShapeProgram.parse("rect 20 30 30 30\ncircle 25 40 10\ncircle 50 40 10")));
    }

    @Test public void actualBoxMeasurementsIncludeCoordinatesAndDimensions() {
        CompositionGeometryEvidence.Result r=check("Dibuja un cuadrado y un círculo.",
                "rect 10 10 20 20\ncircle 60 60 10");
        assertTrue(r.measurements().contains("caja ["));
        assertTrue(r.measurements().contains("ancho"));
        assertTrue(r.measurements().contains("alto"));
        assertTrue(r.measurements().contains("área de caja"));
    }

    @Test public void explicitlyLargeAndSmallFiguresMustHaveDifferentMeasuredSizes() {
        String q="Dibuja un cuadrado grande arriba y dos círculos pequeños separados abajo.";
        CompositionGeometryEvidence.Result tooSmall=check(q,"rect 45 0 8 8\ncircle 20 75 13\ncircle 80 75 13");
        assertTrue(tooSmall.failures()>0);
        assertTrue(tooSmall.summary().contains("caja mayor"));
        CompositionGeometryEvidence.Result ok=check(q,"rect 30 0 35 35\ncircle 20 75 8\ncircle 80 75 8");
        assertEquals(0,ok.failures());
        assertEquals(4,check("Dibuja un cuadrado grande arriba y dos círculos separados abajo.",
                "rect 45 0 8 8\ncircle 20 75 13\ncircle 80 75 13").checks);
    }
}
