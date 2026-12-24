package salve.data.sync;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import salve.data.db.MemorySyncStateDao;
import salve.data.db.MemorySyncStateEntity;
import salve.data.db.RecuerdoEntity;

/** A tombstone and its encrypted, local-only cleanup receipt commit in the same Room transaction. */
public final class MemoryRevocationQueue {
    private static final String PREFIX = "revoke_v1:", ALIAS = "salve.memory.revocation.v1";
    private MemoryRevocationQueue() {}
    public static String enqueue(MemorySyncStateDao states, List<RecuerdoEntity> rows, long time) {
        if (rows.isEmpty()) return null;
        try {
            // Only the exact IDs and original text needed for local derived-copy removal.
            List<RecuerdoEntity> originals = new ArrayList<>();
            for (RecuerdoEntity row : rows) {
                RecuerdoEntity copy = new RecuerdoEntity(); copy.id = row.id; copy.frase = row.frase;
                originals.add(copy);
            }
            byte[] data = new Gson().toJson(originals).getBytes(StandardCharsets.UTF_8);
            if (data.length > 512_000) throw new IllegalArgumentException("Revocación demasiado grande");
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(true));
            byte[] encrypted = cipher.doFinal(data);
            java.util.Arrays.fill(data, (byte) 0);
            String key = PREFIX + Base64.encodeToString(ByteBuffer.allocate(12 + encrypted.length)
                    .put(cipher.getIV()).put(encrypted).array(), Base64.NO_WRAP);
            states.put(MemorySyncStateEntity.of(key, time, false));
            return key;
        } catch (Exception failure) { throw new IllegalStateException("No se pudo proteger la revocación local", failure); }
    }

    public interface Cleanup { boolean remove(List<Integer> ids, List<RecuerdoEntity> originals); }
    public static synchronized boolean drain(MemorySyncStateDao states, Cleanup cleanup) {
        boolean complete = true;
        for (MemorySyncStateEntity receipt : states.pendingRevocations()) {
            try {
                byte[] data = Base64.decode(receipt.key.substring(PREFIX.length()), Base64.NO_WRAP);
                if (data.length <= 28 || data.length > 512_028) throw new IllegalArgumentException();
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE, key(false), new GCMParameterSpec(128, data, 0, 12));
                byte[] plain = cipher.doFinal(data, 12, data.length - 12);
                List<RecuerdoEntity> rows;
                try { rows = new Gson().fromJson(new String(plain, StandardCharsets.UTF_8),
                        new TypeToken<List<RecuerdoEntity>>(){}.getType()); }
                finally { java.util.Arrays.fill(plain, (byte) 0); }
                List<Integer> ids = new ArrayList<>();
                for (RecuerdoEntity row : rows) { if (row.id <= 0) throw new IllegalArgumentException(); ids.add(row.id); }
                if (!ids.isEmpty() && cleanup.remove(ids, rows)) states.remove(receipt.key);
                else complete = false;
            } catch (Exception unavailable) { complete = false; }
        }
        return complete && states.pendingRevocations().isEmpty();
    }

    private static synchronized SecretKey key(boolean create) throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore"); store.load(null);
        java.security.Key existing = store.getKey(ALIAS, null);
        if (existing instanceof SecretKey) return (SecretKey) existing;
        if (!create) throw new IllegalStateException("Clave de revocación no disponible");
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build());
        return generator.generateKey();
    }
}
