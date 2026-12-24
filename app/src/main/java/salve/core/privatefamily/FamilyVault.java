package salve.core.privatefamily;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** Credenciales mTLS y ubicaciones de nodos, cifradas con Android Keystore en noBackupFilesDir (fuera de copias). */
public final class FamilyVault {
    private static final Object LOCK = new Object();
    private static final String ALIAS = "salve.private.family.v1";
    private static final int NONCE_BYTES = 12, TAG_BYTES = 16;
    static final int MAX_FILE_BYTES = 2 * 1024 * 1024;
    private final AtomicFile file;
    /** Identidad mTLS del móvil para un nodo (DER en base64) y su dirección remota opcional. */
    public static final class Credential {
        public String remote = "", ca = "", cert = "", key = "";
    }
    public static final class Data {
        public long revision;
        public Map<String, Credential> credentials = new HashMap<>();
        /** Última ubicación recibida de cada nodo (JSON de PrivateLocation) y su versión. */
        public Map<String, String> locations = new HashMap<>();
        public Map<String, String> versions = new HashMap<>();
        public Map<String, Long> receivedAt = new HashMap<>();
    }
    public FamilyVault(Context context) { file = new AtomicFile(new File(context.getNoBackupFilesDir(), "private-family.enc")); }
    public Data read() {
        synchronized (LOCK) {
            try {
                byte[] bytes;
                // openRead honors AtomicFile's recovery protocol. Bound even if the file grows
                // between checking its size and opening it.
                try (FileInputStream input = file.openRead()) {
                    bytes = FamilyVaultBytes.readBounded(input, MAX_FILE_BYTES);
                } catch (FileNotFoundException missing) {
                    File base = file.getBaseFile();
                    if (!base.exists() && !new File(base.getPath() + ".bak").exists()
                            && !new File(base.getPath() + ".new").exists()) return new Data();
                    throw missing;
                }
                if (bytes.length < NONCE_BYTES + TAG_BYTES) throw new IOException("Configuración privada incompleta");
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Arrays.copyOf(bytes, NONCE_BYTES)));
                Data data = new Gson().fromJson(new String(cipher.doFinal(bytes, NONCE_BYTES, bytes.length - NONCE_BYTES), StandardCharsets.UTF_8), Data.class);
                if (data == null) throw new IOException("Configuración privada incompleta");
                if (data.credentials == null) data.credentials = new HashMap<>();
                if (data.locations == null) data.locations = new HashMap<>();
                if (data.versions == null) data.versions = new HashMap<>();
                if (data.receivedAt == null) data.receivedAt = new HashMap<>();
                return data;
            } catch (Exception unreadable) { throw new IllegalStateException("No se pudo abrir la configuración privada"); }
        }
    }
    public void edit(java.util.function.Consumer<Data> change) {
        editIf(data -> { change.accept(data); return true; });
    }
    /** A validated unchanged response never writes or replaces the encrypted file. */
    public boolean editIf(java.util.function.Predicate<Data> change) {
        synchronized (LOCK) {
            Data data = read(); if (!change.test(data)) return false;
            if (data.revision < 0 || data.revision == Long.MAX_VALUE)
                throw new IllegalStateException("Revisión de configuración privada inválida");
            data.revision++;
            FileOutputStream output = null;
            try {
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE, key());
                byte[] plain = new Gson().toJson(data).getBytes(StandardCharsets.UTF_8);
                if (plain.length > MAX_FILE_BYTES - NONCE_BYTES - TAG_BYTES)
                    throw new IOException("Configuración privada demasiado grande");
                byte[] encrypted = cipher.doFinal(plain);
                if (cipher.getIV().length != NONCE_BYTES || encrypted.length > MAX_FILE_BYTES - NONCE_BYTES)
                    throw new IOException("Configuración privada fuera de límites");
                output = file.startWrite(); output.write(cipher.getIV()); output.write(encrypted); file.finishWrite(output);
                return true;
            } catch (Exception failure) { if (output != null) file.failWrite(output); throw new IllegalStateException("No se pudo guardar la configuración privada"); }
        }
    }
    public void forget() { synchronized (LOCK) { file.delete(); } }
    private static SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore"); store.load(null);
        java.security.Key existing = store.getKey(ALIAS, null); if (existing instanceof SecretKey) return (SecretKey) existing;
        KeyGenerator generator = KeyGenerator.getInstance("AES", "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }
}
