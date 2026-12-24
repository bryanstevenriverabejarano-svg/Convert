package salve.core;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** AES-GCM envelope. A fixed record number is authenticated to prevent swapping diary entries. */
final class DiaryCipher {
    private DiaryCipher() {}
    static String seal(SecretKey key, int index, String text) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key);
        cipher.updateAAD(ByteBuffer.allocate(4).putInt(index).array());
        byte[] ciphertext = cipher.doFinal(text.getBytes(StandardCharsets.UTF_8));
        byte[] iv = cipher.getIV();
        if (iv.length != 12) throw new IllegalStateException("IV inválido");
        return Base64.getEncoder().encodeToString(ByteBuffer.allocate(12 + ciphertext.length).put(iv).put(ciphertext).array());
    }
    static String open(SecretKey key, int index, String envelope) throws Exception {
        byte[] data = Base64.getDecoder().decode(envelope);
        if (data.length < 28) throw new IllegalArgumentException("Entrada incompleta");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, data, 0, 12));
        cipher.updateAAD(ByteBuffer.allocate(4).putInt(index).array());
        return new String(cipher.doFinal(data, 12, data.length - 12), StandardCharsets.UTF_8);
    }
}
