package salve.data.continuity;

import android.content.Context;
import java.io.File;
import java.security.KeyStore;

/** Legacy credential revocation only. Never creates, opens or stores a backup key. */
final class ContinuitySecret {
    private static final String ALIAS = "salve.continuity.v1";
    private final File file;

    ContinuitySecret(Context context) {
        file = new File(context.getNoBackupFilesDir(), "continuity/frase.enc");
    }

    /** Attempt both removals even if one fails. Never report success without verification. */
    boolean forget() {
        return ContinuityRevocation.attempt(
                () -> {
                    KeyStore store = KeyStore.getInstance("AndroidKeyStore");
                    store.load(null);
                    if (store.containsAlias(ALIAS)) store.deleteEntry(ALIAS);
                    return !store.containsAlias(ALIAS);
                },
                () -> remove(file),
                () -> remove(new File(file.getPath() + ".tmp")));
    }

    private static boolean remove(File value) {
        return (!value.exists() || value.delete()) && !value.exists();
    }
}
