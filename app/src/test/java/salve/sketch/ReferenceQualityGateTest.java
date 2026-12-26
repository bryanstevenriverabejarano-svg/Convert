package salve.sketch;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class ReferenceQualityGateTest {
    @Test public void rejectsEveryNegativelyReviewedCandidateEvenWhenNotALogo() {
        SketchTalk.Look a = SketchTalk.parseLook("VEO: un conjunto de líneas abstractas\nPARECE_OBJETIVO: no", "casa");
        SketchTalk.Look b = SketchTalk.parseLook("VEO: contorno de un mapa\nPARECE_OBJETIVO: no", "casa");
        SketchTalk.Look c = SketchTalk.parseLook("VEO: una forma sin estructura\nPARECE_OBJETIVO: no", "casa");
        assertEquals(-1, ReferenceQualityGate.firstNonRejected(Arrays.asList(a,b,c)));
        assertTrue(ReferenceQualityGate.rejects(a));
    }

    @Test public void unknownOrMissingVisionDoesNotPretendThereWasARejection() {
        assertEquals(-1, ReferenceQualityGate.firstNonRejected(Collections.emptyList()));
        assertEquals(0, ReferenceQualityGate.firstNonRejected(Arrays.asList(null, SketchTalk.parseLook("VEO: sin detalle"))));
        SketchTalk.Look rejected = SketchTalk.parseLook("VEO: mapa\nPARECE_OBJETIVO: no");
        assertEquals(1, ReferenceQualityGate.firstNonRejected(Arrays.asList(rejected, null)));
        assertFalse(ReferenceQualityGate.rejects(null));
    }

    @Test public void mixedResultsAllowSelectingTheActuallyRecognizableCandidate() {
        SketchTalk.Look bad = SketchTalk.parseLook("VEO: una línea\nPARECE_OBJETIVO: no");
        SketchTalk.Look partial = SketchTalk.parseLook("VEO: techo y puerta\nPARECE_OBJETIVO: un poco");
        assertEquals(1, ReferenceQualityGate.firstNonRejected(Arrays.asList(bad,partial)));
        assertFalse(ReferenceQualityGate.rejects(partial));
    }

    @Test public void finalTransformationCanBeVetoedEvenIfInitialContourWasGood() {
        assertFalse(ReferenceQualityGate.rejects(SketchTalk.parseLook("VEO: casa\nPARECE_OBJETIVO: si")));
        assertTrue(ReferenceQualityGate.rejects(SketchTalk.parseLook("VEO: líneas abstractas\nPARECE_OBJETIVO: no")));
    }

    @Test public void explicitReferencesNeverPermitSilentIconSubstitution() {
        assertFalse(ReferenceQualityGate.permitsIconFallback(true));
        assertTrue(ReferenceQualityGate.permitsIconFallback(false));
    }
}
