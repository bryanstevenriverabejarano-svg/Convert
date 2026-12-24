package salve.core.privatefamily;
import org.junit.Test;
import static org.junit.Assert.*;
public class FamilyVaultBytesTest {
    @Test public void exactLimitWorksAndExcessFailsBeforeUnboundedRead() throws Exception {
        byte[] bytes = {1,2,3};
        assertArrayEquals(bytes, FamilyVaultBytes.readBounded(new java.io.ByteArrayInputStream(bytes), 3));
        assertThrows(java.io.IOException.class, () -> FamilyVaultBytes.readBounded(new java.io.ByteArrayInputStream(bytes), 2));
        assertThrows(java.io.IOException.class, () -> FamilyVaultBytes.readBounded(new java.io.ByteArrayInputStream(new byte[10000]), 4096));
    }
}
