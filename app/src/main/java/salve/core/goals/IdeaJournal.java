package salve.core.goals;

import com.google.gson.Gson;
import com.google.gson.Strictness;
import com.google.gson.GsonBuilder;
import salve.core.agent.AgentGoalVerifier;
import salve.core.agent.AgentRun;
import salve.core.conversation.ChatMessage;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Local notebook for explicitly saved ideas. Not personal facts, learned skills or an executor. */
public final class IdeaJournal {
    public enum Stage { PROPOSED, PLANNED, VERIFIED_RESULT }
    private static final Gson JSON = new GsonBuilder().setStrictness(Strictness.STRICT).create();
    private static final int MAX_IDEAS = 20, MAX_PROPOSAL = 3000, MAX_GOAL = 1024;
    private final GoalAutonomy.Store store;
    public IdeaJournal(GoalAutonomy.Store store) { this.store = store; }

    public static final class Entry {
        public String id, proposal, goal, runId, criterion;
        public long proposedAt, savedAt, approvedAt, verifiedAt;
        public Stage stage;
        public List<String> receiptIds;
    }
    private static final class State {
        int version = 1;
        List<Entry> ideas = new ArrayList<>();
    }

    /** Exact message, not model-extracted or model-reconstructed text. */
    public synchronized String saveLastProposal(List<ChatMessage> dialogue, long now) throws Exception {
        if (dialogue == null || dialogue.isEmpty()) return "No hay una propuesta anterior que pueda conservar.";
        ChatMessage last = dialogue.get(dialogue.size() - 1);
        if (last == null || last.getRole() != ChatMessage.Role.ASSISTANT
                || last.getContent().isEmpty() || last.getContent().length() > MAX_PROPOSAL
                || last.getContent().contains("[Contenido truncado") || last.getTimestamp() <= 0 || last.getTimestamp() > now)
            return "No puedo conservar la propuesta anterior completa; no he guardado nada.";
        State state = load();
        for (Entry entry : state.ideas) if (entry.proposedAt == last.getTimestamp() && entry.proposal.equals(last.getContent()))
            return "La propuesta ya está en el diario como " + entry.id + " (" + entry.stage + ").";
        if (state.ideas.size() >= MAX_IDEAS) return "El diario está lleno; no he eliminado ninguna idea anterior.";
        Entry entry = new Entry();
        entry.id = UUID.randomUUID().toString();
        entry.proposal = last.getContent();
        entry.proposedAt = last.getTimestamp();
        entry.savedAt = now;
        entry.stage = Stage.PROPOSED;
        entry.receiptIds = new ArrayList<>();
        state.ideas.add(entry);
        save(state);
        return "Idea " + entry.id + " guardada como PROPUESTA; todavía no está planificada ni comprobada.";
    }

    /** Approval is explicit and exact. It creates no agent run or tool permission. */
    public synchronized String plan(String id, String goal, long now) throws Exception {
        if (goal == null || goal.trim().isEmpty() || goal.length() > MAX_GOAL) return "Especifica el objetivo exacto del plan.";
        State state = load();
        Entry entry = resolve(state, id);
        if (entry == null) return "No encuentro una idea con ese ID único.";
        if (entry.stage != Stage.PROPOSED || now < entry.savedAt) return "No he sustituido una aprobación ni un resultado anterior.";
        entry.goal = goal.trim();
        entry.approvedAt = now;
        entry.stage = Stage.PLANNED;
        save(state);
        return "Idea " + entry.id + " planificada y aprobada; no he ejecutado el objetivo.";
    }

    /** Link only an existing, later, independently verified run whose exact goal was approved. */
    public synchronized String linkVerified(String id, AgentRun run, long now) throws Exception {
        State state = load();
        Entry entry = resolve(state, id);
        if (entry == null) return "No encuentro una idea con ese ID único.";
        if (entry.stage != Stage.PLANNED || run == null || !"SUCCEEDED".equals(run.status)
                || run.createdAt <= entry.approvedAt || run.updatedAt < run.createdAt || run.updatedAt > now
                || run.id == null || !run.id.matches("[a-zA-Z0-9-]{1,60}")
                || !entry.goal.equals(run.goal) || !"VERIFIED".equals(run.goalVerification))
            return "No hay un resultado comprobado y vinculado al objetivo aprobado; la idea no cambia.";
        AgentGoalVerifier.Result verified = AgentGoalVerifier.evaluate(run);
        if (verified.verdict != AgentGoalVerifier.Verdict.VERIFIED || verified.evidenceIds.isEmpty()
                || !verified.criterion.equals(run.verificationCriterion)
                || !verified.evidenceId.equals(run.verificationEvidence)
                || !verified.evidenceIds.equals(run.verificationEvidenceIds)
                || verified.evidenceIds.stream().anyMatch(value -> value == null || !value.matches("[a-zA-Z0-9-]{1,60}")))
            return "Los recibos no prueban el objetivo aprobado; la idea no cambia.";
        entry.runId = run.id;
        entry.criterion = verified.criterion;
        entry.receiptIds = new ArrayList<>(verified.evidenceIds);
        entry.verifiedAt = now;
        entry.stage = Stage.VERIFIED_RESULT;
        save(state);
        return "Idea " + entry.id + " vinculada a un RESULTADO COMPROBADO por " + entry.criterion
                + "; no se convierte en memoria personal ni en una habilidad aprendida.";
    }

    public synchronized String list() throws Exception {
        State state = load();
        if (state.ideas.isEmpty()) return "No hay ideas conservadas.";
        StringBuilder out = new StringBuilder("Diario de ideas (propuestas, no recuerdos personales):");
        // Bounded summaries, exact content available with consulta idea ID.
        for (Entry entry : state.ideas) out.append("\n").append(entry.id).append(" · ").append(entry.stage)
                .append(" · ").append(entry.proposal.substring(0, Math.min(120, entry.proposal.length())));
        return out.toString();
    }

    /** Scoped retrieval only: never consult the current chat, profile, graph, or a semantic guess.
     * With multiple stored ideas the user chooses the ID, rather than recency inventing a match. */
    public synchronized String recallEarlierProposal() throws Exception {
        State state = load();
        if (state.ideas.isEmpty()) return "No tengo un proyecto guardado en mi diario de ideas. No puedo confirmar cuál propuse ni qué faltaba decidir.";
        if (state.ideas.size() > 1) {
            StringBuilder out = new StringBuilder("Tengo varias propuestas guardadas; no puedo saber a cuál te refieres sin elegir el ID:");
            for (Entry entry : state.ideas) out.append("\n").append(entry.id).append(" · ").append(entry.stage)
                    .append(" · ").append(entry.proposal.substring(0, Math.min(120, entry.proposal.length())));
            return out.append("\nConsulta idea ID para leer la propuesta exacta y lo que sigue pendiente.").toString();
        }
        Entry entry = state.ideas.get(0);
        String next = entry.stage == Stage.PROPOSED
                ? "No consta un objetivo aprobado ni una decisión específica registrada fuera de esa propuesta; falta confirmar el plan."
                : entry.stage == Stage.PLANNED
                    ? "El objetivo está aprobado; falta un resultado independientemente comprobado."
                    : "Consta un resultado comprobado para ese objetivo concreto, no para toda la propuesta.";
        return describeEntry(entry) + "\n" + next;
    }

    public synchronized String describe(String id) throws Exception {
        Entry entry = resolve(load(), id);
        if (entry == null) return "No encuentro una idea con ese ID único.";
        return describeEntry(entry);
    }

    private String describeEntry(Entry entry) {
        return "Idea " + entry.id + " · " + entry.stage + "\nPropuesta de la conversación (no evidencia):\n" + entry.proposal
                + (entry.goal == null ? "" : "\nObjetivo autorizado: " + entry.goal)
                + (entry.stage != Stage.VERIFIED_RESULT ? "\nSin resultado comprobado."
                : "\nPlan: " + entry.runId + " · criterio: " + entry.criterion + " · recibos: " + entry.receiptIds);
    }

    private Entry resolve(State state, String id) {
        if (id == null || !id.matches("[0-9a-f-]{8,36}")) return null;
        Entry found = null;
        for (Entry e : state.ideas) if (e.id.startsWith(id)) {
            if (found != null) return null;
            found = e;
        }
        return found;
    }

    private State load() throws Exception {
        String data = store.read();
        if (data == null) return new State();
        if (data.length() > 128000 || data.trim().isEmpty()) throw new IllegalArgumentException("Invalid idea journal");
        State state = JSON.fromJson(data, State.class);
        if (state == null || state.version != 1 || state.ideas == null || state.ideas.size() > MAX_IDEAS)
            throw new IllegalArgumentException("Invalid idea journal");
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (Entry e : state.ideas) {
            if (e == null || e.id == null || !e.id.matches("[0-9a-f-]{36}") || !ids.add(e.id)
                    || e.stage == null || e.proposal == null || e.proposal.isEmpty() || e.proposal.length() > MAX_PROPOSAL
                    || e.proposedAt <= 0 || e.savedAt < e.proposedAt || e.receiptIds == null || e.receiptIds.size() > 2
                    || (e.stage == Stage.PROPOSED && (e.goal != null || e.approvedAt != 0))
                    || (e.stage != Stage.PROPOSED && (e.goal == null || e.goal.isEmpty() || e.goal.length() > MAX_GOAL || e.approvedAt < e.savedAt))
                    || (e.stage != Stage.VERIFIED_RESULT && (e.runId != null || e.criterion != null || e.verifiedAt != 0 || !e.receiptIds.isEmpty()))
                    || (e.stage == Stage.VERIFIED_RESULT && (e.runId == null || e.runId.isEmpty() || e.runId.length() > 60
                    || e.criterion == null || !java.util.Arrays.asList("PUBLIC_READ","PUBLIC_READ_SET","ARITHMETIC_EXACT").contains(e.criterion)
                    || e.verifiedAt < e.approvedAt || e.receiptIds.isEmpty())))
                throw new IllegalArgumentException("Invalid idea record");
            for (String receipt : e.receiptIds) if (receipt == null || !receipt.matches("[a-zA-Z0-9-]{1,60}"))
                throw new IllegalArgumentException("Invalid idea receipt");
        }
        return state;
    }
    private void save(State state) throws Exception { store.write(JSON.toJson(state)); }
}
