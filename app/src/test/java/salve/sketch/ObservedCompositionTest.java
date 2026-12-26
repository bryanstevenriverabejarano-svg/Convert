package salve.sketch;
import org.junit.Test;
import static org.junit.Assert.*;
import salve.core.visual.SceneGraph;
public class ObservedCompositionTest {
    private static ObservedComposition plan() {
        return ObservedComposition.from(SceneGraph.parse("{\"objetos\":[{\"nombre\":\"superficie\",\"caja\":[5,5,95,95]},{\"nombre\":\"detalle\",\"caja\":[25,30,35,40]},{\"nombre\":\"marca\",\"caja\":[65,65,75,75]}]}"),1f);
    }
    @Test public void actualModelPartsFitRelativeBoxes() {
        ObservedComposition c=plan();assertNotNull(c);
        ShapeProgram.Result raw=ShapeProgram.parse("# pieza a\ncircle 50 50 45\n# pieza b\ncircle 50 50 45\n# pieza c\ncircle 50 50 45");
        ShapeProgram.Result placed=c.place(raw);assertNotNull(placed);
        float[] main=PartPlan.bounds(placed.strokes.subList(placed.parts.get(0).from,placed.parts.get(0).to));
        float[] b=PartPlan.bounds(placed.strokes.subList(placed.parts.get(1).from,placed.parts.get(1).to));
        float[] d=PartPlan.bounds(placed.strokes.subList(placed.parts.get(2).from,placed.parts.get(2).to));
        assertTrue((b[2]-b[0])<(main[2]-main[0])*.2f);
        assertTrue(b[0]>main[0]&&b[2]<main[2]); assertTrue(b[0]<d[0]&&b[1]<d[1]);
    }
    @Test public void refusesUnknownOrDuplicatePartsAndMissingMain() {
        ObservedComposition c=plan();
        assertNull(c.place(ShapeProgram.parse("# pieza a\ncircle 50 50 45\n# pieza b\nline 10 10 90 90\n# inventada\nline 10 90 90 10")));
        assertNull(c.place(ShapeProgram.parse("# pieza a\ncircle 50 50 45\n# pieza a\nline 10 10 90 90\n# pieza b\nline 10 90 90 10")));
        assertNull(c.place(ShapeProgram.parse("# pieza b\ncircle 50 50 45\nline 10 10 90 90\n# pieza c\nline 10 90 90 10")));
    }
    @Test public void promptUsesUniqueExplicitLabelsWithoutDescriptionsInHeadings() {
        ObservedComposition c=plan(); assertEquals(3,c.partCount());
        assertTrue(c.drawingPrompt().contains("pieza a: superficie"));
        assertTrue(c.drawingPrompt().contains("exactamente cada encabezado # pieza a"));
        assertTrue(ObservedComposition.gbnf().contains("coord ::= "));
    }
    @Test public void grammarRequiresEveryPartAndRejectsTruncatedOutput() {
        ObservedComposition c=plan();
        String g=c.drawingGrammar();
        assertTrue(g.startsWith("root ::= groupa \"\\n\" groupb \"\\n\" groupc"));
        assertTrue(g.contains("groupa ::= \"# pieza a\\n\" shape"));
        assertTrue(g.contains("groupc ::= \"# pieza c\\n\" shape"));
        ShapeProgram.Result incomplete=ShapeProgram.parse("# pieza a\ncircle 50 50 45\nline 20 20 80 80\n# pieza b\ncircle 50 50 25");
        assertNotNull(incomplete);
        assertNull(c.place(incomplete)); // cannot silently ignore the third observed part
        ShapeProgram.Result complete=ShapeProgram.parse("# pieza a\ncircle 50 50 45\n# pieza b\nellipse 50 50 30 20\n# pieza c\npoly 0 0 100 0 50 100");
        assertNotNull(c.place(complete));
    }
    @Test public void twoPartsRequireAtLeastThreeStrokes() {
        ObservedComposition c=ObservedComposition.from(SceneGraph.parse("{\"objetos\":[{\"nombre\":\"figura\",\"caja\":[5,5,95,95]},{\"nombre\":\"detalle\",\"caja\":[15,20,30,40]}]}"),1f);
        assertNotNull(c);
        assertTrue(c.drawingGrammar().contains("groupa ::= \"# pieza a\\n\" shape \"\\n\" shape"));
        assertNull(c.place(ShapeProgram.parse("# pieza a\ncircle 50 50 45\n# pieza b\ncircle 50 50 25")));
        assertNotNull(c.place(ShapeProgram.parse("# pieza a\ncircle 50 50 45\nline 20 20 80 80\n# pieza b\ncircle 50 50 25")));
    }
    @Test public void rejectsAbsentOrInsufficientLayout() {
        assertNull(ObservedComposition.from(null,1));
        assertNull(ObservedComposition.from(SceneGraph.parse("{\"objetos\":[{\"nombre\":\"objeto\",\"caja\":[0,0,90,90]}]}"),1));
    }

    @Test public void imaginedPlanUsesSameBoxFittingAndIndependentGeometry() {
        String brief="Crea un dibujo original de un triángulo grande arriba y dos círculos separados abajo.";
        assertTrue(ObservedComposition.imaginationPrompt(brief,"círculos duplicados").contains("círculos duplicados"));
        ObservedComposition c=ObservedComposition.from(SceneGraph.parse("{\"objetos\":[{\"nombre\":\"triangulo\",\"caja\":[10,5,90,40]},{\"nombre\":\"circulo\",\"caja\":[10,60,35,85]},{\"nombre\":\"circulo\",\"caja\":[65,60,90,85]}]}"),1f);
        assertNotNull(c);
        assertTrue(c.originalDrawingPrompt(brief).contains("composición imaginada"));
        assertTrue(c.originalDrawingPrompt(brief).contains("pieza c"));
        ShapeProgram.Result placed=c.place(ShapeProgram.parse("# pieza a\npoly 10 90 50 10 90 90\n# pieza b\ncircle 50 50 40\n# pieza c\ncircle 50 50 40"));
        assertNotNull(placed);
        assertEquals(0,CompositionGeometryEvidence.check(brief,placed.strokes).failures());
        assertNull(c.place(ShapeProgram.parse("# pieza a\npoly 10 90 50 10 90 90\n# pieza b\ncircle 50 50 40\ncircle 50 25 15")));
    }
}
