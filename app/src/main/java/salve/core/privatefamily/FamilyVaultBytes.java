package salve.core.privatefamily;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** Bounded encrypted-file reader, isolated to exercise the exact storage boundary on JVM. */
final class FamilyVaultBytes {
    private FamilyVaultBytes() { }
    static byte[] readBounded(InputStream input, int maxBytes) throws IOException {
        if (maxBytes < 0) throw new IllegalArgumentException("Límite inválido");
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(maxBytes, 8192));
        byte[] buffer = new byte[4096];
        int n;
        while ((n = input.read(buffer)) != -1) {
            if (n == 0) { // A nonstandard stream cannot spin forever.
                int one = input.read();
                if (one == -1) break;
                if (out.size() == maxBytes) throw new IOException("Configuración privada demasiado grande");
                out.write(one);
                continue;
            }
            if (n > maxBytes - out.size()) throw new IOException("Configuración privada demasiado grande");
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }
}
