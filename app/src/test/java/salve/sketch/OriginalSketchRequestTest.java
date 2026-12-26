package salve.sketch;

import org.junit.Test;
import static org.junit.Assert.*;

public class OriginalSketchRequestTest {
    @Test public void originalCreationRetainsEveryWordAndRelationship() {
        String brief = "Crea un dibujo original de un faro sobre una montaña con dos puentes a cada lado. Muéstralo en el chat.";
        assertEquals(brief, OriginalSketchRequest.brief(brief));
        String plan = OriginalSketchRequest.prompt(brief, "");
        assertTrue(plan.contains(brief));
        assertTrue(plan.contains("dos puentes a cada lado"));
        assertTrue(OriginalSketchRequest.reviewPrompt(brief).contains(brief));
    }

    @Test public void explicitCompositionRetainsCountsAndPlacement() {
        String brief = "Dibuja una composición con tres estrellas arriba y un rectángulo abajo, unidos por líneas.";
        assertEquals(brief, OriginalSketchRequest.brief(brief));
        assertTrue(OriginalSketchRequest.prompt(brief, "Falta una estrella").contains("Falta una estrella"));
    }

    @Test public void compoundLocalSpatialRequestPreservesFullInstruction() {
        String brief = "Dibuja un barco sobre una ola con una gaviota delante de la vela. No uses internet.";
        assertEquals(brief, OriginalSketchRequest.brief(brief));
    }

    @Test public void simpleMotifsDiscussionAndReferencesStayOnExistingRoutes() {
        assertEquals("", OriginalSketchRequest.brief("Dibuja un árbol. No uses internet."));
        assertEquals("", OriginalSketchRequest.brief("Explica cómo crear un dibujo original."));
        assertEquals("", OriginalSketchRequest.brief("No dibujes una composición."));
        assertEquals("", OriginalSketchRequest.brief("Dibuja una escena con referencias de internet."));
        assertEquals("", OriginalSketchRequest.brief("Cuéntame un cuento y crea un dibujo original."));
        assertEquals("", OriginalSketchRequest.brief("Crea un plan de investigación."));
        assertEquals("", OriginalSketchRequest.brief("Dibuja una escena de la foto."));
        assertEquals("", OriginalSketchRequest.brief("Dibuja una escena de mi escritorio de memoria."));
        assertEquals("Dibuja una escena inventada con un cohete y una luna", OriginalSketchRequest.brief("Dibuja una escena inventada con un cohete y una luna"));
    }

    @Test public void temporaryOriginalPreviewNeverBecomesLearnedMotif() {
        ShapeProgram.Result shapes = ShapeProgram.parse("circle 25 25 10\nrect 45 45 20 20\nline 15 15 80 80");
        SketchScene scene = SketchScene.originalPreview(shapes);
        assertNotNull(scene);
        assertTrue(scene.isObservedPreview());
        assertTrue(scene.title.contains("composición original"));
        assertSame(scene, TransientSketchPreview.resolve(scene.key));
        assertNull(SketchScene.originalPreview(ShapeProgram.parse("path 20 20 20 20")));
    }

    @Test public void reviewRankingRejectsUnknownAsEvidenceAndDoesNotPromoteRegressions() {
        assertEquals(0, OriginalSketchRequest.reviewRank(null));
        assertEquals(0, OriginalSketchRequest.reviewRank(SketchTalk.parseLook("respuesta sin grado")));
        assertTrue(OriginalSketchRequest.reviewRank(SketchTalk.parseLook("VEO: círculo y rectángulo\nPARECE_OBJETIVO: un poco"))
                > OriginalSketchRequest.reviewRank(SketchTalk.parseLook("VEO: círculo\nPARECE_OBJETIVO: no")));
        assertTrue(OriginalSketchRequest.reviewRank(SketchTalk.parseLook("VEO: círculo y rectángulo\nPARECE_OBJETIVO: si"))
                > OriginalSketchRequest.reviewRank(SketchTalk.parseLook("VEO: círculo\nPARECE_OBJETIVO: un poco")));
    }

    @Test public void independentGeometryCanGiveCorrectionFeedbackWithoutVision() {
        assertFalse(OriginalSketchRequest.reviewBeforeCorrection(true, 2));
        assertTrue(OriginalSketchRequest.needsCorrection(true, 2, 0));
        assertFalse(OriginalSketchRequest.reviewBeforeCorrection(false, 0));
        assertTrue(OriginalSketchRequest.needsCorrection(false, 0, 0));
        // With no geometry defect or no applicable geometric checks, review is still needed.
        assertTrue(OriginalSketchRequest.reviewBeforeCorrection(true, 0));
        assertFalse(OriginalSketchRequest.needsCorrection(true, 0, 3));
        assertTrue(OriginalSketchRequest.needsCorrection(true, 0, 2));
        assertFalse(OriginalSketchRequest.needsCorrection(true, 0, 0));
    }

    @Test public void worseGeometryNeverNeedsVisionToLoseAndBetterGeometryWins() {
        assertEquals(OriginalSketchRequest.GeometryChoice.FIRST,
                OriginalSketchRequest.compareGeometry(true, 1, 2));
        assertEquals(OriginalSketchRequest.GeometryChoice.SECOND,
                OriginalSketchRequest.compareGeometry(true, 2, 1));
        assertEquals(OriginalSketchRequest.GeometryChoice.SECOND,
                OriginalSketchRequest.compareGeometry(false, 0, 1));
    }

    @Test public void equalGeometryRetainsTheComparisonAndPrefersOnlyStrictlyBetterVisualGrade() {
        assertEquals(OriginalSketchRequest.GeometryChoice.REVIEW_BOTH,
                OriginalSketchRequest.compareGeometry(true, 0, 0));
        assertEquals(OriginalSketchRequest.GeometryChoice.REVIEW_BOTH,
                OriginalSketchRequest.compareGeometry(true, 1, 1));
        assertFalse(OriginalSketchRequest.preferOnTie(3, 0));
        assertFalse(OriginalSketchRequest.preferOnTie(2, 2));
        assertTrue(OriginalSketchRequest.preferOnTie(1, 3));
    }

    @Test public void actualGeometryDefectIsDecisiveEvenWhenModelReviewWouldHaveSaidYes() {
        String brief = "Crea un dibujo original de un triángulo arriba y dos círculos separados abajo.";
        ShapeProgram.Result incomplete = ShapeProgram.parse("circle 25 25 10\nline 15 15 80 80");
        ShapeProgram.Result full = ShapeProgram.parse("poly 20 30 50 0 80 30\ncircle 25 75 12\ncircle 75 75 12");
        CompositionGeometryEvidence.Result before = CompositionGeometryEvidence.check(brief, incomplete.strokes);
        CompositionGeometryEvidence.Result after = CompositionGeometryEvidence.check(brief, full.strokes);
        assertTrue(before.failures() > after.failures());
        assertFalse(OriginalSketchRequest.reviewBeforeCorrection(true, before.failures()));
        assertEquals(OriginalSketchRequest.GeometryChoice.SECOND,
                OriginalSketchRequest.compareGeometry(true, before.failures(), after.failures()));
    }
}
