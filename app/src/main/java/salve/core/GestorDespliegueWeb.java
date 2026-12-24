package salve.core;

import android.content.Context;
import java.io.File;
import java.nio.charset.StandardCharsets;
import salve.core.mind.MindFileStore;

/** Local draft only. A publication provider must be explicitly configured and independently
 * reviewed before any bytes can leave the device; the former demonstration endpoint is removed. */
public final class GestorDespliegueWeb {
    public interface WebDeployCallback {
        void onExito(String urlPublica);
        void onError(String error);
    }

    public static boolean explicitDraftRequest(String input) {
        if (input == null || input.length() > 2000 || input.contains("\n") || input.contains("?") || input.contains("¿")
                || input.contains("\"") || input.contains("«")) return false;
        String s = salve.core.text.FastText.foldWords(input);
        return s.matches("^(?:salve )?(?:crea|prepara|genera|disena|publica|despliega) (?:una |la |mi )?(?:pagina web|web|sitio web)(?: .+)?$")
                || s.matches("^(?:salve )?publica en internet(?: .+)?$");
    }
    /** Raw HTML is retained as data in app-private storage; no WebView evaluation or network. */
    public static File saveDraft(Context context, String html) throws Exception {
        if (html == null || html.trim().isEmpty() || html.length() > 100_000 || html.indexOf('\0') >= 0)
            throw new IllegalArgumentException("Borrador HTML inválido");
        File folder = new File(context.getNoBackupFilesDir(), "web-drafts");
        File file = new File(folder, "borrador-" + java.util.UUID.randomUUID() + ".html");
        new MindFileStore(file).write(html);
        return file;
    }
    /** Legacy route cannot claim a public URL from a placeholder/unconfigured service. */
    public void publicarHTML(String title, String html, WebDeployCallback callback) {
        if (callback != null) callback.onError("No hay proveedor de publicación autorizado. Se puede guardar un borrador local.");
    }
}
