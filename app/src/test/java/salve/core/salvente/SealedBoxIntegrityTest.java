package salve.core.salvente;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import org.junit.Test;
import static org.junit.Assert.*;

public class SealedBoxIntegrityTest {
    private static char[] phrase() { return "frase de prueba ficticia".toCharArray(); }
    @Test public void publicMagicCannotChangeTheOnDiskFormat() throws Exception {
        byte original = SealedBox.MAGIC[0];
        try {
            SealedBox.MAGIC[0] = 'Z';
            byte[] plain = {1, 2, 3};
            byte[] sealed = SealedBox.seal(plain, phrase(), new SecureRandom(), SealedBox.MIN_ITERATIONS);
            assertArrayEquals("SLVB1".getBytes(StandardCharsets.US_ASCII),
                    java.util.Arrays.copyOf(sealed, 5));
            assertArrayEquals(plain, SealedBox.open(sealed, phrase()));
        } finally { SealedBox.MAGIC[0] = original; }
    }
    @Test public void sealingCannotEmitAFormatTheReaderRejects() {
        assertThrows(IllegalArgumentException.class, () -> SealedBox.seal(new byte[1],
                phrase(), new SecureRandom(), SealedBox.MIN_ITERATIONS - 1));
    }
    @Test public void existingFormatRejectsTamperAndWrongPhrase() throws Exception {
        byte[] plain = {9, 8, 7};
        byte[] sealed = SealedBox.seal(plain, phrase(), new SecureRandom(), SealedBox.MIN_ITERATIONS);
        assertArrayEquals(plain, SealedBox.open(sealed, phrase()));
        byte[] changed = sealed.clone();
        changed[changed.length - 1] ^= 1;
        assertThrows(IllegalArgumentException.class, () -> SealedBox.open(changed, phrase()));
        assertThrows(IllegalArgumentException.class, () -> SealedBox.open(sealed, "frase falsa también larga".toCharArray()));
    }
}
