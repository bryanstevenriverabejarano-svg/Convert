package salve.core.mind;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * Mapa de su mente con datos reales: su narrativa en el centro, sus creencias (con la confianza y
 * los recuerdos en que se basan), sus preguntas abiertas, sus pensamientos recientes, las personas
 * que conoce y los temas de sus recuerdos. Sustituye al grafo «creativo» antiguo, que se llenaba
 * de hallazgos sin relación con lo que piensa de verdad.
 *
 * <p>Java puro: recibe los datos ya leídos y devuelve JSON y una página que se abre sin conexión.</p>
 */
public final class MindMap {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[^a-z0-9ñ:_ ]");

    /** Un recuerdo tal como lo guarda la base de datos. */
    public static final class Memory {
        public final int id; public final String text; public final List<String> tags; public final long at; public final int intensity;
        public Memory(int id, String text, List<String> tags, long at, int intensity) {
            this.id = id; this.text = text == null ? "" : text; this.tags = tags == null ? new ArrayList<>() : tags;
            this.at = at; this.intensity = intensity;
        }
    }
    /** Una persona y su relación con Bryan («madre», «hermana»…; vacío si es él). */
    public static final class Person {
        public final String name, relation;
        public Person(String name, String relation) { this.name = name; this.relation = relation == null ? "" : relation; }
    }

    public static final int MAX_MEMORIES = 40, MAX_TOPICS = 14;

    /** Etiquetas técnicas que no son temas. */
    private static final Pattern TECH_TAG = Pattern.compile(
            "^(hecho_usuario|declaracion_directa|memoria_(manual|auto)|profile:.*|manifiesto|identidad_creativa|investigacion_publica|"
            + "nube|cloud.*|sync.*|sistema|auto.*|interno|diagnostico|registro|evento|turno|conversacion|chat|voz|texto|"
            + "dibujo_.*|sketch.*|research.*|web.*|tool.*|herramienta.*|accion.*|recibo.*|[a-z]+_[0-9a-f]{6,}|\\d+|"
            // Origen o formato del registro, no de qué trata: llenaban el mapa de «pcloud», «user_message»…
            + "pcloud|diario_local|user_message|voice_message|assistant_message|memory|memoria|message|mensaje|"
            + "busqueda_conversacional|mi_cuento|fuentes_externas|archivo_automatico|vocabulario_usuario|"
            + "imagen|foto|fotos|foto:.*|escena|visual.*|photo.*|importante|recuerdo|recuerdos|local|remoto|restaurado|legacy)$");
    private static final Pattern SOURCE_MEMORY = Pattern.compile("^recuerdos?:(\\d+)$");

    private static final String EXACT_REFERENCE = "referencia_explicita";
    private static final String SHARED_TAG = "etiqueta_compartida";
    private static final String TEXT_MENTION = "mencion_textual_no_verificada";

    private final JsonArray nodes = new JsonArray(), edges = new JsonArray();
    private final Set<String> ids = new HashSet<>();

    private MindMap() { }

    public static JsonObject build(String narrative, List<SelfModel.Belief> beliefs, List<SelfModel.Question> questions,
                                   List<SelfModel.Thought> thoughts, List<Person> people, List<Memory> memories,
                                   List<LessonBook.Lesson> lessons, String creatorName) {
        return build(narrative, null, null, beliefs, questions, thoughts, people, memories, lessons, creatorName);
    }

    /** @param history su biografía en una frase; @param mission el encargo de Bryan (pueden ser null) */
    public static JsonObject build(String narrative, String history, String mission, List<SelfModel.Belief> beliefs,
                                   List<SelfModel.Question> questions, List<SelfModel.Thought> thoughts, List<Person> people,
                                   List<Memory> memories, List<LessonBook.Lesson> lessons, String creatorName) {
        return build(narrative, history, mission, beliefs, questions, thoughts, people, memories, lessons, creatorName, null);
    }

    /** Available action episodes are read-only and optional; no missing reference is reconstructed. */
    public static JsonObject build(String narrative, String history, String mission, List<SelfModel.Belief> beliefs,
                                   List<SelfModel.Question> questions, List<SelfModel.Thought> thoughts, List<Person> people,
                                   List<Memory> memories, List<LessonBook.Lesson> lessons, String creatorName, List<Episode> availableActions) {
        MindMap m = new MindMap();
        String creator = creatorName == null || creatorName.trim().isEmpty() ? "Bryan" : creatorName.trim();
        m.node("yo", "Salve", "yo", (narrative == null || narrative.isEmpty() ? "Mi narrativa aún no está escrita." : narrative)
                + (history == null || history.isEmpty() ? "" : "\n\n" + history)
                + (mission == null || mission.isEmpty() ? "" : "\n\nMi misión (encargo de " + creator.split(" ")[0] + "): " + mission), 1.0);
        m.node("p:bryan", creator.split(" ")[0], "persona", creator + " · mi creador", 0.9);
        m.edge("yo", "p:bryan", "me creó");
        Map<String, String> personByName = new HashMap<>();
        Set<String> ambiguousNames = new HashSet<>();
        registerName(personByName, ambiguousNames, norm(creator.split(" ")[0]), "p:bryan");
        registerName(personByName, ambiguousNames, "bryan", "p:bryan");
        if (people != null) for (Person p : people) {
            if (p == null || p.name == null || p.name.trim().isEmpty() || p.relation.isEmpty()) continue;
            String id = "p:" + norm(p.name).replace(' ', '_');
            if (m.ids.contains(id)) continue;
            m.node(id, p.name.split(" ")[0], "persona", p.name + " · " + p.relation + " de " + creator.split(" ")[0], 0.6);
            m.edge("p:bryan", id, p.relation);
            registerName(personByName, ambiguousNames, norm(p.name.split(" ")[0]), id);
        }
        Map<Integer, Memory> byId = new LinkedHashMap<>();
        if (memories != null) for (Memory mem : memories) if (mem != null) byId.put(mem.id, mem);
        Set<Integer> shownMemories = new HashSet<>();
        int b = 0;
        if (beliefs != null) for (SelfModel.Belief belief : beliefs) {
            if (belief == null || belief.statement == null || belief.statement.trim().isEmpty()) continue;
            String id = "b:" + (belief.id == null ? String.valueOf(b) : belief.id); b++;
            boolean contradicted = belief.contradictions != null && !belief.contradictions.isEmpty();
            String detail = belief.statement + String.format(Locale.ROOT, "\nConfianza: %.0f %%", belief.confidence * 100)
                    + (contradicted ? "\nHay algo que la contradice." : "")
                    + (belief.sources == null || belief.sources.isEmpty() ? "" : "\nFuentes: " + String.join(", ", belief.sources));
            m.node(id, shorten(belief.statement, 60), contradicted ? "creencia_dudosa" : "creencia", detail, Math.max(0.2, belief.confidence));
            String about = norm(belief.about);
            String target = "yo".equals(about) || "salve".equals(about) || about.isEmpty() ? "yo" : personByName.get(about);
            m.edge(target == null ? "yo" : target, id, "cree");
            m.linkSources(id, belief.sources, "se basa en", byId, shownMemories);
            m.linkSources(id, belief.contradictions, "evidencia en contra", byId, shownMemories);
            m.linkSources(id, belief.revisionSources, "motivó una revisión", byId, shownMemories);
        }
        // First create the set of actual questions, independent of display order.
        Map<String, SelfModel.Question> questionByNode = new LinkedHashMap<>();
        Set<String> knownQuestions = new HashSet<>();
        if (questions != null) for (SelfModel.Question q : questions) {
            if (q == null || q.text == null || q.text.trim().isEmpty()) continue;
            String id = q.id == null ? "q:sin_id_" + questionByNode.size() : "q:" + q.id;
            questionByNode.putIfAbsent(id, q);
            if (q.id != null && !q.id.trim().isEmpty()) knownQuestions.add(id);
        }
        Map<String, Episode> actionsByRef = new LinkedHashMap<>();
        if (availableActions != null) for (Episode action : availableActions)
            if (action != null && action.id.startsWith("acciones:")) actionsByRef.putIfAbsent(action.id, action);

        Map<String, QuestionTrace> traces = new LinkedHashMap<>();
        for (Map.Entry<String, SelfModel.Question> entry : questionByNode.entrySet()) {
            String id = entry.getKey();
            SelfModel.Question q = entry.getValue();
            QuestionTrace trace = new QuestionTrace(id, q.sources, byId, knownQuestions, actionsByRef);
            traces.put(id, trace);
            m.node(id, shorten(q.text, 60), "pregunta", trace.describe(q), 0.3 + Math.min(0.5, q.salience));
            m.edge("yo", id, "se pregunta");
        }
        for (Map.Entry<String, QuestionTrace> entry : traces.entrySet()) {
            String id = entry.getKey();
            QuestionTrace trace = entry.getValue();
            m.linkSources(id, questionByNode.get(id).sources, "origina la pregunta", byId, shownMemories);
            for (String ref : trace.questionLinks) m.edge(id, ref, "referencia a otra pregunta", EXACT_REFERENCE);
            for (String ref : trace.actionLinks) {
                Episode action = actionsByRef.get(ref);
                String nodeId = "act:" + ref;
                m.node(nodeId, "Acción registrada", "accion", "Acción disponible en el diario local.\nFecha: "
                        + dateLabel(action.at) + "\nLa referencia no prueba que una afirmación sea verdadera.", 0.4);
                m.edge(id, nodeId, "referencia a acción registrada", EXACT_REFERENCE);
            }
        }
        if (thoughts != null) {
            int from = Math.max(0, thoughts.size() - 6);
            for (int i = from; i < thoughts.size(); i++) {
                SelfModel.Thought t = thoughts.get(i);
                if (t == null || t.text == null || t.text.trim().isEmpty()) continue;
                String id = "t:" + (t.id == null ? i : t.id);
                m.node(id, shorten(t.text, 60), "pensamiento", t.text, 0.35);
                m.edge("yo", id, "piensa");
                m.linkSources(id, t.sources, "origina el pensamiento", byId, shownMemories);
            }
        }
        if (lessons != null) {
            int n = 0;
            for (LessonBook.Lesson l : lessons) {
                if (l == null || l.expected == null || n++ >= 6) continue;
                String id = "l:" + n;
                m.node(id, shorten(l.expected, 60), "leccion", (l.situation == null ? "" : "Cuando: " + l.situation + "\n")
                        + (l.did == null ? "" : "Hice: " + l.did + "\n") + "Aprendí: " + l.expected + (l.times > 1 ? "\n(" + l.times + " veces)" : ""), 0.3 + 0.1 * Math.min(5, l.times));
                m.edge("yo", id, "aprendió");
            }
        }
        // Temas: las etiquetas reales que más se repiten en sus recuerdos.
        Map<String, Integer> tagCount = new HashMap<>();
        Map<String, String> tagLabel = new HashMap<>();
        for (Memory mem : byId.values()) {
            Set<String> unique = new HashSet<>();
            for (String tag : mem.tags) {
                String t = norm(tag);
                if (t.length() < 3 || TECH_TAG.matcher(t).matches() || !unique.add(t)) continue;
                tagCount.merge(t, 1, Integer::sum); tagLabel.putIfAbsent(t, tag.trim());
            }
        }
        List<Map.Entry<String, Integer>> topics = new ArrayList<>(tagCount.entrySet());
        topics.sort((x, y) -> y.getValue().equals(x.getValue()) ? x.getKey().compareTo(y.getKey()) : Integer.compare(y.getValue(), x.getValue()));
        Set<String> topicIds = new HashSet<>();
        for (int i = 0; i < Math.min(MAX_TOPICS, topics.size()); i++) {
            Map.Entry<String, Integer> e = topics.get(i);
            if (e.getValue() < 2) break;
            String id = "tema:" + e.getKey().replace(' ', '_');
            m.node(id, tagLabel.get(e.getKey()), "tema", e.getValue() + " registros consultados comparten la etiqueta «" + tagLabel.get(e.getKey()) + "». No confirma que todos traten del mismo tema.", Math.min(1, 0.25 + e.getValue() / 20.0));
            m.edge("yo", id, "agrupa por etiqueta", SHARED_TAG);
            topicIds.add(e.getKey());
        }
        // Recuerdos: los que sostienen creencias y los más intensos y recientes, hasta el límite.
        List<Memory> rest = new ArrayList<>(byId.values());
        rest.sort((x, y) -> y.intensity != x.intensity ? y.intensity - x.intensity : Long.compare(y.at, x.at));
        for (Memory mem : rest) {
            if (shownMemories.size() >= MAX_MEMORIES) break;
            if (shownMemories.contains(mem.id)) continue;
            boolean onTopic = false;
            for (String tag : mem.tags) if (topicIds.contains(norm(tag))) { onTopic = true; break; }
            // Las escenas de fotos entran siempre: unen lo que vio con sus esquemas.
            if (!onTopic && mem.intensity < 7 && !mem.tags.contains("escena")) continue;
            m.memory(mem); shownMemories.add(mem.id);
        }
        // Una coincidencia de nombre sólo es una pista textual; nunca identifica a la persona.
        // Nombres compartidos por varias personas no se vinculan arbitrariamente.
        Map<Pattern, String> personPatterns = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, String> p : personByName.entrySet())
            if (p.getKey().length() >= 3)
                personPatterns.put(Pattern.compile("\\b" + Pattern.quote(p.getKey()) + "\\b"), p.getValue());
        for (Integer mid : shownMemories) {
            Memory mem = byId.get(mid);
            boolean linked = false;
            Set<String> linkedTags = new HashSet<>();
            for (String tag : mem.tags) {
                String t = norm(tag);
                if (topicIds.contains(t) && linkedTags.add(t)) {
                    m.edge("tema:" + t.replace(' ', '_'), "m:" + mid, "comparte etiqueta (asociación)", SHARED_TAG);
                    linked = true;
                }
            }
            String memText = norm(mem.text);
            for (Map.Entry<Pattern, String> p : personPatterns.entrySet())
                if (p.getKey().matcher(memText).find()) {
                    m.edge(p.getValue(), "m:" + mid, "mención de nombre (sin identificar)", TEXT_MENTION); linked = true;
                }
            if (!linked && !m.hasEdgeTo("m:" + mid)) m.edge("yo", "m:" + mid, "recuerda");
        }
        JsonObject out = new JsonObject();
        out.add("nodes", m.nodes); out.add("edges", m.edges);
        JsonObject stats = new JsonObject();
        stats.addProperty("creencias", beliefs == null ? 0 : beliefs.size());
        stats.addProperty("preguntas", questionByNode.size());
        int noReferences = 0, notRepresented = 0;
        for (QuestionTrace trace : traces.values()) {
            if (trace.total() == 0) noReferences++;
            else if (trace.unrepresented() > 0) notRepresented++;
        }
        stats.addProperty("preguntas_sin_referencias", noReferences);
        stats.addProperty("preguntas_con_referencias_no_representadas", notRepresented);
        stats.addProperty("recuerdos_mostrados", shownMemories.size());
        stats.addProperty("recuerdos_consultados", byId.size());
        stats.addProperty("ventana_no_archivo_completo", true);
        int[] consultedRepeats = repeatedTexts(byId.values());
        List<Memory> displayed = new ArrayList<>();
        for (Integer id : shownMemories) displayed.add(byId.get(id));
        int[] displayedRepeats = repeatedTexts(displayed);
        stats.addProperty("grupos_texto_repetido_consultados", consultedRepeats[0]);
        stats.addProperty("registros_texto_repetido_consultados", consultedRepeats[1]);
        stats.addProperty("grupos_texto_repetido_mostrados", displayedRepeats[0]);
        stats.addProperty("registros_texto_repetido_mostrados", displayedRepeats[1]);
        out.add("stats", stats);
        return out;
    }

    private static void registerName(Map<String, String> names, Set<String> ambiguous, String name, String id) {
        if (name.isEmpty() || ambiguous.contains(name)) return;
        String previous = names.putIfAbsent(name, id);
        if (previous != null && !previous.equals(id)) {
            names.remove(name);
            ambiguous.add(name);
        }
    }

    /** Exact nonblank text equality only. Aggregate counts; no deletion, deduplication or identity change. */
    private static int[] repeatedTexts(Iterable<Memory> memories) {
        Map<String, Integer> counts = new HashMap<>();
        for (Memory memory : memories)
            if (memory != null && !memory.text.trim().isEmpty()) counts.merge(memory.text, 1, Integer::sum);
        int groups = 0, records = 0;
        for (int count : counts.values()) if (count > 1) { groups++; records += count; }
        return new int[]{groups, records};
    }

    /** Only explicit, valid local memory references; never guesses a link from similar wording. */
    private static Set<Integer> sourceIds(List<String> refs) {
        Set<Integer> out = new java.util.LinkedHashSet<>();
        if (refs != null) for (String ref : refs) {
            Matcher mm = SOURCE_MEMORY.matcher(ref == null ? "" : ref.trim());
            if (!mm.matches()) continue;
            try {
                int id = Integer.parseInt(mm.group(1));
                if (id > 0) out.add(id);
            } catch (NumberFormatException ignored) { /* invalid or out-of-range reference */ }
        }
        return out;
    }

    /** A question's recorded references are not proof that the question is true or answered. */
    private static final class QuestionTrace {
        final Set<Integer> memoryRefs;
        int localMemories, actionRefs, questionRefs, webRefs, otherRefs;
        final Set<String> questionLinks = new java.util.LinkedHashSet<>();
        final Set<String> actionLinks = new java.util.LinkedHashSet<>();

        QuestionTrace(String nodeId, List<String> raw, Map<Integer, Memory> memories,
                      Set<String> questions, Map<String, Episode> actions) {
            memoryRefs = sourceIds(raw);
            for (Integer id : memoryRefs) if (memories.containsKey(id)) localMemories++;
            Set<String> refs = new java.util.LinkedHashSet<>();
            if (raw != null) for (String source : raw)
                if (source != null && !source.trim().isEmpty()) refs.add(source.trim());
            for (String ref : refs) {
                if (!sourceIds(java.util.Collections.singletonList(ref)).isEmpty()) continue;
                if (ref.startsWith("q:")) {
                    questionRefs++;
                    if (!nodeId.equals(ref) && questions.contains(ref)) questionLinks.add(ref);
                } else if (ref.startsWith("acciones:")) {
                    actionRefs++;
                    if (actions.containsKey(ref)) actionLinks.add(ref);
                } else if (ref.startsWith("web:")) {
                    // Compact web references do not contain a reliably resolvable original URL.
                    webRefs++;
                } else otherRefs++;
            }
        }

        int total() { return memoryRefs.size() + actionRefs + questionRefs + webRefs + otherRefs; }
        int unrepresented() { return total() - localMemories - actionLinks.size() - questionLinks.size(); }

        String describe(SelfModel.Question q) {
            String origin = q.origin == null || q.origin.trim().isEmpty() ? "no registrado" : shorten(q.origin, 80);
            String base = q.text + "\n\nOrigen: " + origin + "\nFecha: " + dateLabel(q.createdAt);
            if (total() == 0) return base + "\nSin referencias registradas. No se puede deducir su origen documental.";
            return base + "\nReferencias únicas registradas: " + total()
                    + "\nRecuerdos: " + memoryRefs.size() + " (" + localMemories + " disponibles)."
                    + "\nAcciones: " + actionRefs + " (" + actionLinks.size() + " disponibles)."
                    + "\nOtras preguntas: " + questionRefs + " (" + questionLinks.size() + " disponibles)."
                    + "\nWeb: " + webRefs + " (referencias compactas, no verificadas ni navegables aquí)."
                    + "\nOtras/no reconocidas: " + otherRefs + "."
                    + "\nReferencias no representadas en este mapa: " + unrepresented()
                    + ". No se reconstruyen ni se consideran evidencia comprobada.";
        }
    }

    private static String dateLabel(long at) {
        return at <= 0 ? "no registrada" : java.time.Instant.ofEpochMilli(at).toString();
    }

    /** Fetch evidence even when its episode predates the recent-memory display window. */
    public static List<Integer> referencedMemories(List<SelfModel.Belief> beliefs,
                                                   List<SelfModel.Question> questions,
                                                   List<SelfModel.Thought> thoughts) {
        Set<Integer> ids = new java.util.LinkedHashSet<>();
        if (beliefs != null) for (SelfModel.Belief b : beliefs) {
            if (b == null || b.statement == null || b.statement.trim().isEmpty()) continue;
            ids.addAll(sourceIds(b.sources));
            ids.addAll(sourceIds(b.contradictions));
            ids.addAll(sourceIds(b.revisionSources));
        }
        if (questions != null) for (SelfModel.Question q : questions)
            if (q != null && q.text != null && !q.text.trim().isEmpty()) ids.addAll(sourceIds(q.sources));
        if (thoughts != null) for (int i = Math.max(0, thoughts.size() - 6); i < thoughts.size(); i++) {
            SelfModel.Thought t = thoughts.get(i);
            if (t != null && t.text != null && !t.text.trim().isEmpty()) ids.addAll(sourceIds(t.sources));
        }
        return new ArrayList<>(ids);
    }

    private void linkSources(String origin, List<String> refs, String kind,
                             Map<Integer, Memory> available, Set<Integer> shown) {
        for (Integer id : sourceIds(refs)) {
            Memory mem = available.get(id);
            if (mem == null) continue; // missing/deleted evidence stays missing; never reconstruct it
            memory(mem);
            shown.add(id);
            edge(origin, "m:" + id, kind, EXACT_REFERENCE);
        }
    }

    private void memory(Memory mem) {
        if (ids.contains("m:" + mem.id)) return;
        node("m:" + mem.id, shorten(mem.text, 50), "recuerdo", mem.text + (mem.tags.isEmpty() ? "" : "\nEtiquetas: " + String.join(", ", mem.tags)),
                0.2 + Math.min(0.6, mem.intensity / 15.0));
    }

    /**
     * Pone foto a los nodos: a cada persona (por su primer nombre) y a cada recuerdo de una foto.
     * Las imágenes llegan ya reducidas como data:image/jpeg;base64 (no se lee nada de fuera).
     */
    public static void attachImages(JsonObject map, Map<String, String> personByFirstName, Map<Integer, String> memoryById) {
        attachImages(map, personByFirstName, memoryById, null);
    }

    /** Igual, y además su propio retrato (la cara de su cuerpo actual) en su nodo «yo». */
    public static void attachImages(JsonObject map, Map<String, String> personByFirstName, Map<Integer, String> memoryById,
                                    String selfImage) {
        if (map == null || !map.has("nodes")) return;
        for (com.google.gson.JsonElement e : map.getAsJsonArray("nodes")) {
            JsonObject n = e.getAsJsonObject();
            String id = n.get("id").getAsString(), type = n.get("type").getAsString();
            String img = null;
            if ("yo".equals(id)) img = selfImage;
            else if ("persona".equals(type) && personByFirstName != null) img = personByFirstName.get(norm(n.get("label").getAsString()));
            else if ("recuerdo".equals(type) && memoryById != null && id.startsWith("m:")) {
                try { img = memoryById.get(Integer.parseInt(id.substring(2))); } catch (NumberFormatException ignored) { }
            }
            if (img != null && img.startsWith("data:image/")) n.addProperty("img", img);
        }
    }

    /**
     * Sus conceptos anclados y los esquemas que los unen. Un esquema es un nodo que conecta cosas de
     * mundos distintos: «frontera» une una foto de una valla con «fronteras emocionales». Los
     * recuerdos de escenas que ya están en el mapa se enlazan con los esquemas que se vieron en ellas.
     */
    public static void attachConcepts(JsonObject map, List<salve.core.schema.ConceptStore.Concept> concepts) {
        if (map == null || !map.has("nodes")) return;
        JsonArray nodes = map.getAsJsonArray("nodes"), edges = map.getAsJsonArray("edges");
        Set<String> ids = new HashSet<>();
        for (com.google.gson.JsonElement e : nodes) ids.add(e.getAsJsonObject().get("id").getAsString());
        java.util.function.BiConsumer<salve.core.schema.ImageSchemas.Schema, String> link = (schema, from) -> {
            String sid = "esq:" + schema.id();
            if (ids.add(sid)) {
                JsonObject n = new JsonObject();
                n.addProperty("id", sid); n.addProperty("label", schema.label); n.addProperty("type", "esquema");
                n.addProperty("detail", "Esquema: " + schema.gloss + ".\n" + String.join("\n", schema.infer(null, null)));
                n.addProperty("w", 0.7);
                nodes.add(n);
            }
            JsonObject e = new JsonObject();
            e.addProperty("from", from); e.addProperty("to", sid); e.addProperty("kind", "se entiende como");
            e.addProperty("provenance", "interpretacion_esquema");
            edges.add(e);
        };
        int added = 0;
        if (concepts != null) for (salve.core.schema.ConceptStore.Concept c : concepts) {
            if (added++ >= 40) break;
            String cid = "con:" + norm(c.name).replace(' ', '_');
            if (!ids.add(cid)) continue;
            StringBuilder d = new StringBuilder();
            for (salve.core.schema.SceneSchemas.Instance i : c.instances())
                d.append(d.length() == 0 ? "" : "\n").append(i.schema.label).append(": ").append(String.join("; ", i.schema.infer(i.a, i.b)));
            if (!c.words.isEmpty()) d.append("\nTambién: ").append(String.join(", ", c.words));
            JsonObject n = new JsonObject();
            n.addProperty("id", cid); n.addProperty("label", shorten(c.name, 40)); n.addProperty("type", "concepto");
            n.addProperty("detail", d.toString()); n.addProperty("w", 0.45);
            nodes.add(n);
            for (salve.core.schema.SceneSchemas.Instance i : c.instances()) link.accept(i.schema, cid);
            JsonObject mine = new JsonObject();
            mine.addProperty("from", "yo"); mine.addProperty("to", cid); mine.addProperty("kind", "entiendo");
            mine.addProperty("provenance", "interpretacion_esquema");
            edges.add(mine);
        }
        // Escenas de fotos: «Esquemas: soporte (la mesa sostiene a la taza)…» en su texto.
        List<JsonObject> scenes = new ArrayList<>();
        for (com.google.gson.JsonElement e : nodes) {
            JsonObject n = e.getAsJsonObject();
            if ("recuerdo".equals(n.get("type").getAsString()) && n.has("detail") && n.get("detail").getAsString().contains("Esquemas: ")) scenes.add(n);
        }
        for (JsonObject n : scenes) {
            String text = n.get("detail").getAsString();
            String part = text.substring(text.indexOf("Esquemas: "));
            for (salve.core.schema.ImageSchemas.Schema s : salve.core.schema.ImageSchemas.Schema.values())
                if (part.contains(s.label + " (")) link.accept(s, n.get("id").getAsString());
        }
    }

    /**
     * El cuadrado de la cara en base.png a partir de astral.json: centrado entre sus ojos y su boca,
     * con sitio para el pelo y la barbilla. Devuelve {izquierda, arriba, lado} o null si no hay datos.
     */
    public static int[] faceBox(String astralJson) {
        if (astralJson == null || astralJson.isEmpty()) return null;
        try {
            JsonObject a = com.google.gson.JsonParser.parseString(astralJson).getAsJsonObject();
            if (!a.has("eyeBox")) return null;
            com.google.gson.JsonArray eyes = a.getAsJsonArray("eyeBox");
            int ex0 = eyes.get(0).getAsInt(), ey0 = eyes.get(1).getAsInt(), ex1 = eyes.get(2).getAsInt(), ey1 = eyes.get(3).getAsInt();
            int my1 = ey1 + (ey1 - ey0) * 2;
            if (a.has("mouthBox")) my1 = a.getAsJsonArray("mouthBox").get(3).getAsInt();
            int eyeWidth = ex1 - ex0;
            if (eyeWidth <= 0 || my1 <= ey0) return null;
            int side = Math.round(eyeWidth * 1.75f);
            int cx = (ex0 + ex1) / 2, cy = Math.round((ey0 + my1) / 2f);
            return new int[]{cx - side / 2, Math.max(0, cy - side / 2), side};
        } catch (RuntimeException bad) { return null; }
    }

    /** El identificador de foto que aparece en el texto de un recuerdo visual («Foto dc6c…»), o null. */
    public static String photoId(String memoryText) {
        java.util.regex.Matcher m = PHOTO.matcher(memoryText == null ? "" : memoryText);
        return m.find() ? m.group(1) : null;
    }
    private static final Pattern PHOTO = Pattern.compile("\\b([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})\\b");

    private void node(String id, String label, String type, String detail, double weight) {
        if (!ids.add(id)) return;
        JsonObject o = new JsonObject();
        o.addProperty("id", id); o.addProperty("label", label); o.addProperty("type", type);
        o.addProperty("detail", detail); o.addProperty("w", Math.round(weight * 100) / 100.0);
        nodes.add(o);
    }

    private void edge(String from, String to, String kind) {
        edge(from, to, kind, "contexto");
    }

    private void edge(String from, String to, String kind, String provenance) {
        if (!ids.contains(from) || !ids.contains(to) || from.equals(to)) return;
        JsonObject e = new JsonObject();
        e.addProperty("from", from); e.addProperty("to", to); e.addProperty("kind", kind);
        e.addProperty("provenance", provenance);
        edges.add(e);
    }

    private boolean hasEdgeTo(String id) {
        for (int i = 0; i < edges.size(); i++) if (id.equals(edges.get(i).getAsJsonObject().get("to").getAsString())) return true;
        return false;
    }

    static String shorten(String s, int max) {
        String t = s == null ? "" : FastText.collapseSpaces(s).trim();
        return t.length() <= max ? t : t.substring(0, max - 1) + "…";
    }

    static String norm(String s) {
        return FastText.foldWords(s, REGEX_1);
    }

    /** Página autónoma (sin internet) que dibuja el mapa y deja tocar cada nodo. */
    public static String html(JsonObject data) {
        String json = data.toString().replace("</", "<\\/");
        return "<!DOCTYPE html><html lang=\"es\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1,maximum-scale=1\">"
                + "<title>Mapa de la mente de Salve</title><style>"
                + ":root{--bg:#0b1420;--panel:#132232;--ink:#dcecff;--muted:#8fa6bf;--line:#2a4058}"
                + "*{box-sizing:border-box}html,body{margin:0;height:100%;background:var(--bg);color:var(--ink);font:15px/1.4 system-ui,sans-serif}"
                + "header{padding:12px 16px 6px}h1{font-size:18px;margin:0 0 4px}#stats{color:var(--muted);font-size:13px}"
                + "#chips{display:flex;gap:6px;flex-wrap:wrap;padding:6px 16px}"
                + ".chip{border:1px solid var(--line);border-radius:14px;padding:4px 10px;font-size:13px;background:transparent;color:var(--ink)}"
                + ".chip.off{opacity:.35}.dot{display:inline-block;width:9px;height:9px;border-radius:50%;margin-right:5px}"
                + "#q{margin:4px 16px 8px;width:calc(100% - 32px);padding:8px 10px;border-radius:8px;border:1px solid var(--line);background:var(--panel);color:var(--ink)}"
                + "canvas{display:block;width:100%;touch-action:none}"
                + "#card{position:fixed;left:12px;right:12px;bottom:12px;background:var(--panel);border:1px solid var(--line);border-radius:12px;"
                + "padding:12px 14px;max-height:45%;overflow:auto;display:none;white-space:pre-wrap}#card b{display:block;margin-bottom:4px}"
                + "#card small{color:var(--muted)}#ci{display:none;float:left;width:96px;height:96px;object-fit:cover;border-radius:50%;margin:0 12px 6px 0;border:2px solid var(--line)}#x{float:right;background:none;border:none;color:var(--muted);font-size:18px}"
                + "</style></head><body><header><h1>Mapa de mi mente</h1><div id=\"stats\"></div></header>"
                + "<div id=\"chips\"></div><input id=\"q\" placeholder=\"Buscar en mi mente…\"><canvas id=\"c\"></canvas>"
                + "<div id=\"card\"><button id=\"x\" aria-label=\"Cerrar\">×</button><img id=\"ci\" alt=\"\"><b id=\"ct\"></b><small id=\"ck\"></small><div id=\"cd\"></div></div>"
                + "<script>const D=" + json + ";\n"
                + "const COL={yo:'#7fd8ff',persona:'#ffd27f',creencia:'#8be39a',creencia_dudosa:'#ff9a8b',pregunta:'#c9a2ff',pensamiento:'#9ab8ff',leccion:'#ffb3e0',tema:'#f2f28a',recuerdo:'#6f8aa6',accion:'#8ac0d9',esquema:'#ff8f5a',concepto:'#5ae0c8'};\n"
                + "const NAME={yo:'Yo',persona:'Personas',creencia:'Creencias',creencia_dudosa:'Dudas',pregunta:'Preguntas',pensamiento:'Pensamientos',leccion:'Lecciones',tema:'Temas',recuerdo:'Recuerdos',accion:'Acciones referenciadas',esquema:'Esquemas',concepto:'Conceptos'};\n"
                + "const s=D.stats||{};const pl=(n,a,b)=>n+' '+(n===1?a:b);document.getElementById('stats').textContent=pl(s.creencias||0,'creencia','creencias')+' · '+pl(s.preguntas||0,'pregunta','preguntas')+' · '+(s.recuerdos_mostrados||0)+' mostrados de '+pl(s.recuerdos_consultados||0,'recuerdo consultado','recuerdos consultados')+' (no el archivo completo)';\n"
                + "document.getElementById('stats').textContent+=' · preguntas sin referencias: '+(s.preguntas_sin_referencias||0)+' · con referencias no representadas: '+(s.preguntas_con_referencias_no_representadas||0);\n"
                + "document.getElementById('stats').textContent+=' · texto idéntico: '+(s.grupos_texto_repetido_mostrados||0)+' grupos ('+(s.registros_texto_repetido_mostrados||0)+' mostrados), '+(s.grupos_texto_repetido_consultados||0)+' grupos ('+(s.registros_texto_repetido_consultados||0)+' consultados). Se conservan todos.';\n"
                + "document.getElementById('stats').textContent+=' · verde: referencia explícita · discontinuo: asociación no verificada · los enlaces no prueban hechos.';\n"
                + "const N=D.nodes.map((n,i)=>Object.assign({x:Math.cos(i*2.4)*(60+i*6),y:Math.sin(i*2.4)*(60+i*6),vx:0,vy:0},n));const idx={};N.forEach(n=>idx[n.id]=n);\n"
                + "const E=D.edges.filter(e=>idx[e.from]&&idx[e.to]);const hide=new Set();let query='',guidedMemory=null;\n"
                + "const chips=document.getElementById('chips');Object.keys(NAME).forEach(t=>{if(!N.some(n=>n.type===t))return;const b=document.createElement('button');b.className='chip';"
                + "b.innerHTML='<span class=dot style=background:'+COL[t]+'></span>'+NAME[t];b.onclick=()=>{hide.has(t)?hide.delete(t):hide.add(t);b.classList.toggle('off')};chips.appendChild(b)});\n"
                + "document.getElementById('q').oninput=e=>{query=e.target.value.toLowerCase().normalize('NFD').replace(/[\\u0300-\\u036f]/g,'')};\n"
                + "const cv=document.getElementById('c'),cx=cv.getContext('2d');let W,H,dpr=window.devicePixelRatio||1,scale=1,ox=0,oy=0,ticks=0,touched=false;\n"
                + "function size(){dpr=window.devicePixelRatio||1;W=cv.clientWidth||document.documentElement.clientWidth||window.innerWidth;H=Math.max(200,window.innerHeight-cv.getBoundingClientRect().top);cv.style.height=H+'px';cv.width=Math.max(1,W*dpr);cv.height=H*dpr}size();addEventListener('resize',size);\n"
                // El WebView a veces carga la página antes de tener tamaño (ancho 0) y no avisa con «resize»:
                // el lienzo quedaba diminuto y estirado (una burbuja gigante en la esquina). Se vuelve a medir solo.
                + "function sized(){const w=cv.clientWidth||document.documentElement.clientWidth||window.innerWidth,h=Math.max(200,window.innerHeight-cv.getBoundingClientRect().top);"
                + "if(w>0&&(w!==W||Math.abs(h-H)>1)){size();if(!touched)ticks=0}}if(window.ResizeObserver)new ResizeObserver(sized).observe(document.body);\n"
                + "const vis=n=>!hide.has(n.type);const hit=n=>query&&(n.label+' '+n.detail).toLowerCase().normalize('NFD').replace(/[\\u0300-\\u036f]/g,'').includes(query);\n"
                + "const deg={};for(const e of E){deg[e.from]=(deg[e.from]||0)+1;deg[e.to]=(deg[e.to]||0)+1}\n"
                // Fuerzas acotadas: antes el muelle crecía con la distancia al cuadrado y un tema con muchos
                // recuerdos lo disparaba todo al infinito (NaN): solo quedaba «Yo», dibujado en la esquina.
                + "function step(){for(const a of N){if(!vis(a))continue;for(const b of N){if(a===b||!vis(b))continue;const dx=a.x-b.x,dy=a.y-b.y,d2=dx*dx+dy*dy+1,d=Math.sqrt(d2),f=Math.min(3,2600/d2);a.vx+=dx/d*f;a.vy+=dy/d*f}}"
                + "for(const e of E){const a=idx[e.from],b=idx[e.to];if(!vis(a)||!vis(b))continue;const dx=b.x-a.x,dy=b.y-a.y,d=Math.sqrt(dx*dx+dy*dy)+.01,f=Math.max(-3,Math.min(3,(d-90)*.03));"
                + "a.vx+=dx/d*f/Math.sqrt(deg[a.id]);a.vy+=dy/d*f/Math.sqrt(deg[a.id]);b.vx-=dx/d*f/Math.sqrt(deg[b.id]);b.vy-=dy/d*f/Math.sqrt(deg[b.id])}"
                + "for(const n of N){if(!isFinite(n.vx)||!isFinite(n.vy)){n.vx=n.vy=0}if(!isFinite(n.x)||!isFinite(n.y)){n.x=Math.random()*80-40;n.y=Math.random()*80-40}"
                + "if(n.id==='yo'){n.x*=.9;n.y*=.9;n.vx=n.vy=0;continue}n.vx-=n.x*.002;n.vy-=n.y*.002;n.vx*=.85;n.vy*=.85;"
                + "const v=Math.hypot(n.vx,n.vy);if(v>12){n.vx*=12/v;n.vy*=12/v}n.x+=n.vx;n.y+=n.vy}}\n"
                + "function r(n){return 5+n.w*12+(n.id==='yo'?10:0)+(n.img&&n.type==='persona'?8:0)}\n"
                + "for(const n of N)if(n.img){const im=new Image();im.src=n.img;n.im=im}\n"
                // Siempre con nombre: ella, las personas y los temas; el resto al acercarse o al buscar (antes se amontonaban).
                + "const ALWAYS={yo:1,persona:1,tema:1,esquema:1,concepto:1};\n"
                + "function draw(){cx.setTransform(dpr,0,0,dpr,0,0);cx.clearRect(0,0,W,H);cx.translate(W/2+ox,H/2+oy);cx.scale(scale,scale);"
                + "cx.lineWidth=1/scale;for(const e of E){const a=idx[e.from],b=idx[e.to];if(!vis(a)||!vis(b))continue;cx.strokeStyle=(hit(a)||hit(b))?'#ffffffaa':e.provenance==='referencia_explicita'?'#8be39a99':'#2a405899';cx.setLineDash(['etiqueta_compartida','mencion_textual_no_verificada','interpretacion_esquema'].includes(e.provenance)?[5/scale,4/scale]:[]);cx.beginPath();cx.moveTo(a.x,a.y);cx.lineTo(b.x,b.y);cx.stroke()}cx.setLineDash([]);"
                + "for(const n of N){if(!vis(n))continue;cx.globalAlpha=query&&!hit(n)?.25:1;cx.fillStyle=COL[n.type]||'#aaa';cx.beginPath();cx.arc(n.x,n.y,r(n),0,7);cx.fill();if(n.id===guidedMemory){cx.strokeStyle='#7fd8ff';cx.lineWidth=3/scale;cx.beginPath();cx.arc(n.x,n.y,r(n)+4/scale,0,7);cx.stroke()}"
                + "if(n.im&&n.im.complete&&n.im.naturalWidth){const q=r(n)-2;cx.save();cx.beginPath();cx.arc(n.x,n.y,q,0,7);cx.closePath();cx.clip();"
                + "const s2=Math.min(n.im.naturalWidth,n.im.naturalHeight);cx.drawImage(n.im,(n.im.naturalWidth-s2)/2,(n.im.naturalHeight-s2)/2,s2,s2,n.x-q,n.y-q,2*q,2*q);cx.restore()}"
                + "if(ALWAYS[n.type]||scale>1.5||hit(n)){cx.fillStyle='#dcecff';cx.font=(n.id==='yo'?14:11)/Math.max(.7,scale)+'px system-ui';cx.textAlign='center';cx.fillText(n.label.slice(0,28),n.x,n.y+r(n)+12/Math.max(.7,scale))}}cx.globalAlpha=1}\n"
                + "function fit(){let a=1e9,b=-1e9,c=1e9,d=-1e9;for(const n of N){if(!vis(n)||!isFinite(n.x)||!isFinite(n.y))continue;a=Math.min(a,n.x);b=Math.max(b,n.x);c=Math.min(c,n.y);d=Math.max(d,n.y)}"
                + "if(a>b||W<=0||H<=0)return;scale=Math.max(.3,Math.min(1.6,Math.min((W-40)/(b-a+60),(H-40)/(d-c+60))));ox=-(a+b)/2*scale;oy=-(c+d)/2*scale}\n"
                + "let failed=0;(function loop(){try{sized();step();if(!touched&&++ticks%30===0&&ticks<=300)fit();draw()}catch(err){if(++failed===1)document.getElementById('stats').textContent+=' · error al dibujar: '+err.message}requestAnimationFrame(loop)})();\n"
                + "let drag=null,last=null,pinch=0;function pt(e){const t=e.touches?e.touches[0]:e,b=cv.getBoundingClientRect();return{x:(t.clientX-b.left-W/2-ox)/scale,y:(t.clientY-b.top-H/2-oy)/scale,sx:t.clientX,sy:t.clientY}}\n"
                + "function pick(p){let best=null,bd=1e9;for(const n of N){if(!vis(n))continue;const d=Math.hypot(n.x-p.x,n.y-p.y);if(d<r(n)+10/scale&&d<bd){bd=d;best=n}}return best}\n"
                + "function down(e){touched=true;if(e.touches&&e.touches.length===2){pinch=Math.hypot(e.touches[0].clientX-e.touches[1].clientX,e.touches[0].clientY-e.touches[1].clientY);return}const p=pt(e);drag=pick(p);last=p;last.moved=false}\n"
                + "function move(e){if(e.touches&&e.touches.length===2&&pinch){const d=Math.hypot(e.touches[0].clientX-e.touches[1].clientX,e.touches[0].clientY-e.touches[1].clientY);scale=Math.max(.3,Math.min(4,scale*d/pinch));pinch=d;e.preventDefault();return}"
                + "if(!last)return;const p=pt(e);if(Math.hypot(p.sx-last.sx,p.sy-last.sy)>4)last.moved=true;if(drag){drag.x=p.x;drag.y=p.y;drag.vx=drag.vy=0}else{ox+=p.sx-last.sx;oy+=p.sy-last.sy;p.x=(p.sx-cv.getBoundingClientRect().left-W/2-ox)/scale}last=Object.assign(p,{moved:last.moved});e.preventDefault()}\n"
                + "function up(){if(last&&!last.moved&&drag)show(drag);drag=null;last=null;pinch=0}\n"
                + "cv.addEventListener('touchstart',down,{passive:false});cv.addEventListener('touchmove',move,{passive:false});cv.addEventListener('touchend',up);"
                + "cv.addEventListener('mousedown',down);addEventListener('mousemove',move);addEventListener('mouseup',up);cv.addEventListener('wheel',e=>{touched=true;scale=Math.max(.3,Math.min(4,scale*(e.deltaY<0?1.1:.9)));e.preventDefault()},{passive:false});\n"
                + "function edgeKind(e){return e.kind+(e.provenance==='referencia_explicita'?' (referencia explícita, no prueba de verdad)':e.provenance==='interpretacion_esquema'?' (interpretación)':'')}function show(n){const rel=E.filter(e=>e.from===n.id||e.to===n.id).map(e=>e.from===n.id?'→ '+edgeKind(e)+': '+idx[e.to].label:'← '+edgeKind(e)+': '+idx[e.from].label);"
                + "const ci=document.getElementById('ci');if(n.img){ci.src=n.img;ci.style.display='block'}else{ci.removeAttribute('src');ci.style.display='none'}"
                + "document.getElementById('ct').textContent=n.label;document.getElementById('ck').textContent=NAME[n.type]||n.type;"
                + "document.getElementById('cd').textContent='\\n'+n.detail+(rel.length?'\\n\\n'+rel.slice(0,12).join('\\n'):'');document.getElementById('card').style.display='block'}\n"
                + "window.salveFocusMemory=id=>{guidedMemory=null;const n=idx['m:'+id];if(!n)return false;guidedMemory=n.id;hide.delete(n.type);touched=true;ox=-n.x*scale;oy=-n.y*scale;return true};\n"
                + "document.getElementById('x').onclick=()=>document.getElementById('card').style.display='none';\n"
                + "</script></body></html>";
    }
}
