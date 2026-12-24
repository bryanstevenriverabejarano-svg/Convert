package salve.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Log;
import java.security.KeyStore;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/**
 * New diary entries are encrypted at rest using this device's Android Keystore.
 * Existing encoded entries are preserved, NOT represented as encrypted.
 * Encryption at rest does not authorize revealing the text in a conversation.
 */
public class DiarioSecreto {
    private static final String LEGACY = "salve_diario_secreto";
    private static final String ENCRYPTED = "salve_diario_cifrado";
    private static final String ALIAS = "salve.diary.v1";
    private static final Object LOCK = new Object();
    private final SharedPreferences legacy, encrypted;
    private final CodificadorBinario codificador;

    public DiarioSecreto(Context context) {
        legacy = context.getSharedPreferences(LEGACY, Context.MODE_PRIVATE);
        encrypted = context.getSharedPreferences(ENCRYPTED, Context.MODE_PRIVATE);
        codificador = new CodificadorBinario(context);
    }

    /** The count and record are an atomic commit across all instances; never fall back to plaintext. */
    public boolean escribir(String pensamiento) {
        if (pensamiento == null || pensamiento.trim().isEmpty()) return false;
        synchronized (LOCK) {
            try {
                int index = encrypted.getInt("total", 0);
                if (index < 0 || index == Integer.MAX_VALUE || encrypted.contains("entrada_" + index))
                    throw new IllegalStateException("Índice de diario inválido");
                String text = "[" + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(new Date()) + "] " + pensamiento;
                String sealed = DiaryCipher.seal(key(index == 0), index, text);
                return encrypted.edit().putString("entrada_" + index, sealed).putInt("total", index + 1).commit();
            } catch (Exception failure) {
                Log.w("Salve/Diario", "Escritura cifrada no confirmada: " + failure.getClass().getSimpleName());
                return false;
            }
        }
    }

    public boolean escribirAutoCritica(String narrativa) {
        return narrativa != null && !narrativa.trim().isEmpty() && escribir("AUTO-CRÍTICA · " + narrativa.trim());
    }

    private String readEncrypted(int index) {
        try { return DiaryCipher.open(key(false), index, encrypted.getString("entrada_" + index, "")); }
        catch (Exception unavailable) { return "[Entrada cifrada no disponible; se conserva el original]"; }
    }

    public List<String> leerTodoDecodificado() {
        synchronized (LOCK) {
            List<String> result = new ArrayList<>();
            for (int i = 0; i < legacy.getInt("total", 0); i++)
                result.add(codificador.decodificar(legacy.getString("entrada_" + i, "")));
            for (int i = 0; i < encrypted.getInt("total", 0); i++) result.add(readEncrypted(i));
            return result;
        }
    }

    public int totalEntradas() {
        synchronized (LOCK) { return legacy.getInt("total", 0) + encrypted.getInt("total", 0); }
    }

    public String ultimaEntrada() {
        synchronized (LOCK) {
            int n = encrypted.getInt("total", 0);
            if (n > 0) return readEncrypted(n - 1);
            n = legacy.getInt("total", 0);
            return n > 0 ? codificador.decodificar(legacy.getString("entrada_" + (n - 1), "")) : "[Nada aún]";
        }
    }

    private static SecretKey key(boolean create) throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        java.security.Key existing = store.getKey(ALIAS, null);
        if (existing instanceof SecretKey) return (SecretKey) existing;
        if (!create) throw new IllegalStateException("Clave de diario no disponible");
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build());
        return generator.generateKey();
    }
}
