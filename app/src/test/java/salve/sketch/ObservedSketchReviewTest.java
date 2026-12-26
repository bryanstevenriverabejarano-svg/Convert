package salve.sketch;

import org.junit.Test;
import static org.junit.Assert.*;

public class ObservedSketchReviewTest {
    @Test public void acceptsOnlyBoundedComparisonAndPrefersBetterGrade() {
        ObservedSketchReview no = ObservedSketchReview.parse("VEREDICTO: NO\nDIFERENCIA: Falta el contorno central");
        ObservedSketchReview partial = ObservedSketchReview.parse("VEREDICTO: PARTIAL\nDIFERENCIA: La forma coincide, faltan detalles");
        assertNotNull(no); assertNotNull(partial); assertTrue(partial.improves(no));
        assertNotNull(ObservedSketchReview.parse("**VEREDICTO:** MATCH\n**DIFERENCIA:** ninguna"));
        assertFalse(no.improves(partial)); assertFalse(partial.improves(partial));
        assertNull(ObservedSketchReview.parse("Aquí tienes: VEREDICTO: MATCH\nDIFERENCIA: ninguna"));
        assertNull(ObservedSketchReview.parse("VEREDICTO: YES\nDIFERENCIA: ninguna"));
        assertNull(ObservedSketchReview.parse("VEREDICTO: MATCH\nDIFERENCIA: ninguna\nextra"));
        assertTrue(ObservedSketchReview.prompt().contains("\nDIFERENCIA:"));
    }
    @Test public void actualShapeProgramMakesNonPersistentPreview() {
        ShapeProgram.Result result = ShapeProgram.parse("circle 50 50 35\nellipse 40 35 6 3\nellipse 63 65 8 4");
        assertTrue(result.isUsable());
        SketchScene scene = SketchScene.observedPreview(result);
        assertNotNull(scene);
        assertTrue(scene.isObservedPreview());
        assertEquals(result.strokes.size(),scene.strokes.size());
        assertTrue(TransientSketchPreview.isKey(scene.key));
        assertSame(scene, SketchScene.fromKey(null, scene.key));
        assertNull(SketchScene.observedPreview(ShapeProgram.parse("circle 50 50 3")));
    }
    @Test public void negatedSearchCannotBecomeExplicitReferenceRequest() {
        SketchLibrary library = SketchLibrary.parse("{\"motifs\":[{\"id\":\"luna\",\"name\":\"Luna\",\"words\":[\"luna\"],\"strokes\":[[0,0,100,100]]}]}");
        assertFalse(SketchRequest.parse("Dibuja la Luna. No busques otra imagen.",library).references);
        assertTrue(SketchRequest.parse("Dibuja la Luna y busca referencias en internet.",library).references);
    }
}
