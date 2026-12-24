package salve.data.sync;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Stores the pCloud OAuth bearer token encrypted with an Android Keystore key. */
public final class PCloudCredentialStore {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("^https?://");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("/+$");

    private static final String PREFS = "salve_pcloud_oauth";
    private static final String ALIAS = "salve.pcloud.oauth.v1";
    private static final String TOKEN = "token";
    private static final String IV = "iv";
    private static final String HOST = "host";
    private static final String ACCOUNT = "bound_account";

    private PCloudCredentialStore() {}

    public static synchronized void save(Context context, String accessToken, String apiHost, String account) {
        if (context == null || accessToken == null || accessToken.trim().isEmpty()) {
            throw new IllegalArgumentException("Credencial pCloud ausente");
        }
        String host = normalizeHost(apiHost);
        bindAccount(context, host, account);
        try {
            SecretKey key = key(true);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key);
            byte[] encrypted = cipher.doFinal(accessToken.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            if (!context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(TOKEN, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                    .putString(IV, Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
                    .putString(HOST, host)
                    .commit()) throw new IllegalStateException("No se pudo guardar la autorización");
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo proteger la credencial pCloud", e);
        }
    }

    public static Credentials load(Context context) {
        if (context == null) return null;
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String encrypted = prefs.getString(TOKEN, null);
        String iv = prefs.getString(IV, null);
        String host = prefs.getString(HOST, null);
        if (encrypted == null || iv == null || host == null) return null;
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(false),
                    new GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)));
            String token = new String(cipher.doFinal(Base64.decode(encrypted, Base64.NO_WRAP)),
                    java.nio.charset.StandardCharsets.UTF_8);
            return new Credentials(token, normalizeHost(host));
        } catch (Exception e) {
            return null;
        }
    }

    static synchronized void bindAccount(Context context, String host, String account) {
        if (account == null || !account.matches("[1-9][0-9]{0,20}")) throw new IllegalArgumentException("Cuenta pCloud sin verificar");
        SharedPreferences binding = context.getSharedPreferences(PREFS + "_scope", Context.MODE_PRIVATE);
        String scope = host + ":" + account;
        String old = binding.getString(ACCOUNT, null);
        if (old != null && !old.equals(scope)) throw new IllegalStateException("Otra cuenta pCloud: no se mezclan recuerdos. Usa una instalación separada o una migración autorizada.");
        if (old == null && !binding.edit().putString(ACCOUNT, scope).commit())
            throw new IllegalStateException("No se pudo fijar la cuenta pCloud");
    }
    static String boundAccount(Context context) {
        return context.getSharedPreferences(PREFS + "_scope", Context.MODE_PRIVATE).getString(ACCOUNT, null);
    }

    public static void clear(Context context) {
        if (context != null) { CloudSyncManager.setEnabled(context, false, false); context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit(); }
    }

    static String normalizeHost(String host) {
        if (host == null || host.trim().isEmpty()) return "api.pcloud.com";
        String value = REGEX_2.matcher(REGEX_1.matcher(host.trim().toLowerCase(java.util.Locale.ROOT)).replaceFirst("")).replaceAll("");
        if (!"api.pcloud.com".equals(value) && !"eapi.pcloud.com".equals(value)) {
            throw new IllegalArgumentException("Host pCloud no permitido");
        }
        return value;
    }

    private static SecretKey key(boolean create) throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        java.security.Key existing = store.getKey(ALIAS, null);
        if (existing instanceof SecretKey) return (SecretKey) existing;
        if (!create) throw new IllegalStateException("Clave de autorización no disponible");
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build());
        return generator.generateKey();
    }

    public static final class Credentials {
        public final String accessToken;
        public final String apiHost;
        Credentials(String accessToken, String apiHost) {
            this.accessToken = accessToken;
            this.apiHost = apiHost;
        }
    }
}
