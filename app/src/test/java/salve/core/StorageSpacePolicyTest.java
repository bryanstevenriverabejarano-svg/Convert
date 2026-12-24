package salve.core;

import org.junit.Test;
import static org.junit.Assert.*;

public class StorageSpacePolicyTest {
    @Test public void unknownAndOverflowNeverAuthorize() {
        assertEquals(-1, StorageSpacePolicy.available(1, 0));
        assertEquals(-1, StorageSpacePolicy.available(-1, 4096));
        assertEquals(-1, StorageSpacePolicy.available(Long.MAX_VALUE, 4096));
        assertFalse(StorageSpacePolicy.enough(-1, 0));
        assertFalse(StorageSpacePolicy.enough(Long.MAX_VALUE, -1));
    }

    @Test public void extractionRequiresManifestBytesPlusReserve() {
        long required = StorageSpacePolicy.importRequired(3L * 1024 * 1024 * 1024);
        assertEquals(3L * 1024 * 1024 * 1024 + 256L * 1024 * 1024, required);
        assertFalse(StorageSpacePolicy.enough(required - 1, required));
        assertTrue(StorageSpacePolicy.enough(required, required));
    }

    @Test public void invalidZipOrRequiredSizeRejected() {
        assertThrows(IllegalArgumentException.class, () -> StorageSpacePolicy.estimateExtractBytes(-1));
        assertThrows(IllegalArgumentException.class, () -> StorageSpacePolicy.estimateExtractBytes(Long.MAX_VALUE));
        assertThrows(IllegalArgumentException.class, () -> StorageSpacePolicy.importRequired(Long.MAX_VALUE));
        assertEquals(200, StorageSpacePolicy.estimateExtractBytes(100));
        assertEquals(50L * 1024 * 1024, StorageSpacePolicy.margin(200));
    }
}
