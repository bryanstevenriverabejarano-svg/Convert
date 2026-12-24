package salve.core.tasks;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.List;
import salve.core.NetworkResourcePolicy;
import salve.core.research.PublicResearchCoordinator;

/** Evidence checkpoint, distinct from autobiographical facts and executable instructions. */
public final class ResearchReceipt {
    public static final int MAX_BYTES = 64_000;
    public String status, answer;
    public List<Source> sources = new ArrayList<>();
    public List<String> providers = new ArrayList<>();
    /** Failed/cancelled reads never become learned facts; usable extracts keep their partial status. */
    public static ResearchReceipt fromResult(PublicResearchCoordinator.Result result, List<String> providers) {
        if (result == null || result.sources.isEmpty() || result.status == PublicResearchCoordinator.Status.CANCELLED)
            return null;
        ResearchReceipt receipt = new ResearchReceipt();
        receipt.status = result.status == PublicResearchCoordinator.Status.ANSWERED ? "ANSWERED"
                : result.status == PublicResearchCoordinator.Status.PARTIAL ? "PARTIAL" : "SOURCES_ONLY";
        receipt.answer = result.toConversationText();
        if (providers != null) receipt.providers.addAll(providers);
        for (PublicResearchCoordinator.Source source : result.sources)
            receipt.sources.add(new Source(source.url, source.excerpt));
        receipt.validate();
        receipt.downgradeUnverifiedAnswer();
        return receipt;
    }
    public static final class Source {
        public String url, excerpt;
        public Source(String url, String excerpt) { this.url = url; this.excerpt = excerpt; }
    }
    public String encode() {
        validate();
        downgradeUnverifiedAnswer();
        String json = new Gson().toJson(this);
        if (json.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_BYTES)
            throw new IllegalArgumentException("Recibo demasiado grande");
        return json;
    }
    public static ResearchReceipt decode(String json) {
        if (json == null || json.length() > MAX_BYTES
                || json.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_BYTES)
            throw new IllegalArgumentException("Recibo inválido");
        try {
            com.google.gson.JsonObject data = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
            if (!text(data.get("status")) || !text(data.get("answer"))
                    || !data.has("sources") || !data.get("sources").isJsonArray()
                    || (data.has("providers") && !data.get("providers").isJsonArray()))
                throw new IllegalArgumentException("Recibo inválido");
            for (com.google.gson.JsonElement source : data.getAsJsonArray("sources")) {
                if (!source.isJsonObject() || !text(source.getAsJsonObject().get("url"))
                        || !text(source.getAsJsonObject().get("excerpt")))
                    throw new IllegalArgumentException("Fuente inválida");
            }
            if (data.has("providers")) {
                for (com.google.gson.JsonElement provider : data.getAsJsonArray("providers"))
                    if (!text(provider)) throw new IllegalArgumentException("Proveedor inválido");
            } else data.add("providers", new com.google.gson.JsonArray()); // Legacy receipt: no trace, only partial.
            ResearchReceipt receipt = new Gson().fromJson(data, ResearchReceipt.class);
            receipt.validate();
            receipt.downgradeUnverifiedAnswer();
            return receipt;
        } catch (RuntimeException invalid) { throw new IllegalArgumentException("Recibo inválido"); }
    }
    private static boolean text(com.google.gson.JsonElement field) {
        return field != null && field.isJsonPrimitive() && field.getAsJsonPrimitive().isString();
    }
    public void validate() {
        if (!("ANSWERED".equals(status) || "PARTIAL".equals(status) || "SOURCES_ONLY".equals(status)))
            throw new IllegalArgumentException("Resultado no utilizable");
        if (answer == null || answer.trim().isEmpty() || answer.length() > 12_000
                || sources == null || sources.isEmpty() || sources.size() > 9
                || providers == null || providers.size() > 4)
            throw new IllegalArgumentException("Evidencia fuera de límites");
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Source source : sources) {
            if (source == null || source.url == null || source.url.length() > 500
                    || !NetworkResourcePolicy.validateKnowledgeUrl(source.url).allowed || !seen.add(source.url)
                    || source.excerpt == null || source.excerpt.trim().isEmpty() || source.excerpt.length() > 2500)
                throw new IllegalArgumentException("Fuente inválida");
        }
        for (String provider : providers)
            if (provider == null || provider.trim().isEmpty() || provider.length() > 240
                    || provider.codePoints().anyMatch(c -> Character.isISOControl(c)
                        || Character.getType(c) == Character.FORMAT
                        || Character.getType(c) == Character.LINE_SEPARATOR
                        || Character.getType(c) == Character.PARAGRAPH_SEPARATOR))
                throw new IllegalArgumentException("Proveedor inválido");
    }
    private boolean hasRecordedSynthesis() {
        java.util.regex.Pattern schema = java.util.regex.Pattern.compile("SYNTHESIZE: ([^·]{1,160}) · SUCCESS · [0-9]{1,18} ms");
        for (String provider : providers) {
            java.util.regex.Matcher match = schema.matcher(provider);
            if (match.matches() && !match.group(1).trim().isEmpty()
                    && !match.group(1).toLowerCase(java.util.Locale.ROOT).contains("proveedor local no confirmado"))
                return true;
        }
        return false;
    }
    private void downgradeUnverifiedAnswer() {
        if ("ANSWERED".equals(status) && !hasRecordedSynthesis()) status = "PARTIAL";
    }
    public String completionStatus() {
        validate();
        return "ANSWERED".equals(status) && hasRecordedSynthesis() ? "SUCCEEDED" : "PARTIAL";
    }
}
