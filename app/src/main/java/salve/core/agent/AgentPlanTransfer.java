package salve.core.agent;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.Strictness;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Portable, display-only plan context. Never interpreted as an execution journal. */
public final class AgentPlanTransfer {
    public static final int MAX_BYTES = 24 * 1024;
    private static final String FORMAT = "salve-plan-preview-1";
    private static final Gson JSON = new GsonBuilder().setStrictness(Strictness.STRICT).create();
    private static final Set<String> FIELDS = Collections.unmodifiableSet(new HashSet<>(
            Arrays.asList("format", "goal", "status", "outline", "savedSteps", "usefulSteps")));
    private static final Set<String> STATES = Collections.unmodifiableSet(new HashSet<>(
            Arrays.asList("QUEUED", "RUNNING", "BLOCKED", "CANCELLED", "PARTIAL", "SUCCEEDED")));
    public final String goal, status;
    public final List<String> outline;
    public final int savedSteps, usefulSteps;

    private AgentPlanTransfer(String goal, String status, List<String> outline, int savedSteps, int usefulSteps) {
        this.goal = goal; this.status = status;
        this.outline = Collections.unmodifiableList(new ArrayList<>(outline));
        this.savedSteps = savedSteps; this.usefulSteps = usefulSteps;
    }

    /** Export no tool receipts, pending calls, connection settings, IDs or authorizations. */
    public static byte[] encode(AgentRun run) {
        JsonObject data = new JsonObject();
        data.addProperty("format", FORMAT);
        data.addProperty("goal", run.goal);
        data.addProperty("status", run.status);
        data.add("outline", JSON.toJsonTree(run.outline));
        data.addProperty("savedSteps", run.observations.size());
        data.addProperty("usefulSteps", run.observations.stream().filter(AgentRun.Observation::useful).count());
        parse(data); // Keep the source and destination on the same contract.
        byte[] bytes = JSON.toJson(data).getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("Invalid plan transfer");
        return bytes;
    }

    public static AgentPlanTransfer read(InputStream input) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] chunk = new byte[1024];
        while (true) {
            if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException();
            int read = input.read(chunk, 0, Math.min(chunk.length, MAX_BYTES + 1 - bytes.size()));
            if (read < 0) break;
            if (read == 0) throw new IOException("Incomplete plan transfer");
            if (bytes.size() + read > MAX_BYTES) throw new IOException("Plan transfer too large");
            bytes.write(chunk, 0, read);
        }
        try {
            String utf8 = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes.toByteArray())).toString();
            return parse(JSON.fromJson(utf8, JsonObject.class));
        } catch (RuntimeException invalid) {
            throw new IOException("Invalid plan transfer");
        }
    }

    private static AgentPlanTransfer parse(JsonObject data) {
        if (data == null || !data.keySet().equals(FIELDS) || !FORMAT.equals(text(data.get("format"), 32)))
            throw new IllegalArgumentException("Invalid plan transfer format");
        String goal = text(data.get("goal"), 2048).trim(), status = text(data.get("status"), 16);
        JsonElement list = data.get("outline");
        if (goal.isEmpty() || !STATES.contains(status) || !list.isJsonArray() || list.getAsJsonArray().size() > 6)
            throw new IllegalArgumentException("Invalid plan transfer");
        int saved = steps(data.get("savedSteps")), useful = steps(data.get("usefulSteps"));
        if (useful > saved) throw new IllegalArgumentException("Invalid plan transfer progress");
        List<String> outline = new ArrayList<>();
        for (JsonElement line : list.getAsJsonArray()) outline.add(text(line, 160));
        return new AgentPlanTransfer(goal, status, outline, saved, useful);
    }

    private static String text(JsonElement value, int limit) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString())
            throw new IllegalArgumentException("Invalid plan transfer text");
        String s = value.getAsString();
        if (s.length() > limit || s.indexOf('\0') >= 0) throw new IllegalArgumentException("Invalid plan transfer text");
        return s;
    }

    private static int steps(JsonElement value) {
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())
            throw new IllegalArgumentException("Invalid plan transfer count");
        int n = value.getAsBigDecimal().intValueExact();
        if (n < 0 || n > AgentEngine.MAX_STEPS * AgentRun.MAX_STAGES) throw new IllegalArgumentException("Invalid plan transfer count");
        return n;
    }
}
