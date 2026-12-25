package salve.core.mind;

import org.junit.Test;
import static org.junit.Assert.*;

public class EmbeddingCalibrationIntegrityTest {
    private static float[] topic(String s) {
        float[] v = new float[EmbeddingCalibration.DOCS.length];
        for (int i = 0; i < v.length; i++)
            if (s.equals(EmbeddingCalibration.DOCS[i]) || s.equals(EmbeddingCalibration.QUERIES[i])) v[i] = 1;
        return v;
    }

    @Test public void rejectsZeroVectorRatherThanPassingSevenOfEight() {
        EmbeddingCalibration.Result r = EmbeddingCalibration.run(s ->
                s.equals(EmbeddingCalibration.DOCS[0]) ? new float[8] : topic(s));
        assertFalse(r.passed);
        assertNotNull(r.error);
    }
    @Test public void nonFiniteEvidenceProducesFailureNotNaNStats() {
        EmbeddingCalibration.Result r = EmbeddingCalibration.run(s ->
                s.equals(EmbeddingCalibration.DOCS[0]) ? new float[]{Float.NaN,0,0,0,0,0,0,0} : topic(s));
        assertFalse(r.passed);
        assertNotNull(r.error);
        assertTrue(Double.isFinite(r.meanMargin));
    }
    @Test public void invalidCosineCannotBecomeSurprise() {
        EmbeddingCalibration.Result r = EmbeddingCalibration.run(EmbeddingCalibrationIntegrityTest::topic);
        assertTrue(r.passed);
        assertEquals(-1, r.surprise(Double.NaN), 0);
        assertEquals(-1, r.surprise(Double.POSITIVE_INFINITY), 0);
    }
}
