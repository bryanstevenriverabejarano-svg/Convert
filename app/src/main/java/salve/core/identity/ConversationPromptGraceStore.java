package salve.core.identity;

import android.app.KeyguardManager;
import android.content.Context;
import android.os.Build;
import android.os.SystemClock;
import android.os.UserManager;
import android.provider.Settings;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Locally stores only an absolute deadline, encrypted by an Android auth-bound key.
 * Decryption is an OS-backed proof for prompt suppression, NOT an authorization token.
 * The file is in noBackup and has no path to the cloud. */
final class ConversationPromptGraceStore {
    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String ALIAS = "salve_opening_prompt_grace_v1";
    private static final byte[] AAD = "salve-opening-prompt-grace-v1".getBytes(StandardCharsets.UTF_8);
    private static final int ENVELOPE_VERSION = 1;
    private static final int MAX_FILE_BYTES = 512;
    private final Context app;
    private final AtomicFile file;
    private boolean revoked;

    ConversationPromptGraceStore(Context context) {
        app = context.getApplicationContext();
        file = new AtomicFile(new File(app.getNoBackupFilesDir(), "opening_prompt_grace.bin"));
    }

    boolean supported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && bootMarkerAvailable() && deviceReady();
    }

    boolean bootMarkerAvailable() { return bootCount() >= 0; }
    boolean deviceReady() { return unlocked(); }

    /** Caller must have just completed a dedicated strong OS credential prompt. */
    synchronized boolean activate(int hours) {
        if (hours < 1 || hours > 5 || !supported()) return false;
        revoke();
        long duration = hours * 60L * 60L * 1000L;
        try {
            KeyStore store = keyStore();
            if (store.containsAlias(ALIAS)) store.deleteEntry(ALIAS);
            KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
            generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setUserAuthenticationRequired(true)
                    .setUserAuthenticationParameters((int) (duration / 1000L),
                            KeyProperties.AUTH_BIOMETRIC_STRONG | KeyProperties.AUTH_DEVICE_CREDENTIAL)
                    .setUnlockedDeviceRequired(true)
                    .build());
            SecretKey key = generator.generateKey();
            ConversationPromptGrace record = new ConversationPromptGrace(System.currentTimeMillis(),
                    SystemClock.elapsedRealtime(), duration, bootCount());
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key);
            cipher.updateAAD(AAD);
            byte[] encrypted = cipher.doFinal(record.encode()), iv = cipher.getIV();
            if (iv == null || iv.length != 12 || encrypted.length > MAX_FILE_BYTES - 20)
                throw new IllegalArgumentException("Invalid grace envelope");
            byte[] payload = ByteBuffer.allocate(4 + 4 + iv.length + encrypted.length)
                    .putInt(ENVELOPE_VERSION).putInt(iv.length).put(iv).put(encrypted).array();
            FileOutputStream out = null;
            try {
                out = file.startWrite();
                out.write(payload);
                file.finishWrite(out);
            } catch (Exception failure) {
                if (out != null) file.failWrite(out);
                throw failure;
            }
            revoked = false;
            return remaining() > 0;
        } catch (Exception unavailable) {
            revoke();
            return false;
        }
    }

    synchronized long remaining() {
        if (revoked || !hasStoredEnvelope()) return 0L;
        if (!supported()) {
            revoke();
            return 0L;
        }
        try {
            File base = file.getBaseFile();
            if (base.length() > MAX_FILE_BYTES) throw new IllegalArgumentException("Oversized grace record");
            byte[] payload = file.readFully();
            if (payload.length < 36 || payload.length > MAX_FILE_BYTES) throw new IllegalArgumentException("Invalid envelope");
            ByteBuffer data = ByteBuffer.wrap(payload);
            if (data.getInt() != ENVELOPE_VERSION || data.getInt() != 12) throw new IllegalArgumentException("Invalid grace version");
            byte[] iv = new byte[12], encrypted = new byte[data.remaining() - 12];
            data.get(iv).get(encrypted);
            Key key = keyStore().getKey(ALIAS, null);
            if (!(key instanceof SecretKey)) throw new IllegalArgumentException("Missing grace key");
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
            cipher.updateAAD(AAD);
            ConversationPromptGrace record = ConversationPromptGrace.decode(cipher.doFinal(encrypted));
            long remaining = record.remaining(System.currentTimeMillis(), SystemClock.elapsedRealtime(),
                    bootCount(), unlocked(), true);
            if (remaining <= 0) revoke();
            return remaining;
        } catch (Exception invalidOrLocked) {
            // Invalidated credentials, a reboot, corruption or an inaccessible key fail closed.
            revoke();
            return 0L;
        }
    }

    /** Both the encrypted file and its key are erased. No owner/session permission is changed. */
    synchronized boolean revoke() {
        revoked = true;
        boolean hadFile = hasStoredEnvelope();
        try { file.delete(); } catch (RuntimeException ignored) { }
        if (!hadFile && !hasStoredEnvelope()) return true;
        boolean noKey = false;
        try {
            KeyStore store = keyStore();
            if (store.containsAlias(ALIAS)) store.deleteEntry(ALIAS);
            noKey = !store.containsAlias(ALIAS);
        } catch (Exception ignored) { }
        return noKey || !hasStoredEnvelope();
    }

    private boolean hasStoredEnvelope() {
        File base = file.getBaseFile();
        return base.exists() || new File(base.getPath() + ".bak").exists() || new File(base.getPath() + ".new").exists();
    }

    private static KeyStore keyStore() throws Exception {
        KeyStore store = KeyStore.getInstance(KEYSTORE);
        store.load(null);
        return store;
    }

    private int bootCount() {
        try {
            return Settings.Global.getInt(app.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        } catch (RuntimeException unavailable) { return -1; }
    }

    private boolean unlocked() {
        try {
            KeyguardManager keyguard = app.getSystemService(KeyguardManager.class);
            UserManager user = app.getSystemService(UserManager.class);
            return keyguard != null && keyguard.isDeviceSecure() && !keyguard.isDeviceLocked()
                    && user != null && user.isUserUnlocked();
        } catch (RuntimeException unavailable) { return false; }
    }
}
