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
        assertEquals(3,evidence.checks);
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
}
