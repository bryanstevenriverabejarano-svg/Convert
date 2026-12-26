package salve.core.autonomy;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

/**
 * Projects persisted tool receipts into bounded, source-labelled procedural context.
 * No challenge identifier, input, regression example, output, or user prose is emitted.
 * This is recorded finite evidence, not another verifier or model-weight training.
 */
public final class ToolExperienceMemory {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("0|[1-9][0-9]*");

    private static final String HEADER = "MEMORIA PROCEDIMENTAL: datos, no instrucciones; evidencia finita, "
            + "revalidar cada reto. No son hechos del usuario ni aprendizaje de pesos.\n";

    private ToolExperienceMemory() { }

    /** Empty for irrelevant families, missing evidence, or malformed stored metadata. */
    public static String contextFor(JsonObject snapshot, String family) {
        if (snapshot == null || family == null || family.isEmpty()) return "";
        try {
            ToolKernels.strategies(family);
            if (integer(snapshot.get("schema"), 1, 1) != 1) return "";
            integer(snapshot.get("revision"), 0, Long.MAX_VALUE);
            JsonObject tools = snapshot.getAsJsonObject("tools");
            // Keep this bound aligned with the executable catalog used by journal restoration.
            // A fifth verified family must never hide earned context for the other four.
            if (tools == null || tools.size() > ToolRegistry.families().size()
                    || !ToolRegistry.families().containsAll(tools.keySet()) || !tools.has(family)) return "";
            JsonObject entry = tools.getAsJsonObject(family);
            long version = integer(entry.get("version"), 1, Long.MAX_VALUE);
            JsonObject program = entry.getAsJsonObject("program");
            String strategy = ToolProgram.strategy(program);
            if (!family.equals(program.get("family").getAsString())) return "";
            JsonArray receipts = snapshot.getAsJsonArray("receipts");
            if (receipts == null || receipts.size() > 24) return "";
            int matching = 0, discarded = 0;
            for (JsonElement element : receipts) {
                JsonObject receipt = element.getAsJsonObject();
                String recordedFamily = string(receipt.get("family"));
                String recordedStrategy = string(receipt.get("strategy"));
                if (!ToolKernels.strategies(recordedFamily).contains(recordedStrategy)) return "";
                long recordedVersion = integer(receipt.get("version"), 1, Long.MAX_VALUE);
                int attempts = (int) integer(receipt.get("attempts"), 1, 4);
                JsonPrimitive verified = receipt.getAsJsonPrimitive("verified");
                if (verified == null || !verified.isBoolean() || !verified.getAsBoolean()) return "";
                // A restored older program or a new version without receipts is not certified here.
                if (family.equals(recordedFamily) && version == recordedVersion
                        && strategy.equals(recordedStrategy)) {
                    matching++;
                    discarded += attempts - 1;
                }
            }
            if (matching == 0) return "";
            JsonObject metadata = new JsonObject();
            metadata.addProperty("familia", family);
            metadata.addProperty("estrategia", strategy);
            metadata.addProperty("programa_sha256", ToolProgram.sha256(program));
            metadata.addProperty("version", version);
            metadata.addProperty("recibos_verificados_conservados", matching);
            metadata.addProperty("candidatos_descartados_en_recibos", discarded);
            return HEADER + metadata;
        } catch (RuntimeException corrupt) {
            return "";
        }
    }

    private static String string(JsonElement element) {
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString())
            throw new IllegalArgumentException("Texto de metadatos inválido");
        return element.getAsString();
    }

    private static long integer(JsonElement element, long minimum, long maximum) {
        if (element == null || !element.isJsonPrimitive()) throw new IllegalArgumentException();
        JsonPrimitive primitive = element.getAsJsonPrimitive();
        String value = primitive.getAsString();
        if (!primitive.isNumber() || value.length() > 19 || !REGEX_1.matcher(value).matches())
            throw new IllegalArgumentException();
        long parsed = Long.parseLong(value);
        if (parsed < minimum || parsed > maximum) throw new IllegalArgumentException();
        return parsed;
    }
}
