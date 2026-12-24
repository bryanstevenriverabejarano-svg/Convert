package salve.sketch;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.Collections;
import java.io.IOException;
import org.junit.Test;

/** Regression contracts using only synthetic text, geometry and bytes. */
public class SketchAudit09MTest {
    @Test public void storyDoesNotAuthorizeLearnedContours() throws Exception {
        SketchLibrary.Motif privateMotif = new SketchLibrary.Motif("secreto", "secreto",
                SketchLibrary.Place.ANY, 1, false, Collections.singletonList("secreto"),
                new float[][]{{0,0,100,100}}, "photo");
        SketchLibrary library = SketchTestAssets.library().withLearned(Collections.singletonList(privateMotif));
        String text = "Era un secreto.";
        assertEquals(text, StoryIllustrator.annotate(text, library, false));
        assertTrue(StoryIllustrator.annotate("Había un castillo.", library, false).contains("salve_draw:castillo"));
    }

    @Test public void quotedOrNegatedLookAndControlCannotInvokeDrawingInspection() {
        assertEquals(SketchTalk.Kind.NONE, SketchTalk.parse("«mira tu dibujo»"));
        assertEquals(SketchTalk.Kind.NONE, SketchTalk.parse("no mires tu dibujo, mira tu dibujo es un ejemplo"));
        assertEquals(SketchTalk.Kind.NONE, SketchTalk.parse("mira tu dibujo\u202e"));
        assertEquals(SketchTalk.Kind.LOOK, SketchTalk.parse("mira tu dibujo, ¿qué ves?"));
        assertEquals(SketchTalk.Kind.WHY, SketchTalk.parse("¿Por qué lo dibujaste así?"));
    }

    @Test public void contradictoryBoxDoesNotAuthorizeCrop() {
        assertNull(SketchTalk.parseBox("CAJA: 20 10 70 95\nCAJA: no"));
        assertNull(SketchTalk.parseBox("«CAJA: 20 10 70 95»"));
        assertArrayEquals(new float[]{.2f,.1f,.7f,.95f}, SketchTalk.parseBox("CAJA: 20 10 70 95"), 1e-4f);
    }

    @Test public void ambiguousCritiqueCannotConfirmOrSelectPart() {
        SelfCritique.Verdict ambiguous = SelfCritique.parse("SE_RECONOCE: si\nSE_RECONOCE: no\nPEOR: todo", Arrays.asList("puerta"));
        assertFalse(ambiguous.assessed);
        assertNull(ambiguous.worst);
        assertFalse(SelfCritique.parse("sin respuesta", Arrays.asList("puerta")).assessed);
        SelfCritique.Verdict negatedPart=SelfCritique.parse("SE_RECONOCE: no\nPEOR: no es la puerta", Arrays.asList("puerta"));
        assertNull(negatedPart.worst);
        SelfCritique.Verdict legitimate=SelfCritique.parse("SE_RECONOCE: no\nPEOR: la puerta", Arrays.asList("puerta"));
        assertTrue(legitimate.assessed);
        assertEquals("puerta",legitimate.worst);
    }

    @Test public void duplicateMissingDoesNotChangeAnExistingPart() {
        assertTrue(PartPlan.missing("FALTA: puerta\nFALTA: nada", Arrays.asList("puerta")).isEmpty());
        assertTrue(PartPlan.missing("FALTA: no puerta", Arrays.asList("puerta")).isEmpty());
        assertEquals(Arrays.asList("puerta"), PartPlan.missing("VEO: cruz\nFALTA: puerta", Arrays.asList("puerta")));
    }

    @Test public void typedIconMetadataAndBrandExclusionAreIndependent() {
        String valid="{\"n\":\"window\",\"a\":1,\"s\":[[0,0,100,100]]}";
        String wrongNumber="{\"n\":\"fake\",\"a\":\"1\",\"s\":[[0,0,100,100]]}";
        String wrongPoint="{\"n\":\"fake2\",\"a\":1,\"s\":[[\"0\",0,100,100]]}";
        String brand="{\"n\":\"brand-x\",\"a\":1,\"s\":[[0,0,100,100]]}";
        IconLibrary icons=IconLibrary.parse("{\"icons\":["+valid+","+wrongNumber+","+wrongPoint+","+brand+"]}");
        assertEquals(1,icons.size());
        assertNotNull(icons.find("window"));
    }

    @Test public void cancelledCachedThumbnailCannotReturnBytes() throws Exception {
        ImageReferenceSearch search = new ImageReferenceSearch((u,m)->{throw new AssertionError("no net");});
        ImageReferenceSearch.Candidate c=ImageReferenceSearch.Candidate.fromScreen("x",new byte[]{1,2},"",0);
        Thread.currentThread().interrupt();
        try { search.download(c,10); fail("cancelled"); }
        catch(IOException expected) { assertTrue(Thread.currentThread().isInterrupted()); }
        finally { Thread.interrupted(); }
        assertArrayEquals(new byte[]{1,2},search.download(c,10));
    }
}
