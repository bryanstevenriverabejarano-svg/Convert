package salve.sketch;
import org.junit.Test;
import static org.junit.Assert.*;
public class SketchPaintProgramTest {
    @Test public void acceptsBoundedColorsInSeparateLayer() {
        SketchPaintProgram.Result r=SketchPaintProgram.parse("fill #87CEEB 5 5 95 5 95 45 5 45\nfill #349A46 5 55 95 55 95 95 5 95");
        assertTrue(r.usable()); assertEquals(2,r.regions.size()); assertEquals(0xFF87CEEB,r.regions.get(0).argb);
        assertEquals(.95f,r.regions.get(0).points()[2],.001f);
        float[] p=r.regions.get(0).points();p[0]=1;assertEquals(.05f,r.regions.get(0).points()[0],.001f);
    }
    @Test public void simplerRectSyntaxCreatesClosedRegion() {
        SketchPaintProgram.Result r=SketchPaintProgram.parse("rect #4499CC 10 10 30 20");
        assertTrue(r.usable()); assertArrayEquals(new float[]{.1f,.1f,.4f,.1f,.4f,.3f,.1f,.3f},r.regions.get(0).points(),.001f);
        assertFalse(SketchPaintProgram.parse("rect #4499CC 90 90 20 20").usable());
        assertFalse(SketchPaintProgram.parse("rect #4499CC 10 10 0 20").usable());
    }
    @Test public void rejectsOpenOrCrossingOrOutOfRange() {
        assertFalse(SketchPaintProgram.parse("fill #112233 0 0 100 100 0 100 100 0").usable());
        assertFalse(SketchPaintProgram.parse("fill #112233 0 0 100 0 101 50").usable());
        assertFalse(SketchPaintProgram.parse("fill #112233 0 0 100 0").usable());
        assertFalse(SketchPaintProgram.parse("fill #112233 0 0 100 0 100 100 0 100").usable());
        assertFalse(SketchPaintProgram.parse("fill #112233 0 0 50 0 50 50\nline 0 0 20 20").usable());
    }
    @Test public void gridGeometryCreatesOnlySelectedCells() {
        SketchPaintProgram.Result r=SketchPaintProgram.parseGrid("cell A1 #F0A020\ncell E5 #AABBCC");
        assertTrue(r.usable());assertEquals(2,r.regions.size());
        assertEquals(0xFFF0A020,r.regions.get(0).argb);
        assertArrayEquals(new float[]{.8f,.8f,1f,.8f,1f,1f,.8f,1f},r.regions.get(1).points(),.001f);
        assertFalse(SketchPaintProgram.parseGrid("cell A1 #AA0000\ncell A1 #BB0000").usable());
        assertFalse(SketchPaintProgram.parseGrid("cell F1 #AA0000").usable());
        assertFalse(SketchPaintProgram.parseGrid("cell A6 #AA0000").usable());
        assertFalse(SketchPaintProgram.parseGrid("none").usable());
        assertFalse(SketchPaintProgram.parse("none").usable());
    }
    @Test public void grammarUsesBoundedFormatAndAllowsAbstention() {
        assertTrue(SketchPaintProgram.gbnf(false).contains("none"));
        assertTrue(SketchPaintProgram.gbnf(false).contains("region"));
        assertTrue(SketchPaintProgram.gbnf(true).contains("[A-E] [1-5]"));
        assertTrue(SketchPaintProgram.gbnf(true).contains("{0,7}"));
        assertTrue(SketchPaintProgram.gridPrompt("casa",true).contains("DERECHA"));
    }
    @Test public void onlyExplicitPaintingRequests() {
        assertEquals("",SketchPaintProgram.requestedSubject("Colorea el dibujo"));
        assertEquals("",SketchPaintProgram.requestedSubject("Pinta el dibujo anterior"));
        assertEquals("",SketchPaintProgram.requestedSubject("Colorea el último dibujo"));
        assertEquals("casa de campo",SketchPaintProgram.requestedSubject("Pinta el dibujo de la casa de campo"));
        assertNull(SketchPaintProgram.requestedSubject("Dibuja una pintura"));
        assertNull(SketchPaintProgram.requestedSubject("No pintes el dibujo"));
    }
}
