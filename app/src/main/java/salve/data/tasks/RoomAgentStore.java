package salve.data.tasks;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import salve.core.agent.AgentEngine;
import salve.core.agent.AgentPolicy;
import salve.core.agent.AgentRun;
import salve.core.agent.AgentExperience;
import salve.data.db.*;
import salve.data.sync.CloudMemoryImporter;

/** Journal, statistics and final memory/outbox updates share Room transactions. */
public final class RoomAgentStore implements AgentEngine.Store {
    private final MemoriaDatabase db;
    private final AgentDao dao;
    private final BooleanSupplier syncEnabled;
    public RoomAgentStore(MemoriaDatabase db, BooleanSupplier syncEnabled) {
        this.db = db; this.dao = db.agentDao(); this.syncEnabled = syncEnabled;
    }
    public AgentRun create(String goal, boolean code, String bridge, long now) {
        return createWithId(UUID.randomUUID().toString(), goal, code, bridge, now);
    }
    /** A restored screen can retry the same request without creating another plan. */
    public AgentRun createWithId(String id, String goal, boolean code, String bridge, long now) {
        if (id == null || !UUID.fromString(id).toString().equals(id)) throw new IllegalArgumentException("Identificador de plan inválido.");
        if (goal == null || goal.trim().isEmpty() || goal.length() > 2048) throw new IllegalArgumentException("Indica un objetivo de hasta 2048 caracteres.");
        return db.runInTransaction(() -> {
            AgentRun existing = get(id);
            if (existing != null) {
                if (!existing.goal.equals(goal.trim()) || existing.codeAllowed != code)
                    throw new IllegalArgumentException("Ese envío ya contiene otro objetivo. Revisa el plan guardado.");
                return existing; // Preserve the original endpoint, grants, progress and terminal state.
            }
            if (dao.pendingCount() >= 20) throw new IllegalArgumentException("Hay 20 planes pendientes; termina o cancela alguno.");
            AgentRun run = new AgentRun(); run.id = id; run.goal = goal.trim();
            run.codeAllowed = code; run.bridge = bridge == null ? "" : bridge; run.createdAt = run.updatedAt = now;
            run.experience = AgentExperience.contextFor(run, learningHistory(), now);
            AgentRunEntity row = new AgentRunEntity(); row.id = run.id; row.createdAt = row.updatedAt = now; row.journal = run.encode();
            dao.insert(row); return run;
        });
    }
    @Override public AgentRun get(String id) { return snapshot(dao.get(id)); }
    private AgentRun snapshot(AgentRunEntity row) {
        if (row == null) return null;
        AgentRun run = AgentRun.decode(row.journal);
        run.status = row.status; run.owner = row.owner; run.leaseUntil = row.leaseUntil; run.updatedAt = row.updatedAt;
        return run;
    }
    public boolean paused() { return db.researchTaskDao().paused() != 0; }
    public void pause(boolean pause, long now) {
        db.runInTransaction(() -> {
            AgentControlEntity control = new AgentControlEntity(); control.paused = pause; db.researchTaskDao().control(control);
            if (pause) { dao.fence(now); db.researchTaskDao().fenceRunning(now); }
        });
    }
    public boolean cancel(String id, long now) { return dao.cancel(id, now) == 1; }
    public boolean resume(String id, long now) {
        return db.runInTransaction(() -> {
            AgentRun run = get(id);
            if (run == null || !run.canResume() || dao.pendingCount() >= 20 || dao.resume(id, now) != 1) return false;
            run.beginContinuation(); run.status = "QUEUED"; run.owner = ""; run.leaseUntil = 0; run.updatedAt = now;
            dao.resetJournal(id, run.encode()); return true;
        });
    }
    public AgentRun resolve(String reference) {
        if (reference == null || !(reference.equals("ultimo") || reference.matches("[a-f0-9-]{8,36}"))) return null;
        List<AgentRunEntity> rows = reference.equals("ultimo") ? dao.recent(1) : dao.matching(reference);
        if (rows.size() != 1) return null;
        AgentRunEntity row = rows.get(0);
        return snapshot(row);
    }
    public List<AgentRun> recent() {
        List<AgentRun> result = new ArrayList<>();
        for (AgentRunEntity row : dao.recent(50)) {
            try { result.add(snapshot(row)); }
            catch (IllegalArgumentException | com.google.gson.JsonParseException corrupt) {
                AgentRun placeholder = new AgentRun(); placeholder.id = row.id;
                placeholder.goal = "Registro inaccesible; original conservado."; placeholder.status = "BLOCKED";
                placeholder.journalUnavailable = true; placeholder.stage = AgentRun.MAX_STAGES - 1; placeholder.error = "No se pudo validar el diario.";
                placeholder.updatedAt = row.updatedAt; result.add(placeholder);
            }
        }
        return result;
    }
    private List<AgentRun> learningHistory() {
        List<AgentRun> result = new ArrayList<>();
        // Historical context is optional. Keep corrupt records intact, but do not let one poison a new plan.
        for (AgentRunEntity row : dao.recent(50)) {
            try { result.add(snapshot(row)); }
            catch (IllegalArgumentException | com.google.gson.JsonParseException corruptJournal) { }
        }
        return result;
    }
    public List<AgentRun> pending() { List<AgentRun> result = new ArrayList<>(); for (AgentRunEntity row : dao.pending()) result.add(snapshot(row)); return result; }
    @Override public AgentRun claim(String id, String owner, long now) {
        if (!TaskStoreGuards.leaseInput(owner, now, AgentEngine.LEASE_MS)) return null;
        return db.runInTransaction(() -> {
            if (dao.claim(id, owner, now, now + AgentEngine.LEASE_MS) != 1) return null;
            AgentRun run = get(id);
            if (run.attempts >= 8) {
                run.status = "BLOCKED"; run.error = "Ocho interrupciones o intentos; revisa el plan antes de reanudarlo.";
                dao.save(id, owner, run.encode(), run.status, now, 0); return null;
            }
            run.attempts++; dao.save(id, owner, run.encode(), "RUNNING", now, now + AgentEngine.LEASE_MS); return run;
        });
    }
    @Override public boolean owns(String id, String owner) {
        if (!TaskStoreGuards.owner(owner)) return false;
        AgentRun run = get(id); return run != null && run.status.equals("RUNNING") && run.owner.equals(owner) && !paused();
    }
    @Override public boolean save(AgentRun run, long now) {
        if (run == null || !TaskStoreGuards.leaseInput(run.owner, now, AgentEngine.LEASE_MS)) return false;
        return db.runInTransaction(() -> {
            AgentRun previous = get(run.id);
            if (!owns(run.id, run.owner)) return false;
            if (dao.save(run.id, run.owner, run.encode(), "RUNNING", now, now + AgentEngine.LEASE_MS) != 1) return false;
            for (int i = previous.observations.size(); i < run.observations.size(); i++) {
                AgentRun.Observation o = run.observations.get(i);
                if (!AgentPolicy.TOOLS.contains(o.tool)) continue;
                AgentToolStatEntity stat = dao.stat(o.tool);
                if (stat == null) { stat = new AgentToolStatEntity(); stat.tool = o.tool; }
                if (o.useful()) stat.successes++; else stat.failures++;
                stat.elapsedMs += o.elapsedMs; stat.updatedAt = now; dao.putStat(stat);
            }
            return true;
        });
    }
    @Override public boolean finish(AgentRun run, long now) {
        if (run == null || !TaskStoreGuards.leaseInput(run.owner, now, AgentEngine.LEASE_MS)) return false;
        return db.runInTransaction(() -> {
            if (!owns(run.id, run.owner) || !run.terminal()) return false;
            if (dao.save(run.id, run.owner, run.encode(), run.status, now, 0) != 1) return false;
            // Keep answers rejected by an independent contract in the plan journal only.
            // Neither memory retrieval nor cloud sync should reintroduce a rejected draft.
            if (run.archivable()) {
                RecuerdoEntity memory = new RecuerdoEntity();
                StringBuilder text = new StringBuilder("Resultado de plan solicitado: ").append(run.goal)
                        .append("\nEstado de ejecución/revisión: ").append(run.status)
                        .append("\nComprobación independiente: ").append(run.goalVerification)
                        .append(" (").append(run.verificationCriterion).append(")")
                        .append("\n").append(run.answer);
                for (AgentRun.Observation observation : run.observations) if (run.evidence.contains(observation.id))
                    text.append("\nFuente ").append(observation.id).append(" (").append(observation.tool).append("): ")
                            .append(String.join(" ", observation.sources));
                memory.frase = text.toString(); memory.timestamp = now; memory.emocion = "no evaluada"; memory.intensidad = 5;
                memory.etiquetas = new Gson().toJson(Arrays.asList("sintesis_agente", "plan:" + run.id));
                db.recuerdoDao().insertRecuerdo(memory);
                if (syncEnabled.getAsBoolean()) {
                    SyncEventEntity event = new SyncEventEntity(); event.createdAt = now; event.payload = CloudMemoryImporter.serialize(memory);
                    db.syncEventDao().insert(event);
                }
            }
            return true;
        });
    }
    @Override public void release(String id, String owner, long now) {
        if (TaskStoreGuards.leaseInput(owner, now, AgentEngine.LEASE_MS)) dao.release(id, owner, now);
    }
    /** Portable data only; never export credentials, bridge configuration or executable pending work. */
    public int exportHistory(java.io.Writer writer) throws java.io.IOException {
        Gson gson = new Gson();
        long plansEnd = dao.exportEnd(), tasksEnd = db.researchTaskDao().exportEnd();
        String cursor = "";
        int count = 0;
        writer.write("{\"format\":\"salve-history-1\"}\n");
        while (true) {
            List<AgentRunEntity> rows = dao.exportAfter(cursor, plansEnd);
            if (rows.isEmpty()) break;
            for (AgentRunEntity row : rows) {
                if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException();
                AgentRun plan = snapshot(row);
                com.google.gson.JsonObject record = new com.google.gson.JsonObject();
                record.addProperty("plan", row.id);
                record.addProperty("goal", plan.goal);
                record.addProperty("status", row.status);
                record.addProperty("createdAt", row.createdAt);
                record.addProperty("answer", plan.answer);
                record.addProperty("verification", plan.goalVerification);
                record.add("observations", gson.toJsonTree(plan.observations));
                record.add("evidence", gson.toJsonTree(plan.evidence));
                writer.write(gson.toJson(record)); writer.write('\n');
                cursor = row.id; count++;
            }
        }
        cursor = "";
        while (true) {
            List<ResearchTaskEntity> rows = db.researchTaskDao().exportAfter(cursor, tasksEnd);
            if (rows.isEmpty()) break;
            for (ResearchTaskEntity row : rows) {
                if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException();
                com.google.gson.JsonObject record = new com.google.gson.JsonObject();
                record.addProperty("research", row.id);
                record.addProperty("question", row.question);
                record.addProperty("createdAt", row.createdAt);
                record.addProperty("status", row.status);
                record.addProperty("receipt", row.receipt);
                writer.write(gson.toJson(record)); writer.write('\n');
                cursor = row.id; count++;
            }
        }
        writer.write("{\"complete\":true,\"records\":" + count + "}\n");
        writer.flush();
        return count;
    }
    public String statistics() { return new Gson().toJson(dao.stats()); }
    public AgentSubscriptionEntity subscribe(String goal, String event, long interval, String bridge, long now) {
        if (!Arrays.asList("TIMER", "APP_OPEN", "CHARGING").contains(event) || interval < 3_600_000L || interval > 720L * 3_600_000L
                || goal == null || goal.trim().isEmpty() || goal.length() > 2048) throw new IllegalArgumentException("Vigilancia inválida.");
        return db.runInTransaction(() -> {
            if (dao.subscriptionCount() >= 5) throw new IllegalArgumentException("Ya hay cinco vigilancias activas.");
            AgentSubscriptionEntity row = new AgentSubscriptionEntity(); row.id = UUID.randomUUID().toString();
            row.goal = goal.trim(); row.event = event; row.intervalMs = interval; row.bridge = bridge == null ? "" : bridge;
            row.nextAt = event.equals("TIMER") ? now + interval : now; dao.subscribe(row); return row;
        });
    }
    public List<AgentSubscriptionEntity> subscriptions() { return dao.subscriptions(); }
    public boolean unsubscribe(String id) { return dao.unsubscribe(id) == 1; }
    public List<AgentRun> signal(String event, long now) {
        return db.runInTransaction(() -> {
            List<AgentRun> created = new ArrayList<>();
            if (paused()) return created;
            for (AgentSubscriptionEntity s : dao.subscriptions()) if (s.event.equals(event) && s.nextAt <= now && dao.pendingCount() < 20) {
                if (dao.advance(s.id, s.nextAt, now + s.intervalMs) == 1) created.add(create(s.goal, false, s.bridge, now));
            }
            return created;
        });
    }
}
