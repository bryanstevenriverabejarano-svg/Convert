package salve.core.embeddings;

import org.junit.Test;
import static org.junit.Assert.*;

public class EmbeddingAdmissionIntegrityTest {
    @Test public void extremeThresholdCannotWrapAndPermitLoading() {
        assertFalse(EmbeddingMemoryPolicy.allows(1, Long.MAX_VALUE, Long.MAX_VALUE, false, false));
    }
    @Test public void negativeThresholdIsInvalidRatherThanMissing() {
        assertFalse(EmbeddingMemoryPolicy.allows(1024 * EmbeddingMemoryPolicy.MIB,
                2048 * EmbeddingMemoryPolicy.MIB, -1, false, false));
    }
    @Test public void exactHeadroomStillAllowed() {
        long need = EmbeddingMemoryPolicy.ANDROID_RESERVE + EmbeddingMemoryPolicy.LOAD_HEADROOM;
        assertTrue(EmbeddingMemoryPolicy.allows(need, need, 0, false, false));
        assertFalse(EmbeddingMemoryPolicy.allows(need - 1, need, 0, false, false));
        assertFalse(EmbeddingMemoryPolicy.allows(need, need, 0, true, true));
    }
}
