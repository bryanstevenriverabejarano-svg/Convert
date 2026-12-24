package salve.core.agent;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.List;

/** Versioned execution journal: decisions and observations, never private reasoning traces. */
public final class AgentRun {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[a-zA-Z0-9-]{1,60}");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("[a-f0-9]{64}");

    public transient boolean journalUnavailable;
    public int version = 1;
    public String id, goal, owner = "", status = "QUEUED", bridge = "", error = "", answer = "", feedback = "";
    public String experience = "";
    /** Audited separately: SUCCEEDED alone is only the model-reviewed agent status. */
    public String goalVerification = "UNKNOWN", verificationCriterion = "NONE", verificationEvidence = "";
    /** All independently checked call IDs, in the exact order of the user's requested steps. */
    public List<String> verificationEvidenceIds = new ArrayList<>();
    public boolean codeAllowed;
    public long createdAt, updatedAt, leaseUntil;
    public int modelCalls, revisions, attempts;
    /** One initial stage and one explicitly approved continuation, no automatic budget reset. */
    public static final int MAX_STAGES = 2;
    public int stage, stageObservationStart, stageModelStart;
    public int stageObservations() { return observations.size() - stageObservationStart; }
    public int stageModelCalls() { return modelCalls - stageModelStart; }
    public boolean canResume() {
        return stage < MAX_STAGES - 1 && ("PARTIAL".equals(status) || "BLOCKED".equals(status) || "CANCELLED".equals(status));
    }
    public void beginContinuation() {
        if (!canResume()) throw new IllegalStateException("Plan sin continuación disponible");
        stage++;
        stageObservationStart = observations.size(); stageModelStart = modelCalls;
        attempts = 0; revisions = 0; replanAttempts = 0; replanState = "NONE"; skippedRepeats = 0;
        error = ""; answer = ""; evidence.clear(); feedback = "Continúa el objetivo original usando sus recibos válidos.";
        goalVerification = "UNKNOWN"; verificationCriterion = "NONE"; verificationEvidence = ""; verificationEvidenceIds.clear();
        // Keep receipts and original authorization. Only failed attempts may be retried.
        for (Observation o : observations) if (!o.useful()) o.fingerprint = null;
    }
    public int skippedRepeats;
    /** Bounded supervised replanning checkpoint, persisted in the existing Room journal. */
    public int replanAttempts;
    public String replanState = "NONE";
    public List<String> outline = new ArrayList<>(), evidence = new ArrayList<>(), providers = new ArrayList<>();
    public List<Observation> observations = new ArrayList<>();
    public Pending pending;
    public static final class Pending {
        public String id, tool, input;
        public Pending(String id, String tool, String input) { this.id = id; this.tool = tool; this.input = input; }
    }
    public static final class Observation {
        public String id, tool, status, text;
        public String fingerprint;
        public long elapsedMs;
        public List<String> sources = new ArrayList<>(), links = new ArrayList<>();
        public Observation(String id, String tool, String status, String text) {
            this.id = id; this.tool = tool; this.status = status; this.text = text;
        }
        public boolean useful() { return "SUCCESS".equals(status) || "PARTIAL".equals(status); }
    }
    public boolean terminal() { return !(status.equals("QUEUED") || status.equals("RUNNING")); }
    /** Journal is durable for all states; only independently verified success enters general memory. */
    public boolean archivable() { return "SUCCEEDED".equals(status) && "VERIFIED".equals(goalVerification)
            && !answer.isEmpty() && AgentGoalVerifier.evaluate(this).verdict == AgentGoalVerifier.Verdict.VERIFIED; }
    public String displayStatus() { return "SUCCEEDED".equals(status) && !"VERIFIED".equals(goalVerification)
            ? "Revisado, sin verificación independiente" : status; }
    public String encode() {
        String json = new Gson().toJson(this);
        if (json.length() > 250_000) throw new IllegalArgumentException("Agent journal budget exceeded");
        return json;
    }
    public static AgentRun decode(String json) {
        if (json == null || json.length() > 250_000) throw new IllegalArgumentException("Invalid agent journal");
        AgentRun run = new Gson().fromJson(json, AgentRun.class);
        if (run == null || run.version != 1 || run.goal == null || run.id == null || run.status == null
                || run.observations == null || run.observations.size() > AgentEngine.MAX_STEPS * MAX_STAGES
                || run.outline == null || run.evidence == null || run.providers == null
                || run.owner == null || run.bridge == null || run.error == null || run.answer == null || run.feedback == null
                || !AgentExperience.valid(run.experience) || run.codeAllowed && !run.experience.isEmpty()
                || run.goalVerification == null || run.verificationCriterion == null || run.verificationEvidence == null
                || !java.util.Arrays.asList("UNKNOWN", "VERIFIED", "PARTIAL", "NOT_VERIFIED").contains(run.goalVerification)
                || !java.util.Arrays.asList("NONE", "PUBLIC_READ", "PUBLIC_READ_SET", "ARITHMETIC_EXACT").contains(run.verificationCriterion)
                || run.verificationEvidenceIds == null || run.verificationEvidenceIds.size() > AgentMultiStepVerifier.MAX_REQUIRED_READS
                || !run.verificationEvidenceIds.isEmpty()
                        && !run.verificationEvidence.equals(run.verificationEvidenceIds.get(0))
                || (run.goalVerification.equals("VERIFIED") && run.verificationCriterion.equals("PUBLIC_READ_SET")
                        && (run.verificationEvidenceIds.size() < 2 || run.verificationEvidenceIds.size() != AgentMultiStepVerifier.requiredReads(run).size()))
                || (!run.goalVerification.equals("VERIFIED") && !run.verificationEvidenceIds.isEmpty())
                || run.verificationEvidence.length() > 60
                || !run.verificationEvidence.isEmpty() && !REGEX_1.matcher(run.verificationEvidence).matches()
                || (run.goalVerification.equals("VERIFIED") != !run.verificationEvidence.isEmpty())
                || (run.verificationCriterion.equals("NONE") && !run.goalVerification.equals("UNKNOWN"))
                || run.skippedRepeats < 0 || run.skippedRepeats > 32
                || run.replanAttempts < 0 || run.replanAttempts > AgentEngine.MAX_REPLANS
                || !java.util.Arrays.asList("NONE", "RECONSIDER", "SAFE_FALLBACK", "NEEDS_REVIEW")
                        .contains(run.replanState)
                || run.goal.length() > 2048 || run.id.length() > 60 || run.answer.length() > 2500
                || run.outline.size() > 6 || run.evidence.size() > 8 || run.providers.size() > AgentEngine.MAX_MODEL_CALLS * MAX_STAGES
                || run.stage < 0 || run.stage >= MAX_STAGES || run.stageObservationStart < 0
                || run.stageObservationStart > run.stage * AgentEngine.MAX_STEPS
                || run.stageModelStart < 0 || run.stageModelStart > run.stage * AgentEngine.MAX_MODEL_CALLS
                || run.stageObservations() < 0 || run.stageObservations() > AgentEngine.MAX_STEPS
                || run.stageModelCalls() < 0 || run.stageModelCalls() > AgentEngine.MAX_MODEL_CALLS
                || !java.util.Arrays.asList("QUEUED","RUNNING","BLOCKED","CANCELLED","PARTIAL","SUCCEEDED").contains(run.status)
                || run.attempts < 0 || run.attempts > 8
                || run.modelCalls < 0 || run.modelCalls > AgentEngine.MAX_MODEL_CALLS * MAX_STAGES || run.revisions < 0 || run.revisions > 3)
            throw new IllegalArgumentException("Unsupported agent journal");
        java.util.Set<String> verifiedIds = new java.util.HashSet<>();
        for (String id : run.verificationEvidenceIds)
            if (id == null || !REGEX_1.matcher(id).matches() || !verifiedIds.add(id)
                    || !run.evidence.contains(id))
                throw new IllegalArgumentException("Invalid independent evidence list");
        for (String item : run.outline) if (item == null || item.length() > 160) throw new IllegalArgumentException("Invalid outline");
        for (String item : run.evidence) if (item == null || item.length() > 60) throw new IllegalArgumentException("Invalid evidence");
        for (String item : run.providers) if (item == null || item.length() > 150) throw new IllegalArgumentException("Invalid provider");
        if (run.pending != null && (run.pending.id == null || run.pending.tool == null || run.pending.input == null
                || run.pending.id.length() > 60 || run.pending.tool.length() > 40 || run.pending.input.length() > 6000))
            throw new IllegalArgumentException("Invalid pending tool");
        java.util.Set<String> observationIds = new java.util.HashSet<>();
        for (Observation o : run.observations) {
            if (o == null || o.id == null || o.tool == null || o.status == null || o.text == null
                    || !observationIds.add(o.id) || !java.util.Arrays.asList("SUCCESS","PARTIAL","ERROR","BLOCKED").contains(o.status)
                    || o.id.length() > 60 || o.tool.length() > 40 || o.text.length() > 6000
                    || o.sources == null || o.sources.size() > 6 || o.links == null || o.links.size() > 12)
                throw new IllegalArgumentException("Invalid observation");
            // Journals written before operational learning have no fingerprint.
            if (o.fingerprint != null && !o.fingerprint.isEmpty() && !REGEX_2.matcher(o.fingerprint).matches())
                throw new IllegalArgumentException("Invalid tool fingerprint");
            for (String url : o.sources) if (url == null || url.length() > 500) throw new IllegalArgumentException("Invalid source");
            for (String url : o.links) if (url == null || url.length() > 500) throw new IllegalArgumentException("Invalid link");
        }
        return run;
    }
}
