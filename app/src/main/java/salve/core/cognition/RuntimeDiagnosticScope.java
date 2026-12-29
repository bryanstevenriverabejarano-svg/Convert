package salve.core.cognition;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/** Explicit operational inspection is distinct from reasoning about ordinary questions. */
public final class RuntimeDiagnosticScope {
    public static final String HIDDEN = "runtime_telemetry_hidden";
    private RuntimeDiagnosticScope() {}

    private static final Pattern METRIC = Pattern.compile("\\b(?:ram|memoria ram|temperatura|latencia|procesador|npu|cpu|gpu|hexagon|backend|modelo(?: activo| cargado)?|motor|inferencias?|rendimiento|estado (?:operativo|tecnico)|recursos|microfono|audio|altavoz|errores?|fallos?|lentitud|tardas|demoras)\\b");
    private static final Pattern CURRENT = Pattern.compile("\\b(?:tu|tus|te|estas|tienes|usas|utilizas|utilizando|usando|funcionas|actual(?:mente)?|ahora|cargado|activo|disponible|tardas|demoras|has usado|has utilizado)\\b");
    private static final Pattern REQUEST = Pattern.compile("\\b(?:que|cuanto|cuanta|como|cual|muestra|muestrame|ensename|revisa|diagnostica|comprueba|mide|inspecciona|dime|explicame|verifica)\\b");
    private static final Pattern INERT = Pattern.compile("^(?:por favor )?(?:traduce|traduccion|repite|transcribe|lee|imagina|supongamos|inventa|en un cuento|ejemplo hipotetico)\\b.*");
    private static final Pattern SHORT = Pattern.compile("^(?:y )?(?:la |el |tu )?(?:ram|memoria ram|temperatura|latencia|rendimiento|modelo activo|modelo cargado|estado modelos|estado operativo|estado tecnico)(?: (?:actual|ahora|disponible))?$");

    public static boolean requested(String input) {
        String q = FastText.collapseSpaces(FastText.fold(input).replaceAll("[^a-z0-9 ]", " ")).trim()
                .replaceFirst("^(?:salve|oye salve)\\s+", "");
        if (INERT.matcher(q).matches() || salve.core.mind.Interlocutor.asksConversationalName(input)) return false;
        return SHORT.matcher(q).matches() || (METRIC.matcher(q).find() && CURRENT.matcher(q).find() && REQUEST.matcher(q).find());
    }

    /** Prompt-only marker owned by the controller, not user prose or memory. */
    public static JsonObject hide(JsonObject state) {
        JsonObject copy = new JsonObject();
        copy.addProperty(HIDDEN, true);
        if (state != null) {
            for (String key : new String[]{"TURN_PARTICIPANT","pending_action"})
                if (state.has(key)) copy.add(key, state.get(key).deepCopy());
        }
        return copy;
    }

    static boolean hidden(JsonObject state) {
        if (state == null) return false;
        JsonElement value = state.get(HIDDEN);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean() && value.getAsBoolean();
    }

    /** Only the known built-in technical block is omitted; custom core prose is otherwise preserved. */
    static String ordinaryCore(String core) {
        if (core == null) return null;
        final String start = "METACOGNICIÓN TÉCNICA\n";
        final String end = "DELIBERACIÓN INTERNA\n";
        int from = core.indexOf(start), to = from < 0 ? -1 : core.indexOf(end, from + start.length());
        if (from >= 0 && to > from) core = core.substring(0, from) + core.substring(to);
        return core.replace("Para el estado actual, prefiere mediciones recientes\n"
                + "del controlador a recuerdos o afirmaciones previas de la conversación.", "");
    }
}
