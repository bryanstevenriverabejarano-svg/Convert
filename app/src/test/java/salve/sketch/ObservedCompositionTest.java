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
        assertTrue(c.drawingPrompt().contains("exactamente el encabezado # pieza a"));
        assertTrue(ObservedComposition.gbnf().contains("coord ::= "));
    }
    @Test public void rejectsAbsentOrInsufficientLayout() {
        assertNull(ObservedComposition.from(null,1));
        assertNull(ObservedComposition.from(SceneGraph.parse("{\"objetos\":[{\"nombre\":\"objeto\",\"caja\":[0,0,90,90]}]}"),1));
    }
}
