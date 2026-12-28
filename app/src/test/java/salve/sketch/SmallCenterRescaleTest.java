package salve.sketch;
import org.junit.Test;
import static org.junit.Assert.*;
public class SmallCenterRescaleTest {
    private static final String ACTUAL="Ejercicio ficticio de dibujo: dibuja tres figuras sin guardar en recuerdos, un triangulo arriba a la izquierda, un circulo abajo a la derecha y un cuadrado pequeno en el centro.";
    private static double width(float[] s){float l=s[0],r=s[0];for(int i=0;i<s.length;i+=2){l=Math.min(l,s[i]);r=Math.max(r,s[i]);}return r-l;}
    private static double height(float[] s){float l=s[1],r=s[1];for(int i=1;i<s.length;i+=2){l=Math.min(l,s[i]);r=Math.max(r,s[i]);}return r-l;}
    private static double area(float[] s){return width(s)*height(s);}

    @Test public void actualReportedAreaRatiosCanBeCorrectedWithoutInventingShape(){
        // Synthetic coordinates represent S304 reported bounding-box area ratios,
        // not an attempt to reconstruct unseen original vertices.
        ShapeProgram.Result raw=ShapeProgram.parse("poly 5 5 5 19.409 19.409 19.409\nrect 38 38 23.529 23.529\ncircle 84 84 17.647");
        float[] triangle=raw.strokes.get(0).clone(),square=raw.strokes.get(1).clone(),circle=raw.strokes.get(2).clone();
        assertEquals(1,CompositionGeometryEvidence.check(ACTUAL,raw.strokes).failures());
        ShapeProgram.Result output=CompositionGeometryEvidence.fitClosedList(ACTUAL,raw);
        assertNotNull(output);assertEquals(3,output.shapes);
        assertEquals(Math.sqrt(20761.0/(55363*1.10)),output.centerRescale(),.003);
        assertEquals(0,CompositionGeometryEvidence.check(ACTUAL,output.strokes).failures());
        assertTrue(area(output.strokes.get(1))*1.05<Math.min(area(output.strokes.get(0)),area(output.strokes.get(2))));
        assertEquals(width(square)/height(square),width(output.strokes.get(1))/height(output.strokes.get(1)),.0001);
        assertEquals(area(triangle)/area(circle),area(output.strokes.get(0))/area(output.strokes.get(2)),.0001);
        assertArrayEquals(triangle,raw.strokes.get(0),0f);assertArrayEquals(square,raw.strokes.get(1),0f);assertArrayEquals(circle,raw.strokes.get(2),0f);
        assertEquals(square.length,output.strokes.get(1).length);
    }

    @Test public void missingInvalidOrExtremelyLargeCenterCannotBeRepaired(){
        assertNull(CompositionGeometryEvidence.fitClosedList(ACTUAL,ShapeProgram.parse("circle 84 84 17.647\nrect 38 38 23.529 23.529")));
        assertNull(CompositionGeometryEvidence.fitClosedList(ACTUAL,ShapeProgram.parse("poly 5 5 5 19.409 19.409 19.409\nrect 38 38 50 50\ncircle 84 84 17.647")));
        assertNull(CompositionGeometryEvidence.fitClosedList(ACTUAL,ShapeProgram.parse("poly 5 5 5 19.409 19.409 19.409\nrect 38 38 23.529 15\ncircle 84 84 17.647")));
    }

    @Test public void noSmallConstraintNoRescaleAndMirroredNovelRequestIsMeasured(){
        String unconstrained=ACTUAL.replace("cuadrado pequeno","cuadrado");
        ShapeProgram.Result raw=ShapeProgram.parse("poly 5 5 5 19.409 19.409 19.409\nrect 38 38 23.529 23.529\ncircle 84 84 17.647");
        ShapeProgram.Result untouched=CompositionGeometryEvidence.fitClosedList(unconstrained,raw);
        assertNotNull(untouched);assertEquals(1.0,untouched.centerRescale(),0);
        String mirrored="Dibuja tres figuras: un rectangulo abajo a la izquierda, un circulo pequeno en el centro y un triangulo arriba a la derecha.";
        ShapeProgram.Result novel=ShapeProgram.parse("rect 5 65 23 14\ncircle 48 48 12\npoly 80 10 70 30 90 30");
        ShapeProgram.Result result=CompositionGeometryEvidence.fitClosedList(mirrored,novel);
        assertNotNull(result);assertTrue(result.centerRescale()<1);
        assertEquals(0,CompositionGeometryEvidence.check(mirrored,result.strokes).failures());
    }
}
