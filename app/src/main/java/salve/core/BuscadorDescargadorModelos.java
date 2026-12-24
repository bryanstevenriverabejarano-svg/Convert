package salve.core;

import android.content.Context;
import android.util.Log;
import salve.work.ModelDownloadWorker;
import salve.core.text.FastText;

/** Uses the same pinned, verified catalog and unique worker as the user interface. */
public class BuscadorDescargadorModelos {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("^salve[, ]+");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("^[¿¡]+|[.!?]+$");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("(?:descarga|descargar) (?:un llm|un modelo|el modelo|gemma 4|gemma 4 e2b)");

    public enum Status { REQUESTED, BLOCKED, ERROR }
    public static final class Result {
        public final Status status;
        public final String message;
        private Result(Status status, String message) { this.status = status; this.message = message; }
    }
    private final Runnable enqueue;
    private final java.util.function.BooleanSupplier ownerVerified;
    public BuscadorDescargadorModelos(Context context) {
        Context application = context.getApplicationContext();
        this.enqueue = () -> ModelDownloadWorker.enqueue(application);
        this.ownerVerified = () -> salve.core.identity.IdentityManager.get(application).privateAccess();
    }
    BuscadorDescargadorModelos(Runnable enqueue) { this(enqueue, () -> true); }
    BuscadorDescargadorModelos(Runnable enqueue, java.util.function.BooleanSupplier ownerVerified) {
        this.enqueue = enqueue; this.ownerVerified = ownerVerified;
    }

    public static boolean esSolicitudExplicita(String input) {
        if (input == null || input.length() > 160 || input.matches("(?s).*[¿?«»“”\"‘’`].*")
                || input.codePoints().anyMatch(c -> Character.isISOControl(c) || Character.getType(c)==Character.FORMAT)) return false;
        String value = REGEX_2.matcher(REGEX_1.matcher(FastText.stripMarks(java.text.Normalizer.normalize(input, java.text.Normalizer.Form.NFD)).toLowerCase(java.util.Locale.ROOT).trim()).replaceFirst("")).replaceAll("").trim();
        return REGEX_3.matcher(value).matches();
    }

    public void buscarYDescargarModeloAutonomo(String razon) { buscarYDescargarModelo(razon, false); }

    public void buscarYDescargarModelo(String razon, boolean aprobacionHumanaExplicita) {
        Result result = solicitarDescarga(razon, aprobacionHumanaExplicita);
        Log.i("Salve/BuscadorModelos", result.message);
    }

    public Result solicitarDescarga(String razon, boolean aprobacionHumanaExplicita) {
        if (!aprobacionHumanaExplicita || !esSolicitudExplicita(razon))
            return new Result(Status.BLOCKED, "Falta una solicitud explícita de descarga de catálogo.");
        ObjectiveGovernance.Assessment assessment = ObjectiveGovernance.assess(
                razon, ObjectiveGovernance.Impact.SENSITIVE_DATA, aprobacionHumanaExplicita, true);
        if (!assessment.isAllowed()) {
            return new Result(Status.BLOCKED, "No solicité la descarga. " + assessment.reason);
        }
        // No invented URLs, partial parameter shards, or duplicated concurrent downloads.
        try {
            if (ownerVerified == null || !ownerVerified.getAsBoolean())
                return new Result(Status.BLOCKED, "Falta verificar al dueño para solicitar la descarga.");
            enqueue.run();
            return new Result(Status.REQUESTED, "He solicitado a Android descargar o reanudar Gemma 4 E2B del catálogo verificado. "
                    + "Esperará una conexión sin coste medido y espacio suficiente. La descarga y su activación aún no están confirmadas; "
                    + "puedes ver el progreso y pausarla en la notificación o en IA y cámara.");
        } catch (RuntimeException error) {
            return new Result(Status.ERROR, "Android no aceptó la solicitud de descarga. Abre IA y cámara para revisar el estado.");
        }
    }
}
