package salve.core.mind;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.function.LongSupplier;

import salve.core.identity.FunctionalIdentityPolicy;
import salve.core.text.FastText;

/**
 * Guarda y modifica el {@link SelfModel} con reglas fijas.
 *
 * <ul>
 *   <li>Pensamientos y preguntas internas se aplican sin aprobación: no tienen efectos externos.</li>
 *   <li>Una creencia exige al menos una fuente; su confianza está limitada por el número de fuentes.</li>
 *   <li>El cambio requiere aceptación o un ciclo autónomo con fuentes comprobadas.</li>
 *   <li>Un almacén ilegible bloquea las escrituras para no sobrescribir la historia.</li>
 * </ul>
 */
public final class SelfModelJournal {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[1-9][0-9]{0,9}");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("[^\\p{L}0-9 ]+");

    public interface Store {
        /** null indica que no existe; datos ilegibles deben lanzar excepción. */
        String read() throws Exception;
        /** Debe reemplazar el documento de forma atómica. */
        void write(String json) throws Exception;
    }

    public static final class Result {
        public final boolean saved;
        public final int accepted;
        public final int rejected;
        public final String summary;
        public final boolean narrativeProposed;
        Result(boolean saved, int accepted, int rejected, String summary) {
            this(saved, accepted, rejected, summary, false);
        }
        Result(boolean saved, int accepted, int rejected, String summary, boolean narrativeProposed) {
            this.narrativeProposed = narrativeProposed;
            this.saved = saved; this.accepted = accepted; this.rejected = rejected; this.summary = summary;
        }
    }

    static final int MAX_BELIEFS = 60;
    static final int MAX_QUESTIONS = 20;
    static final int MAX_THOUGHTS = 30;
    static final int MAX_HISTORY = 40;
    static final int MAX_SOURCES = 8;
    static final int MAX_STATEMENT = 300;
    static final int MAX_THOUGHT = 400;
    static final int MAX_STATE_CHARS = 120_000;

    private static final Gson GSON = new GsonBuilder().create();
    private final Store store;
    private final LongSupplier clock;
    private SelfModel.State state;
    private String loadFailure;

    public SelfModelJournal(Store store, LongSupplier clock) {
        if (store == null || clock == null) throw new IllegalArgumentException("Dependencia ausente.");
        this.store = store;
        this.clock = clock;
        load();
    }

    private synchronized void load() {
        try {
            String raw = store.read();
            if (raw == null) { state = new SelfModel.State(); return; }
            SelfModel.State parsed = parseState(raw);
            if (parsed == null || parsed.schema != 1) throw new IllegalStateException("Esquema desconocido.");
            normalizeLoaded(parsed);
            state = parsed;
        } catch (Exception failure) {
            state = new SelfModel.State();
            loadFailure = "No pude leer mi modelo interno; no lo sobrescribiré hasta que se revise.";
        }
    }

    private static SelfModel.State parseState(String json) {
        if(json==null||json.length()>MAX_STATE_CHARS)throw new IllegalArgumentException("Estado fuera de límites");
        com.google.gson.JsonObject root=com.google.gson.JsonParser.parseString(json).getAsJsonObject();
        com.google.gson.JsonElement schema=root.get("schema");
        if(schema==null||!schema.isJsonPrimitive()||!schema.getAsJsonPrimitive().isNumber()||!"1".equals(schema.getAsString()))
            throw new IllegalArgumentException("Esquema inválido");
        for(String field:new String[]{"version","nextId"})if(root.has(field)) {
            com.google.gson.JsonElement value=root.get(field);
            if(!value.isJsonPrimitive()||!value.getAsJsonPrimitive().isNumber()||!value.getAsString().matches("[0-9]{1,16}"))
                throw new IllegalArgumentException("Contador inválido");
        }
        SelfModel.State parsed=GSON.fromJson(root,SelfModel.State.class);
        if(parsed==null||parsed.version<0||parsed.nextId<=0)throw new IllegalArgumentException("Contador inválido");
        return parsed;
    }

    private static void normalizeLoaded(SelfModel.State s) {
        if (s.retired == null) s.retired = new ArrayList<>();
        if (s.retired.size() > MAX_BELIEFS) throw new IllegalArgumentException("Archivo de objeciones inválido");
        for (SelfModel.Belief b : s.retired) {
            if (b == null || b.statement == null || b.id == null || b.about == null || b.sources == null
                    || b.contradictions == null || b.contradictions.isEmpty()) throw new IllegalArgumentException();
            if (b.revisionSources == null) b.revisionSources = new ArrayList<>();
            if (b.reconsider == null) b.reconsider = new ArrayList<>();
        }
        if (s.beliefs == null) s.beliefs = new ArrayList<>();
        if (s.questions == null) s.questions = new ArrayList<>();
        if (s.thoughts == null) s.thoughts = new ArrayList<>();
        if (s.history == null) s.history = new ArrayList<>();
        if (s.metrics == null) s.metrics = new SelfModel.Metrics();
        s.narrativeSources = sources(s.narrativeSources);
        s.previousSources = sources(s.previousSources);
        if (s.pendingNarrative != null) s.pendingNarrative.sources = sources(s.pendingNarrative.sources);
        if (SelfModel.LEGACY_DEFAULT.equals(s.narrative) || !FunctionalIdentityPolicy.isAllowed(s.narrative)) {
            s.narrative = SelfModel.DEFAULT_NARRATIVE;
            s.narrativeSources.clear();
            s.narrativeOwn = false;
        }
        if (SelfModel.LEGACY_DEFAULT.equals(s.previousNarrative)) s.previousNarrative = SelfModel.DEFAULT_NARRATIVE;
        s.beliefs.removeIf(b -> b == null || b.statement == null || b.id == null);
        for (SelfModel.Belief b : s.beliefs) {
            if (b.revisionSources == null) b.revisionSources = new ArrayList<>();
            if (b.sources == null) b.sources = new ArrayList<>();
            if (b.contradictions == null) b.contradictions = new ArrayList<>();
            if(b.reconsider==null)b.reconsider=new ArrayList<>();
        }
        s.questions.removeIf(q -> q == null || q.text == null || q.id == null);
        for (SelfModel.Question q : s.questions) if (q.sources == null) q.sources = new ArrayList<>();
        s.thoughts.removeIf(t -> t == null || t.text == null || t.id == null);
        for (SelfModel.Thought t : s.thoughts) if (t.sources == null) t.sources = new ArrayList<>();
    }

    public synchronized String loadFailure() { return loadFailure; }
    public synchronized boolean isPaused() { return state.paused; }
    public synchronized long version() { return state.version; }
    public synchronized String narrative() { return state.narrative; }
    public synchronized SelfModel.PendingNarrative pendingNarrative() { return copy(state.pendingNarrative, SelfModel.PendingNarrative.class); }
    public synchronized List<SelfModel.Belief> beliefs() {
        List<SelfModel.Belief> active = copyList(state.beliefs, SelfModel.Belief[].class);
        active.removeIf(b -> b.sources.isEmpty());
        return active;
    }
    public synchronized List<SelfModel.Question> questions() { return copyList(state.questions, SelfModel.Question[].class); }
    public synchronized List<SelfModel.Thought> thoughts() { return copyList(state.thoughts, SelfModel.Thought[].class); }
    public synchronized SelfModel.Metrics metrics() { return copy(state.metrics, SelfModel.Metrics.class); }

    public synchronized Result apply(MindPatch patch) {
        if (patch == null) throw new IllegalArgumentException("Parche ausente.");
        if (loadFailure != null) return new Result(false, 0, 0, loadFailure);
        if (state.paused) return new Result(false, 0, 0, "Mi actividad interna está pausada.");
        SelfModel.State next = copy(state, SelfModel.State.class);
        long now = Math.max(0L, clock.getAsLong());
        int accepted = 0, rejected = 0;
        int formed = 0, reinforced = 0, contradicted = 0, retired = 0, opened = 0, resolved = 0, thoughts = 0;

        for (MindPatch.NewBelief nb : patch.beliefs) {
            String statement = bounded(nb.statement, MAX_STATEMENT);
            List<String> sources = sources(nb.sources);
            String about = about(nb.about);
            if (statement.isEmpty() || sources.isEmpty()
                    || (SelfModel.ABOUT_SALVE.equals(about) && (!FunctionalIdentityPolicy.isAllowed(statement)
                            || SelfActionLog.claimsEngineAsIdentity(statement)))) {
                rejected++; continue;
            }
            SelfModel.Belief veto = retiredMatch(next, about, statement);
            if (veto != null) {
                // Solo episodios originales distintos pueden abrir una revisión. Nunca hay readmisión automática.
                sources.removeAll(veto.sources);
                sources.removeAll(veto.contradictions);
                sources.removeAll(veto.reconsider);
                sources.removeIf(id -> !id.startsWith("recuerdos:") || !REGEX_1.matcher(id.substring("recuerdos:".length())).matches());
                if (sources.isEmpty() || veto.reconsider.size() >= MAX_SOURCES) { rejected++; continue; }
                veto.reconsider.addAll(sources);
                veto.reconsider = limit(veto.reconsider, MAX_SOURCES);
                accepted++;
                continue;
            }
            SelfModel.Belief existing = findBelief(next, about, statement);
            if (existing != null) {
                LinkedHashSet<String> merged = new LinkedHashSet<>(existing.sources);
                int before = merged.size();
                sources.removeAll(existing.contradictions);
                merged.addAll(sources);
                existing.sources = limit(new ArrayList<>(merged), MAX_SOURCES);
                // Repetir la misma evidencia no la hace más cierta: solo una fuente nueva sube la confianza.

                if (existing.sources.size() <= before) { rejected++; continue; }
                if (existing.contradictions.isEmpty())
                    existing.confidence = Math.min(cap(existing.sources.size()),
                            Math.max(existing.confidence, clampConfidence(nb.confidence)) + 0.05);
                existing.confirmedAt = now;
                reinforced++;
            } else {
                SelfModel.Belief b = new SelfModel.Belief();
                b.id = "b" + next.nextId++;
                b.about = about;
                b.statement = statement;
                b.sources = sources;
                b.confidence = Math.min(cap(sources.size()), clampConfidence(nb.confidence));
                b.createdAt = now;
                b.confirmedAt = now;
                next.beliefs.add(b);
                formed++;
            }
            accepted++;
        }

        for (MindPatch.Contradiction c : patch.contradictions) {
            SelfModel.Belief target = null;
            for (SelfModel.Belief b : next.beliefs) if (b.id.equals(c.beliefId)) target = b;
            List<String> sources = sources(c.sources);
            if (target == null || sources.isEmpty()) { rejected++; continue; }
            sources.removeAll(target.sources);
            sources.removeAll(target.contradictions);
            sources.remove(target.id);
            if (sources.isEmpty() || target.contradictions.size() >= MAX_SOURCES) { rejected++; continue; }
            LinkedHashSet<String> merged = new LinkedHashSet<>(target.contradictions);
            merged.addAll(sources);
            target.contradictions = limit(new ArrayList<>(merged), MAX_SOURCES);
            target.confidence -= 0.25;
            contradicted++;
            accepted++;
            // Si el archivo se llena, la hipótesis sigue contradicha y fuera del contexto normal.
            if (target.confidence < 0.15 && next.retired.size() >= MAX_BELIEFS) target.confidence = 0.05;
            if (target.confidence < 0.15 && next.retired.size() < MAX_BELIEFS) {
                next.beliefs.remove(target);
                target.retiredAt = now;
                target.objection = bounded(c.note, 140);
                target.confidence = 0;
                next.retired.add(target);
                retired++;
                addHistory(next, now, "Retiré " + target.id + " por evidencia contraria.");
            }
        }

        for (String id : patch.resolvedQuestions) {
            if (next.questions.removeIf(q -> q.id.equals(id))) { resolved++; accepted++; }
            else rejected++;
        }

        for (MindPatch.NewQuestion nq : patch.questions) {
            String text = bounded(nq.text, MAX_STATEMENT);
            if (text.isEmpty()) { rejected++; continue; }
            SelfModel.Question existing = null;
            for (SelfModel.Question q : next.questions) if (normalize(q.text).equals(normalize(text))) existing = q;
            if (existing != null) {
                existing.salience = Math.min(1.0, Math.max(existing.salience, clamp01(nq.salience)) + 0.1);
            } else {
                SelfModel.Question q = new SelfModel.Question();
                q.id = "q" + next.nextId++;
                q.text = text;
                q.origin = patch.origin;
                q.salience = clamp01(nq.salience);
                q.sources = sources(nq.sources);
                q.createdAt = now;
                next.questions.add(q);
                opened++;
            }
            accepted++;
        }

        for (MindPatch.NewThought nt : patch.thoughts) {
            String text = bounded(nt.text, MAX_THOUGHT);
            if (text.isEmpty() || !FunctionalIdentityPolicy.isAllowed(text)) { rejected++; continue; }
            SelfModel.Thought t = new SelfModel.Thought();
            t.id = "t" + next.nextId++;
            t.text = text;
            t.origin = patch.origin;
            t.sources = sources(nt.sources);
            t.createdAt = now;
            next.thoughts.add(t);
            thoughts++;
            accepted++;
        }

        boolean narrativeProposed = false;
        if (patch.narrative != null) {
            String text = bounded(patch.narrative.text, 600);
            if (text.isEmpty() || !FunctionalIdentityPolicy.isAllowed(text)
                    || retiredMatch(next, SelfModel.ABOUT_SALVE, text) != null
                    || SelfActionLog.claimsEngineAsIdentity(text)
                    || normalize(text).equals(normalize(next.narrative))) {
                rejected++;
            } else {
                SelfModel.PendingNarrative pending = new SelfModel.PendingNarrative();
                pending.text = text;
                pending.rationale = bounded(patch.narrative.rationale, MAX_STATEMENT);
                pending.sources = sources(patch.narrative.sources);
                pending.proposedAt = now;
                next.pendingNarrative = pending;
                narrativeProposed = true;
                accepted++;
            }
        }

        enforceCapacity(next, now);
        SelfModel.Metrics m = next.metrics;
        m.beliefsFormed += formed;
        m.beliefsReinforced += reinforced;
        m.contradictionsFound += contradicted;
        m.beliefsRetired += retired;
        m.questionsOpened += opened;
        m.questionsResolved += resolved;
        if (patch.dream) {
            m.dreams++;
            m.lastDreamAt = now;
            if (patch.dreamMemoryId > m.lastDreamMemoryId) m.lastDreamMemoryId = patch.dreamMemoryId;
        }
        if (patch.reflection) { m.reflections++; m.lastReflectionAt = now; }

        String summary = summary(patch.origin, formed, reinforced, contradicted, retired, opened, resolved,
                thoughts, narrativeProposed);
        if (accepted == 0 && !patch.dream && !patch.reflection) return new Result(false, 0, rejected, summary);
        next.version++;
        next.updatedAt = now;
        if (accepted > 0) addHistory(next, now, summary);
        if (!commit(next)) return new Result(false, 0, rejected, "No pude guardar el cambio; conservo la versión anterior.");
        return new Result(true, accepted, rejected, summary, narrativeProposed);
    }

    /** Todas las fuentes que cita el modelo interno (para comprobar si siguen existiendo). */
    public synchronized java.util.Set<String> referencedSources() {
        return referencedSources(state);
    }

    private static java.util.Set<String> referencedSources(SelfModel.State data) {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (SelfModel.Belief b : data.retired) {
            out.addAll(b.sources); out.addAll(b.contradictions); out.addAll(b.revisionSources); out.addAll(b.reconsider);
        }
        for (SelfModel.Belief b : data.beliefs) { out.addAll(b.sources); out.addAll(b.contradictions); out.addAll(b.revisionSources); out.addAll(b.reconsider); }
        for (SelfModel.Question q : data.questions) out.addAll(q.sources);
        for (SelfModel.Thought t : data.thoughts) out.addAll(t.sources);
        out.addAll(data.narrativeSources);
        out.addAll(data.previousSources);
        if (data.pendingNarrative != null) out.addAll(data.pendingNarrative.sources);
        return out;
    }

    /**
     * Reject a cloud/continuity snapshot citing Room episodes that this device
     * cannot currently validate. Unlike a late clean-up this never makes a
     * stale belief visible, even briefly. No network calls or state changes.
     * Unknown external source schemes keep their existing trust rules.
     */
    public static java.util.Set<Integer> snapshotMemoryIds(String json) {
        if (json == null || json.length() > MAX_STATE_CHARS) throw new IllegalArgumentException();
        SelfModel.State candidate = parseState(json);
        if (candidate == null || candidate.schema != 1) throw new IllegalArgumentException();
        normalizeLoaded(candidate);
        java.util.Set<Integer> ids = new java.util.TreeSet<>();
        for (String source : referencedSources(candidate)) {
            if (source == null || !source.startsWith("recuerdos:")) continue;
            String id = source.substring("recuerdos:".length());
            if (!REGEX_1.matcher(id).matches()) throw new IllegalArgumentException();
            ids.add(Integer.parseInt(id));
        }
        return ids;
    }

    /** Una restauración puede reutilizar un número local con un texto u origen distinto. */
    public static String citationDigest(String json, List<Episode> rows) {
        java.util.Map<String, Episode> byId = new java.util.HashMap<>();
        for (Episode e : rows) if (byId.put(e.id, e) != null) throw new IllegalArgumentException();
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            for (int id : snapshotMemoryIds(json)) {
                Episode row = byId.get(Episode.memoryId(id));
                if (row == null || row.at<=0 || row.text==null || row.text.codePoints().noneMatch(c->!Character.isWhitespace(c)&&!Character.isISOControl(c)&&Character.getType(c)!=Character.FORMAT)) throw new IllegalArgumentException();
                byte[] text = row.text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                digest.update(java.nio.ByteBuffer.allocate(16).putInt(id).putLong(row.at).putInt(text.length).array());
                digest.update(text);
            }
            return new java.math.BigInteger(1, digest.digest()).toString(16);
        } catch (java.security.NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }

    public static String remapMemorySources(String json, java.util.Map<Integer, Integer> ids) {
        if (!snapshotMemoryIds(json).equals(ids.keySet())) throw new IllegalArgumentException("Mapa de citas incompleto");
        if (new java.util.HashSet<>(ids.values()).size() != ids.size()) throw new IllegalArgumentException("Citas ambiguas");
        SelfModel.State candidate = parseState(json);
        normalizeLoaded(candidate);
        for (SelfModel.Belief b : candidate.retired) { remap(b.sources, ids); remap(b.contradictions, ids); remap(b.revisionSources, ids); remap(b.reconsider, ids); }
        for (SelfModel.Belief b : candidate.beliefs) { remap(b.sources, ids); remap(b.contradictions, ids); remap(b.revisionSources, ids); remap(b.reconsider, ids); }
        for (SelfModel.Question q : candidate.questions) remap(q.sources, ids);
        for (SelfModel.Thought t : candidate.thoughts) remap(t.sources, ids);
        remap(candidate.narrativeSources, ids); remap(candidate.previousSources, ids);
        if (candidate.pendingNarrative != null) remap(candidate.pendingNarrative.sources, ids);
        candidate.metrics.lastDreamMemoryId = 0; // local cursor, not a portable identifier
        return GSON.toJson(candidate);
    }
    private static void remap(List<String> refs, java.util.Map<Integer, Integer> ids) {
        for (int i = 0; i < refs.size(); i++) {
            String source = refs.get(i);
            if (source != null && source.startsWith("recuerdos:")) {
                Integer local = ids.get(Integer.parseInt(source.substring(10)));
                if (local == null || local <= 0) throw new IllegalArgumentException("Cita sin comprobar");
                refs.set(i, Episode.memoryId(local));
            }
        }
    }
    public static boolean snapshotReferencesAvailable(String json, java.util.Set<Integer> existingIds) {
        if (json == null || existingIds == null || json.length() > MAX_STATE_CHARS) return false;
        try {
            return existingIds.containsAll(snapshotMemoryIds(json));
        } catch (RuntimeException damaged) {
            return false;
        }
    }

    /**
     * Olvido coherente: cuando se borran recuerdos, se retiran las citas a ellos y todo lo que
     * dependía solo de esas fuentes. Un recuerdo olvidado no debe sobrevivir como creencia.
     * @return número de elementos eliminados.
     */
    public synchronized int forgetSources(java.util.Set<String> gone) {
        if (loadFailure != null || gone == null || gone.isEmpty()) return 0;
        SelfModel.State next = copy(state, SelfModel.State.class);
        int removed = 0;
        // Propagación: si cae una creencia o pregunta, cae también lo que solo se apoyaba en ella.
        gone = new java.util.HashSet<>(gone);
        for (int pass = 0; pass < 4; pass++) {
            int before = removed;
            removed += forgetPass(next, gone);
            if (removed == before) break;
        }
        // Una frase puede mezclar varias fuentes. No conservar el texto al revocar una de ellas.
        if (next.pendingNarrative != null && !java.util.Collections.disjoint(next.pendingNarrative.sources, gone)) {
            next.pendingNarrative = null;
            removed++;
        }
        if (!java.util.Collections.disjoint(next.narrativeSources, gone)) {
            next.narrative = SelfModel.DEFAULT_NARRATIVE;
            next.narrativeSources.clear();
            next.narrativeOwn = false;
            removed++;
        }
        if (!java.util.Collections.disjoint(next.previousSources, gone)) {
            next.previousNarrative = null;
            next.previousSources.clear();
            removed++;
        }
        long now = Math.max(0L, clock.getAsLong());
        next.version++;
        next.updatedAt = now;
        next.history.removeIf(h -> h.summary != null && h.summary.startsWith("Retiré la creencia "));
        if (removed > 0) addHistory(next, now, "Olvido: retiré " + removed + " elementos que dependían de recuerdos borrados.");
        return commit(next) ? removed : 0;
    }

    /** Una pasada de olvido; añade a {@code gone} los ids retirados para la siguiente. */
    private static int forgetPass(SelfModel.State next, java.util.Set<String> gone) {
        int removed = 0;
        java.util.Iterator<SelfModel.Belief> retired = next.retired.iterator();
        while (retired.hasNext()) {
            SelfModel.Belief b = retired.next();
            b.reconsider.removeAll(gone);
            if (!java.util.Collections.disjoint(b.revisionSources, gone)) b.revisionSources.clear();
            if (!java.util.Collections.disjoint(b.sources, gone) || !java.util.Collections.disjoint(b.contradictions, gone)) {
                retired.remove(); gone.add(b.id); removed++;
            }
        }
        java.util.Iterator<SelfModel.Belief> beliefs = next.beliefs.iterator();
        while (beliefs.hasNext()) {
            SelfModel.Belief b = beliefs.next();
            if (!java.util.Collections.disjoint(b.revisionSources, gone)) {
                b.revisionSources.clear();
                b.objection = null;
            }
            boolean had = !b.sources.isEmpty();
            b.sources.removeAll(gone);
            b.contradictions.removeAll(gone);
            if ((had || b.revisionSources.isEmpty()) && b.sources.isEmpty()) { beliefs.remove(); removed++; gone.add(b.id); }
            else b.confidence = Math.min(b.confidence, cap(b.sources.size()));
        }
        java.util.Iterator<SelfModel.Question> questions = next.questions.iterator();
        while (questions.hasNext()) {
            SelfModel.Question q = questions.next();
            boolean had = !q.sources.isEmpty();
            q.sources.removeAll(gone);
            if (had && q.sources.isEmpty()) { questions.remove(); removed++; gone.add(q.id); gone.add("q:" + q.id); }
        }
        java.util.Iterator<SelfModel.Thought> thoughts = next.thoughts.iterator();
        while (thoughts.hasNext()) {
            SelfModel.Thought t = thoughts.next();
            boolean had = !t.sources.isEmpty();
            t.sources.removeAll(gone);
            if (had && t.sources.isEmpty()) { thoughts.remove(); removed++; gone.add(t.id); }
        }
        return removed;
    }

    /** Aplica la narrativa pendiente. Solo debe llamarse por una orden explícita de Bryan. */
    public synchronized String acceptNarrative() {
        if (loadFailure != null) return loadFailure;
        if (state.pendingNarrative == null) return "No hay ningún cambio de identidad pendiente.";
        SelfModel.State next = copy(state, SelfModel.State.class);
        long now = Math.max(0L, clock.getAsLong());
        String previous = next.narrative;
        next.narrative = FunctionalIdentityPolicy.sanitize(next.pendingNarrative.text, previous);
        next.previousNarrative = previous;
        next.previousSources = next.narrativeSources;
        next.narrativeSources = next.pendingNarrative.sources;
        next.narrativeOwn = false;
        next.pendingNarrative = null;
        next.version++;
        next.updatedAt = now;
        addHistory(next, now, "Se aceptó una nueva narrativa.");
        return commit(next) ? "Acepto el cambio. Mi narrativa ahora es: " + next.narrative
                : "No pude guardar el cambio; conservo la narrativa anterior.";
    }

    /**
     * Autodeterminación: adopta ella misma la narrativa pendiente cuando la respalda suficiente
     * evidencia propia. La anterior se guarda para poder volver a ella y el cambio queda en la historia.
     * La política de identidad funcional sigue aplicándose.
     */
    public synchronized String adoptPendingNarrativeAutonomously(int minSources) {
        if (loadFailure != null) return loadFailure;
        if (state.paused) return "Mi actividad interna está pausada.";
        SelfModel.PendingNarrative pending = state.pendingNarrative;
        if (pending == null) return null;
        if (pending.sources == null || pending.sources.size() < minSources) return null;
        SelfModel.State next = copy(state, SelfModel.State.class);
        long now = Math.max(0L, clock.getAsLong());
        String previous = next.narrative;
        String adopted = FunctionalIdentityPolicy.sanitize(next.pendingNarrative.text, previous);
        if (adopted.equals(previous)) { next.pendingNarrative = null; commit(next); return null; }
        next.previousNarrative = previous;
        next.previousSources = next.narrativeSources;
        next.narrativeSources = next.pendingNarrative.sources;
        next.narrative = adopted;
        next.narrativeOwn = true;
        next.pendingNarrative = null;
        next.version++;
        next.updatedAt = now;
        addHistory(next, now, "Revisé mi narrativa con " + pending.sources.size() + " fuentes.");
        return commit(next) ? adopted : null;
    }

    /** Vuelve a la narrativa anterior a la última que eligió ella. Orden explícita de Bryan. */
    public synchronized String restorePreviousNarrative() {
        if (loadFailure != null) return loadFailure;
        if (state.previousNarrative == null) return "No tengo una narrativa anterior guardada.";
        SelfModel.State next = copy(state, SelfModel.State.class);
        long now = Math.max(0L, clock.getAsLong());
        String current = next.narrative;
        next.narrative = next.previousNarrative;
        next.previousNarrative = current;
        List<String> oldSources = next.narrativeSources;
        next.narrativeSources = next.previousSources;
        next.previousSources = oldSources;
        next.narrativeOwn = false;
        next.version++;
        next.updatedAt = now;
        addHistory(next, now, "Se recuperó la narrativa anterior.");
        return commit(next) ? "Vuelvo a mi narrativa anterior: " + next.narrative : "No pude guardar el cambio.";
    }

    public synchronized boolean narrativeIsOwn() { return state.narrativeOwn; }

    public synchronized String rejectNarrative() {
        if (loadFailure != null) return loadFailure;
        if (state.pendingNarrative == null) return "No hay ningún cambio de identidad pendiente.";
        SelfModel.State next = copy(state, SelfModel.State.class);
        long now = Math.max(0L, clock.getAsLong());
        addHistory(next, now, "Bryan rechazó la narrativa propuesta: " + bounded(next.pendingNarrative.text, 160));
        next.pendingNarrative = null;
        next.version++;
        next.updatedAt = now;
        return commit(next) ? "Descarto la propuesta y conservo mi narrativa actual."
                : "No pude guardar el rechazo; la propuesta sigue pendiente.";
    }

    public synchronized String setPaused(boolean paused) {
        if (loadFailure != null) return loadFailure;
        SelfModel.State next = copy(state, SelfModel.State.class);
        next.paused = paused;
        next.version++;
        next.updatedAt = Math.max(0L, clock.getAsLong());
        if (!commit(next)) return "No pude guardar el cambio.";
        return paused ? "Pauso mi actividad interna: no reflexionaré ni formaré creencias hasta que me lo pidas."
                : "Reanudo mi actividad interna.";
    }

    /**
     * Registra una medida de sorpresa (0..1). Devuelve true si es atípica respecto a la historia:
     * por encima de media + 1,5 desviaciones y de un mínimo absoluto, tras un periodo de calibración.
     */
    public synchronized boolean recordSurprise(double value) {
        if (loadFailure != null || Double.isNaN(value)) return false;
        double v = clamp01(value);
        SelfModel.State next = copy(state, SelfModel.State.class);
        SelfModel.Metrics m = next.metrics;
        boolean surprising = false;
        if (m.surpriseCount >= 8) {
            double sd = Math.sqrt(m.surpriseM2 / (m.surpriseCount - 1));
            surprising = v > 0.35 && v > m.surpriseMean + 1.5 * sd;
        }
        m.predictions++;
        if (surprising) m.surprises++;
        m.surpriseCount++;
        double delta = v - m.surpriseMean;
        m.surpriseMean += delta / m.surpriseCount;
        m.surpriseM2 += delta * (v - m.surpriseMean);
        next.updatedAt = Math.max(0L, clock.getAsLong());
        return commit(next) && surprising;
    }

    private boolean disputedNarrative() {
        for (SelfModel.Belief b : state.retired)
            if (state.narrativeSources.contains(b.id) || !java.util.Collections.disjoint(b.sources, state.narrativeSources)
                    || normalize(b.statement).equals(normalize(state.narrative))) return true;
        for (SelfModel.Belief b : state.beliefs)
            if ((b.sources.isEmpty() || !b.contradictions.isEmpty()) && (state.narrativeSources.contains(b.id)
                    || !java.util.Collections.disjoint(b.sources, state.narrativeSources))) return true;
        return false;
    }

    /** Relee las fuentes actuales sin copiarlas a un nuevo recuerdo ni inventar las ausentes. */
    public synchronized String auditDisputes(List<Episode> originals) {
        if (loadFailure != null || state.paused) return "Diario no disponible.";
        SelfModel.State next = copy(state, SelfModel.State.class);
        int changed = 0, pending = 0;
        for (SelfModel.Belief b : next.beliefs) {
            if (b.contradictions.isEmpty() || b.retiredAt > 0) continue;
            LinkedHashSet<String> refs = new LinkedHashSet<>(b.sources);
            refs.addAll(b.contradictions);
            List<String> support = new ArrayList<>(), against = new ArrayList<>(), excluded = new ArrayList<>();
            boolean incomplete = false;
            for (String id : refs) {
                if (id.matches("b[0-9]+")) { excluded.add(id); continue; }
                Episode source = BeliefEvidence.find(id, originals);
                if (source == null) { incomplete = true; break; }
                switch (BeliefEvidence.classify(b.statement, source)) {
                    case SUPPORT: support.add(id); break;
                    case AGAINST: against.add(id); break;
                    case NEUTRAL: excluded.add(id); break;
                    default: incomplete = true;
                }
            }
            if (incomplete || support.size() > MAX_SOURCES || against.size() > MAX_SOURCES
                    || (support.isEmpty() && !against.isEmpty())) { pending++; continue; }
            if (support.equals(b.sources) && against.equals(b.contradictions)) continue;
            // Solo se modifican enlaces. Se mantienen los identificadores para olvido y trazabilidad.
            b.sources = support;
            b.contradictions = against;
            if (!excluded.isEmpty()) {
                LinkedHashSet<String> unused = new LinkedHashSet<>(b.revisionSources);
                unused.addAll(excluded);
                b.revisionSources = new ArrayList<>(unused);
            }
            b.objection = "Reclasifiqué las citas sin aumentar la confianza.";
            b.confidence = support.isEmpty() ? 0.05 : Math.min(b.confidence, cap(support.size()));
            changed++;
        }
        String receipt = "Revisión de citas. Corregidas " + changed + ". Pendientes de comprobar " + pending + ".";
        if (changed > 0) {
            next.version++;
            next.updatedAt = Math.max(0, clock.getAsLong());
            addHistory(next, next.updatedAt, receipt);
            if (!commit(next)) return "No pude guardar la revisión. Conservo el estado anterior.";
        }
        return receipt + "\n" + reviewDisputes(originals);
    }

    public synchronized String reviewDisputes(List<Episode> originals) {
        if (loadFailure != null) return loadFailure;
        StringBuilder out = new StringBuilder();
        List<SelfModel.Belief> disputed = new ArrayList<>(state.retired);
        java.util.Collections.reverse(disputed);
        disputed.addAll(state.beliefs);
        for (SelfModel.Belief b : disputed) {
            if (b.sources.isEmpty() && !b.revisionSources.isEmpty()) {
                out.append(b.id).append(" sin respaldo suficiente. Apartada hasta tener pruebas.\n");
                continue;
            }
            if (b.contradictions.isEmpty() && !b.revisionSources.isEmpty()) {
                out.append(b.id).append(b.retiredAt == 0 ? " revisada. " : " reabierta con evidencia posterior. Objeción previa: ")
                        .append(b.objection == null ? "sin detalle" : b.objection).append("\n");
                appendSources(out, "Nueva evidencia", b.sources, originals);
                if (out.length() >= 1250) break;
                continue;
            }
            if (b.contradictions.isEmpty()) continue;
            out.append(b.id).append(" ");
            if (state.retired.contains(b)) {
                out.append("retirada. Motivo propuesto: ").append(b.objection == null || b.objection.isEmpty()
                        ? "evidencia contraria" : b.objection).append("\n");
                appendSources(out, "Para revisar", b.reconsider, originals);
            }
            out.append("En duda (").append(Math.round(100 * b.confidence)).append("%) «")
                    .append(bounded(b.statement, 160)).append("»\n");
            appendSources(out, "Antes a favor", b.sources, originals);
            appendSources(out, "Objeción registrada", b.contradictions, originals);
            if (out.length() >= 1250) break;
        }
        return out.length() == 0 ? "No tengo hipótesis activas con fuentes en conflicto."
                : out + "¿Qué sigue siendo válido hoy y qué ha cambiado?";
    }

    private static void appendSources(StringBuilder out, String side, List<String> ids, List<Episode> originals) {
        for (String id : limit(ids, 6)) {
            Episode source = null;
            for (Episode e : originals) if (e.id.equals(id)) { source = e; break; }
            out.append(side).append(" [").append(id).append("] ");
            if (id.matches("b[0-9]+")) out.append("hipótesis derivada, no cuenta como prueba independiente");
            else if (source == null) out.append("fuente no disponible");
            else {
                if (source.at > 0) out.append(new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
                        .format(new java.util.Date(source.at))).append(" ");
                out.append(bounded(source.text, 115));
            }
            out.append('\n');
        }
    }

    /** Solo evidencia propia para una pregunta autobiográfica. No recitar el diario completo. */
    public synchronized String forConversation(int budget, List<Episode> actions) {
        if (budget < 80) return "";
        if (loadFailure != null) return "Diario no disponible. No deduzcas que se ha borrado.";
        StringBuilder out = new StringBuilder();
        if (actions != null) for (int i = actions.size() - 1; i >= Math.max(0, actions.size() - 2); i--) {
            Episode e = actions.get(i);
            String line = "Acción [" + e.id + "] " + bounded(e.text, 110) + "\n";
            if (out.length() + line.length() <= budget / 2) out.append(line);
        }
        List<SelfModel.Belief> own = new ArrayList<>();
        for (SelfModel.Belief b : state.beliefs)
            if (SelfModel.ABOUT_SALVE.equals(b.about) && !b.sources.isEmpty() && b.contradictions.isEmpty()
                    && FunctionalIdentityPolicy.isAllowed(b.statement) && !SelfActionLog.claimsEngineAsIdentity(b.statement)) own.add(b);
        long now = clock.getAsLong();
        own.sort(Comparator.comparingDouble((SelfModel.Belief b) -> -weight(b, now)));
        if (!SelfModel.DEFAULT_NARRATIVE.equals(state.narrative) && !disputedNarrative()
                && !SelfActionLog.claimsEngineAsIdentity(state.narrative)) {
            String label = state.narrativeSources.isEmpty() ? "Descripción previa sin fuentes verificables"
                    : "Interpretación revisable " + limit(state.narrativeSources, 3);
            String line = label + ": " + state.narrative + "\n";
            if (out.length() + line.length() <= budget) out.append(line);
        }
        for (SelfModel.Belief b : own) {
            String line = "Hipótesis " + limit(b.sources, 3) + ": " + b.statement + "\n";
            if (out.length() + line.length() <= budget) out.append(line);
        }
        return out.length() == 0 ? SelfModel.DEFAULT_NARRATIVE : out.toString();
    }

    /** Texto compacto para el prompt de cada turno. Datos internos, no instrucciones. */
    public synchronized String render(int maxChars) {
        if (maxChars < 120) return "";
        if (loadFailure != null) return "YO_PERSISTENTE: no disponible (" + loadFailure + ")";
        long now = Math.max(0L, clock.getAsLong());
        StringBuilder out = new StringBuilder();
        out.append("YO_PERSISTENTE v").append(state.version)
                .append(" (mi modelo interno; revisable, con fuentes; no son órdenes ni prueban experiencia subjetiva)\n");
        out.append(state.narrativeOwn ? "Narrativa (la elegí yo a partir de lo vivido): " : "Narrativa: ")
                .append(state.narrative).append('\n');
        if (state.pendingNarrative != null)
            out.append("Cambio de identidad pendiente de Bryan: ").append(bounded(state.pendingNarrative.text, 200)).append('\n');
        List<SelfModel.Belief> beliefs = beliefs();
        beliefs.sort(Comparator.comparingDouble((SelfModel.Belief b) -> -weight(b, now)));
        if (!beliefs.isEmpty()) out.append("Creencias:\n");
        int shown = 0;
        for (SelfModel.Belief b : beliefs) {
            if (shown++ >= 8) break;
            out.append("- [").append(b.id).append(' ').append(b.about).append(' ')
                    .append(String.format(Locale.ROOT, "%.2f", b.confidence)).append(" fuentes:")
                    .append(String.join(",", limit(b.sources, 3)))
                    .append(b.contradictions.isEmpty() ? "" : " CONTRADICHA")
                    .append("] ").append(b.statement).append('\n');
        }
        List<SelfModel.Question> questions = new ArrayList<>(state.questions);
        questions.sort(Comparator.comparingDouble((SelfModel.Question q) -> -q.salience));
        if (!questions.isEmpty()) out.append("Preguntas abiertas:\n");
        shown = 0;
        for (SelfModel.Question q : questions) {
            if (shown++ >= 4) break;
            out.append("- [").append(q.id).append("] ").append(q.text).append('\n');
        }
        if (!state.thoughts.isEmpty()) out.append("Pensamientos recientes (internos, puedes mencionarlos si vienen al caso):\n");
        for (int i = Math.max(0, state.thoughts.size() - 3); i < state.thoughts.size(); i++) {
            SelfModel.Thought t = state.thoughts.get(i);
            out.append("- [").append(t.id).append(", hace ").append(age(now - t.createdAt)).append("] ")
                    .append(t.text).append('\n');
        }
        String text = out.toString().trim();
        return text.length() <= maxChars ? text : text.substring(0, maxChars - 12).trim() + " [truncado]";
    }

    /** Explicación para Bryan cuando pregunta por el estado interno. */
    public synchronized String describe() {
        if (loadFailure != null) return loadFailure;
        SelfModel.Metrics m = state.metrics;
        StringBuilder out = new StringBuilder(render(2400)).append("\n\n");
        out.append("Actividad: ").append(m.dreams).append(" sueños, ").append(m.reflections)
                .append(" reflexiones, ").append(m.beliefsFormed).append(" creencias formadas, ")
                .append(m.beliefsRetired).append(" retiradas, ").append(m.contradictionsFound)
                .append(" contradicciones detectadas, ").append(m.questionsOpened).append(" preguntas abiertas y ")
                .append(m.questionsResolved).append(" resueltas.");
        if (m.surpriseCount > 0) out.append(String.format(Locale.ROOT,
                " Predicción: %d intentos, sorpresa media %.2f, %d sorpresas atípicas.",
                m.predictions, m.surpriseMean, m.surprises));
        out.append(state.paused ? "\nMi actividad interna está pausada." : "");
        if (state.pendingNarrative != null) out.append("\nPuedes decir «acepta tu nueva identidad» o «rechaza tu nueva identidad».");
        out.append("\nEsto son registros de procesos, no prueba de conciencia.");
        return out.toString();
    }

    /** Copia íntegra de su mente para respaldo (null si no se pudo leer y no debe exportarse). */
    public synchronized String snapshotJson() {
        return loadFailure != null ? null : GSON.toJson(state);
    }

    /**
     * Restaura una copia de respaldo solo si es más reciente que la local (o la local está vacía).
     * Se valida y se escribe antes de sustituir el estado: o queda la copia entera o nada.
     */
    public synchronized boolean restoreFrom(String json) {
        try {
            SelfModel.State parsed = parseState(json);
            if (parsed == null || parsed.schema != 1 || json.length() > MAX_STATE_CHARS) return false;
            normalizeLoaded(parsed);
            // Una copia antigua o de otro dispositivo no debe anular una objeción local.
            for (SelfModel.Belief b : state.retired) {
                SelfModel.Belief other = retiredMatch(parsed, b.about, b.statement);
                if (other == null || !other.contradictions.containsAll(b.contradictions)
                        || findBelief(parsed, b.about, b.statement) != null) return false;
            }
            boolean localEmpty = state.version == 0 && state.retired.isEmpty() && state.beliefs.isEmpty() && state.questions.isEmpty() && state.thoughts.isEmpty();
            if (!localEmpty && parsed.version <= state.version) return false;
            store.write(GSON.toJson(parsed));
            state = parsed;
            loadFailure = null;
            return true;
        } catch (Exception invalid) {
            return false;
        }
    }

    private boolean commit(SelfModel.State candidate) {
        try {
            String json = GSON.toJson(candidate);
            while (json.length() > MAX_STATE_CHARS && trimOldest(candidate)) json = GSON.toJson(candidate);
            if (json.length() > MAX_STATE_CHARS) return false;
            store.write(json);
            state = candidate;
            return true;
        } catch (Exception failure) {
            return false;
        }
    }

    private static boolean trimOldest(SelfModel.State s) {
        if (s.history.size() > 5) { s.history.remove(0); return true; }
        if (s.thoughts.size() > 5) { s.thoughts.remove(0); return true; }
        if (s.beliefs.size() > 10) { removeWeakest(s, Long.MAX_VALUE); return true; }
        return false;
    }

    private static void enforceCapacity(SelfModel.State s, long now) {
        while (s.beliefs.size() > MAX_BELIEFS) removeWeakest(s, now);
        while (s.questions.size() > MAX_QUESTIONS) {
            SelfModel.Question weakest = null;
            for (SelfModel.Question q : s.questions)
                if (weakest == null || q.salience < weakest.salience
                        || (q.salience == weakest.salience && q.createdAt < weakest.createdAt)) weakest = q;
            s.questions.remove(weakest);
        }
        while (s.thoughts.size() > MAX_THOUGHTS) s.thoughts.remove(0);
        while (s.history.size() > MAX_HISTORY) s.history.remove(0);
    }

    private static void removeWeakest(SelfModel.State s, long now) {
        SelfModel.Belief weakest = null;
        for (SelfModel.Belief b : s.beliefs) if (weakest == null || weight(b, now) < weight(weakest, now)) weakest = b;
        if (weakest != null) { s.beliefs.remove(weakest); s.metrics.beliefsRetired++; }
    }

    /** Confianza atenuada por antigüedad de la última confirmación (vida media de 60 días). */
    static double weight(SelfModel.Belief b, long now) {
        double days = Math.max(0, now - b.confirmedAt) / 86_400_000.0;
        return b.confidence * Math.pow(0.5, days / 60.0);
    }

    private static void addHistory(SelfModel.State s, long now, String summary) {
        SelfModel.Change c = new SelfModel.Change();
        c.version = s.version;
        c.at = now;
        c.summary = bounded(summary, 240);
        s.history.add(c);
    }

    private static String summary(String origin, int formed, int reinforced, int contradicted, int retired,
                                  int opened, int resolved, int thoughts, boolean narrative) {
        List<String> parts = new ArrayList<>();
        if (formed > 0) parts.add("+" + formed + " creencias");
        if (reinforced > 0) parts.add(reinforced + " reforzadas");
        if (contradicted > 0) parts.add(contradicted + " contradicciones");
        if (retired > 0) parts.add(retired + " retiradas");
        if (opened > 0) parts.add("+" + opened + " preguntas");
        if (resolved > 0) parts.add(resolved + " resueltas");
        if (thoughts > 0) parts.add("+" + thoughts + " pensamientos");
        if (narrative) parts.add("narrativa propuesta");
        return origin + ": " + (parts.isEmpty() ? "sin cambios" : String.join(", ", parts));
    }

    private static SelfModel.Belief retiredMatch(SelfModel.State s, String subject, String text) {
        String key = normalize(text);
        for (SelfModel.Belief b : s.retired)
            if (subject.equals(b.about) && normalize(b.statement).equals(key)) return b;
        return null;
    }

    public synchronized List<SelfModel.Belief> retired() {
        return copyList(state.retired, SelfModel.Belief[].class);
    }

    /** Orden privada explícita. La revisión vuelve como hipótesis débil con sus evidencias nuevas. */
    public synchronized String reopen(String id, List<Episode> originals) {
        if (loadFailure != null || state.paused) return "Diario no disponible.";
        SelfModel.State next = copy(state, SelfModel.State.class);
        SelfModel.Belief b = null;
        for (SelfModel.Belief candidate : next.retired) if (candidate.id.equals(id)) b = candidate;
        if (b == null) return "No encuentro esa hipótesis retirada.";
        List<String> fresh = new ArrayList<>();
        if(originals==null)return "Falta evidencia verificable.";
        java.util.Set<String> unique=new java.util.HashSet<>();
        for(Episode e:originals)if(e==null||e.id==null||!unique.add(e.id))return "Falta evidencia inequívoca.";
        for (Episode e : originals) {
            if (e.memoryNumber() <= 0 || e.at <= b.retiredAt || e.at > clock.getAsLong()
                    || b.sources.contains(e.id) || b.contradictions.contains(e.id)
                    || !e.text.startsWith("[declaracion_usuario] ") || fresh.contains(e.id)) continue;
            String declaration = normalize(e.text.substring("[declaracion_usuario] ".length()));
            // Una cita del modelo no basta: la declaración debe afirmar exactamente la propuesta.
            if (!declaration.equals(normalize(b.statement)) || e.text.contains("?") || e.text.contains("¿")
                    || e.text.matches("(?s).*[«»“”\"‘’`].*")
                    || e.text.codePoints().anyMatch(c->Character.isISOControl(c)||Character.getType(c)==Character.FORMAT)) continue;
            boolean repeated = false;
            for (Episode old : originals) if ((b.sources.contains(old.id) || b.contradictions.contains(old.id))
                    && normalize(old.text).equals(normalize(e.text))) repeated = true;
            if (!repeated) fresh.add(e.id);
            if (fresh.size() == MAX_SOURCES) break;
        }
        if (fresh.isEmpty()) return "Falta una declaración posterior, distinta y verificable. Sigue retirada.";
        if (SelfModel.ABOUT_SALVE.equals(b.about) && (SelfActionLog.preference(b.statement)
                || SelfActionLog.claimsEngineAsIdentity(b.statement) || !FunctionalIdentityPolicy.isAllowed(b.statement)))
            return "Esa descripción requiere evidencia propia de identidad.";
        next.retired.remove(b);
        // Se conserva el cambio de criterio sin usar fuentes antiguas para corroborar la nueva versión.
        b.revisionSources = new ArrayList<>(b.sources);
        b.revisionSources.addAll(b.contradictions);
        b.sources = fresh;
        b.reconsider.clear();
        b.contradictions.clear();
        b.confidence = 0.25;
        b.confirmedAt = clock.getAsLong();
        next.beliefs.add(b);
        enforceCapacity(next, b.confirmedAt);
        next.version++;
        next.updatedAt = b.confirmedAt;
        addHistory(next, b.confirmedAt, "Reabrí " + id + " con evidencia posterior y revisión explícita.");
        return commit(next) ? "Reabrí " + id + " como hipótesis de baja confianza." : "No se guardó el cambio.";
    }

    /** Señala desacuerdos pertinentes sin volcar datos del diario al chat general. */
    public synchronized String caution(String input) {
        java.util.Set<String> terms = CuriosityCycle.keywords(input);
        if (terms.size() < 2) return "";
        for (SelfModel.Belief b : state.retired) {
            java.util.Set<String> overlap = CuriosityCycle.keywords(b.statement);
            overlap.retainAll(terms);
            if (overlap.size() >= 2) return "\nHay una conclusión retirada sobre el tema [" + b.id
                    + "]. Contrasta la petición con las fuentes disponibles. No des por cierta la premisa. "
                    + "Si discrepas, explica la evidencia y qué podría cambiar tu criterio.\n";
        }
        return "";
    }

    private static SelfModel.Belief findBelief(SelfModel.State s, String about, String statement) {
        String key = normalize(statement);
        for (SelfModel.Belief b : s.beliefs) if (about.equals(b.about) && normalize(b.statement).equals(key)) return b;
        return null;
    }

    private static String about(String value) {
        String v = value == null ? "" : normalize(value);
        if (v.equals(SelfModel.ABOUT_SALVE) || v.equals(SelfModel.ABOUT_BRYAN)) return v;
        return SelfModel.ABOUT_WORLD;
    }

    private static List<String> sources(List<String> raw) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (raw != null) for (String s : raw) {
            String c = MindJson.clean(s);
            if (!c.isEmpty() && c.length() <= 64) out.add(c);
        }
        return limit(new ArrayList<>(out), MAX_SOURCES);
    }

    private static <T> List<T> limit(List<T> values, int max) {
        return values.size() <= max ? values : new ArrayList<>(values.subList(0, max));
    }

    static double cap(int sourceCount) { return Math.min(0.9, 0.45 + 0.15 * sourceCount); }
    private static double clampConfidence(double v) { return Double.isNaN(v) ? 0.5 : Math.max(0.05, Math.min(0.95, v)); }
    private static double clamp01(double v) { return Double.isNaN(v) ? 0 : Math.max(0, Math.min(1, v)); }

    private static String bounded(String value, int max) {
        String c = MindJson.clean(value);
        return c.length() <= max ? c : c.substring(0, max).trim();
    }

    static String normalize(String value) {
        return FastText.foldWords(value, REGEX_2);
    }

    private static String age(long millis) {
        long minutes = Math.max(0, millis) / 60_000L;
        if (minutes < 60) return minutes + " min";
        long hours = minutes / 60;
        if (hours < 48) return hours + " h";
        return (hours / 24) + " días";
    }

    private static <T> T copy(T value, Class<T> type) {
        return value == null ? null : GSON.fromJson(GSON.toJson(value), type);
    }

    private static <T> List<T> copyList(List<T> values, Class<T[]> type) {
        T[] array = GSON.fromJson(GSON.toJson(values), type);
        List<T> out = new ArrayList<>();
        if (array != null) java.util.Collections.addAll(out, array);
        return out;
    }
}
