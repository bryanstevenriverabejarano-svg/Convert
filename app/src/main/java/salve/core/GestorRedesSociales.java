package salve.core;

import android.content.Context;
import android.content.Intent;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Opens only an explicitly named app on request. It never reads or posts social content. */
public class GestorRedesSociales {
    private static final Pattern ASK = Pattern.compile(
            "^(?:salve[ ,]+)?(?:abre(?:me)?|explora|analiza) (?:la red social )?(x|twitter|instagram|facebook|telegram)(?: por favor)?[.!]?$");
    private final Context context;
    public GestorRedesSociales(Context context) { this.context = context.getApplicationContext(); }

    public static String requestedApp(String userInput) {
        if (userInput == null) return null;
        Matcher m = ASK.matcher(salve.core.text.FastText.foldWords(userInput));
        return m.matches() ? m.group(1) : null;
    }

    public enum Status { REQUESTED, UNAVAILABLE, CANCELLED, REJECTED }
    public static final class OpenResult {
        public final Status status;
        public final String message;
        OpenResult(Status status, String message) { this.status = status; this.message = message; }
    }

    public void explorarRedSocial(String nombreApp, BooleanSupplier current, Consumer<OpenResult> callback) {
        if (current == null || callback == null) return;
        String pkg = packageFor(nombreApp);
        if (pkg == null) { callback.accept(new OpenResult(Status.REJECTED, "No entendí qué aplicación abrir.")); return; }
        boolean queued = new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            OpenResult result;
            if (!current.getAsBoolean()) {
                result = new OpenResult(Status.CANCELLED, "Solicitud cancelada.");
            } else {
                try {
                    Intent intent = context.getPackageManager().getLaunchIntentForPackage(pkg);
                    if (intent == null) result = new OpenResult(Status.UNAVAILABLE, "Esa aplicación no está disponible.");
                    else if (!current.getAsBoolean()) result = new OpenResult(Status.CANCELLED, "Solicitud cancelada.");
                    else {
                        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                        result = new OpenResult(Status.REQUESTED, "Android aceptó abrir la aplicación; no he leído ni publicado contenido.");
                    }
                } catch (RuntimeException unavailable) {
                    result = new OpenResult(Status.REJECTED, "Android no permitió abrir esa aplicación.");
                }
            }
            callback.accept(result);
        });
        if (!queued) callback.accept(new OpenResult(Status.REJECTED, "No pude iniciar la solicitud de apertura."));
    }

    private static String packageFor(String nombreApp) {
        switch (nombreApp == null ? "" : nombreApp.toLowerCase(Locale.ROOT)) {
            case "x": case "twitter": return "com.twitter.android";
            case "instagram": return "com.instagram.android";
            case "facebook": return "com.facebook.katana";
            case "telegram": return "org.telegram.messenger";
            default: return null;
        }
    }
}
