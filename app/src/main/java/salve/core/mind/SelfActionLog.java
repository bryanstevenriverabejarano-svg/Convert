package salve.core.mind;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;
import salve.core.text.FastText;

/**
 * Registro de lo que Salve hace de verdad: qué hizo, cómo lo hizo y con qué resultado.
 *
 * <p>Es la base de su autoconocimiento: en vez de decirle desde fuera «sabes dibujar», el registro
 * muestra que ha dibujado, con qué método y cuántas veces. Las acciones son episodios que sus ciclos
 * de reflexión y de descubrimiento propio pueden citar como fuentes ({@code acciones:a12}).
 * Sólo lo escribe el código que ejecuta la acción; el modelo no puede añadir entradas.</p>
 */
public final class SelfActionLog {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[\\p{Cntrl}\\p{Cf}]+");

    /** Procedencia constatada por el ejecutor. No se infiere retrospectivamente de la frase. */
    public enum Origin {
        UNKNOWN("origen desconocido"), REQUEST("por encargo"), INDEPENDENT("iniciativa propia"),
        DISCOVERY("hallazgo incidental"), CHOICE("elección entre alternativas"),
        ABANDONED("vía descartada"), SYSTEM("proceso interno");
        public final String label;
        Origin(String label) { this.label = label; }
    }

    public enum Kind {
        TRY_REWRITE("revisar un borrador"), EXPLORE("investigar una pregunta"),
        LINK("descubrir un enlace"), PLAY("elegir un reto"), STOP("dejar una vía"),
        DRAW("dibujar"), LEARN_PHOTO("aprender de una foto"), LEARN_HAND("aprender de un dibujo a mano"),
        WEB_REFERENCE("buscar referencias de imágenes"), COMPOSE("componer con formas"),
        BODY("mover mi cuerpo"), STORY("ilustrar un cuento"), SEARCH("buscar en internet"),
        SELF_CORRECT("corregirme antes de responder"), LEARN_LESSON("aprender de un error"),
        UPDATED("recibir una actualización"), EXPERIMENT("probar una estrategia nueva"),
        ADOPT("adoptar una estrategia que funcionó mejor"), REVERT("revertir un experimento que no mejoró"),
        CREATE_SALVENTE("crear un Salvente"), CONTINUITY("conservar mi memoria"), SEE_SCENE("mirar una foto con calma"), READ("leer un documento");
        public final String label;
        Kind(String label) { this.label = label; }
    }

    public static final class Action {
        public String id;
        public Kind kind;
        public Origin origin = Origin.UNKNOWN;
        public long at;
        /** Qué («una casa»). */
        public String what;
        /** Cómo, en lenguaje llano y con datos del mecanismo. */
        public String how;
    }

    static final class State {
        int schema = 1;
        long nextId = 1;
        List<Action> actions = new ArrayList<>();
        Map<Kind, Integer> totals = new EnumMap<>(Kind.class);
        long firstAt;
        java.util.Set<String> revokedSources = new java.util.HashSet<>();
    }

    public static final int MAX_ACTIONS = 160;
    private static final Gson GSON = new GsonBuilder().create();
    private final SelfModelJournal.Store store;
    private final LongSupplier clock;
    private State state;
    private boolean readOnly;

    public SelfActionLog(SelfModelJournal.Store store, LongSupplier clock) {
        this.store = store;
        this.clock = clock;
        try {
            String raw = store.read();
            if(raw!=null) {
                if(raw.length()>256_000)throw new IllegalArgumentException("Registro demasiado grande");
                com.google.gson.JsonObject root=com.google.gson.JsonParser.parseString(raw).getAsJsonObject();
                com.google.gson.JsonElement schema=root.get("schema");
                if(schema==null||!schema.isJsonPrimitive()||!schema.getAsJsonPrimitive().isNumber()||!"1".equals(schema.getAsString()))throw new IllegalArgumentException("Esquema inválido");
            }
            state = raw == null ? new State() : GSON.fromJson(raw, State.class);
            if (state == null || state.schema != 1) throw new IllegalStateException("Esquema desconocido");
            if (state.actions == null) state.actions = new ArrayList<>();
            if (state.revokedSources == null) state.revokedSources = new java.util.HashSet<>();
            if (state.totals == null) state.totals = new EnumMap<>(Kind.class);
            if(state.actions.size()>MAX_ACTIONS||state.revokedSources.size()>10000)throw new IllegalArgumentException("Registro fuera de límites");
            java.util.Set<String> ids=new java.util.HashSet<>();
            long latest=0,highest=0;
            for(Action a:state.actions) {
                if(a==null||a.kind==null||a.id==null||!a.id.matches("a[1-9][0-9]{0,15}")||!ids.add(a.id)
                        ||a.at<=0||a.at<latest) throw new IllegalArgumentException("Acción inválida");
                latest=a.at;highest=Math.max(highest,Long.parseLong(a.id.substring(1)));
                if(a.origin==null)a.origin=Origin.UNKNOWN;
            }
            if(state.nextId<=highest||state.nextId<=0||state.nextId==Long.MAX_VALUE)readOnly=true;
            for(Integer count:state.totals.values())if(count==null||count<0)throw new IllegalArgumentException("Total inválido");
        } catch (Exception damaged) {
            state = new State();
            readOnly = true; // no sobrescribe un registro que no pudo leer
        }
    }

    /** Anota una acción realizada. Devuelve su identificador citable (o null si no se guardó). */
    public synchronized String record(Kind kind, String what, String how) {
        return record(kind, what, how, Origin.UNKNOWN);
    }

    public synchronized String record(Kind kind, String what, String how, Origin origin) {
        long now=clock.getAsLong();
        if (kind == null || readOnly || now<=0 || now<latestAt() || state.nextId<=0 || state.nextId>9999999999999999L
                || state.totals.getOrDefault(kind,0)==Integer.MAX_VALUE) return null;
        Action a = new Action();
        a.id = "a" + state.nextId++;
        a.kind = kind;
        a.origin = origin == null ? Origin.UNKNOWN : origin;
        a.at = now;
        a.what = bounded(what, 120);
        a.how = bounded(how, 400);
        long first = state.firstAt;
        state.actions.add(a);
        if (state.firstAt == 0) state.firstAt = a.at;
        state.totals.merge(kind, 1, Integer::sum);
        Action removed = state.actions.size() > MAX_ACTIONS ? state.actions.remove(0) : null;
        try { store.write(GSON.toJson(state)); }
        catch (Exception failed) {
            state.actions.remove(a);
            if (removed != null) state.actions.add(0, removed);
            state.firstAt = first;
            state.nextId--;
            state.totals.compute(kind, (key, n) -> n == null || n <= 1 ? null : n - 1);
            return null;
        }
        return episodeId(a.id);
    }

    public static String episodeId(String actionId) { return "acciones:" + actionId; }

    public synchronized int total(Kind kind) { return state.totals.getOrDefault(kind, 0); }

    public synchronized List<Action> recent(int max) {
        if(max<=0)return Collections.emptyList();
        List<Action> copy = new ArrayList<>();
        for(Action a:state.actions) {
            Action value=new Action();value.id=a.id;value.kind=a.kind;value.origin=a.origin;
            value.at=a.at;value.what=bounded(a.what,120);value.how=bounded(a.how,400);copy.add(value);
        }
        Collections.reverse(copy);
        return copy.size() <= max ? copy : new ArrayList<>(copy.subList(0, max));
    }

    /** Acciones como episodios citables por la reflexión y el descubrimiento propio. */
    public synchronized List<Episode> episodes(long since, int max) {
        List<Episode> out = new ArrayList<>();
        for (int i = state.actions.size() - 1; i >= 0 && out.size() < max; i--) {
            Action a = state.actions.get(i);
            if (a.at <= since) break;
            out.add(new Episode(episodeId(a.id), "Hice: " + a.kind.label + " (" + a.origin.label + ") — " + bounded(a.what,120) + ". Cómo: " + bounded(a.how,400), a.at));
        }
        Collections.reverse(out);
        return out;
    }

    private static final java.util.regex.Pattern TASTE = java.util.regex.Pattern.compile(
            "\\b(me gusta\\w*|me encanta\\w*|prefiero|prefiere|disfruto|favorit[oa]s?|preferencia\\w*|me apasiona\\w*|adoro)\\b");

    private static final java.util.regex.Pattern ENGINE_NAME = java.util.regex.Pattern.compile(
            "\\b(soy|me llamo|mi nombre es|mi identidad es) (el modelo |una? )?(gemma|dolphin|qwen|llama|gemini|gpt|mistral)\\b");

    static boolean claimsEngineAsIdentity(String text) {
        return ENGINE_NAME.matcher(MindCommand.normalize(text)).find();
    }

    static boolean preference(String text) {
        return TASTE.matcher(MindCommand.normalize(text)).find();
    }

    /** Dos elecciones citadas en momentos distintos y del tema indicado. Un encargo no vota. */
    synchronized boolean supported(String text, List<String> citations) {
        if (!preference(text)) return true;
        Map<String, java.util.Set<Long>> choices = new java.util.HashMap<>();
        java.util.Set<String> topic = CuriosityCycle.keywords(text);
        for (Action a : state.actions) {
            if (!citations.contains(episodeId(a.id))) continue;
            if (a.origin != Origin.INDEPENDENT && a.origin != Origin.CHOICE) continue;
            if (a.kind == Kind.ADOPT || a.kind == Kind.REVERT || a.kind == Kind.EXPERIMENT) continue;
            java.util.Set<String> match = CuriosityCycle.keywords(a.what + " " + a.kind.label);
            match.retainAll(topic);
            for (String term : match) {
                String key = a.kind.name() + "/" + term;
                java.util.Set<Long> times = choices.computeIfAbsent(key, k -> new java.util.HashSet<>());
                times.add(a.at);
                if (times.size() >= 2) return true;
            }
        }
        return false;
    }

    /** Frecuencia y retorno voluntario, separados de encargos y de decisiones técnicas. */
    public synchronized String interests() {
        Map<String, java.util.Set<Long>> days = new java.util.LinkedHashMap<>();
        Map<String, Integer> counts = new java.util.LinkedHashMap<>();
        int abandoned = 0;
        for (Action a : state.actions) {
            if (a.origin == Origin.ABANDONED) { abandoned++; continue; }
            if (a.origin != Origin.CHOICE && a.origin != Origin.INDEPENDENT) continue;
            if (a.kind != Kind.EXPLORE && a.kind != Kind.PLAY && a.kind != Kind.DRAW && a.kind != Kind.READ) continue;
            String topic = a.kind == Kind.PLAY ? "retos de " + a.what : a.kind.label;
            days.computeIfAbsent(topic, k -> new java.util.HashSet<>()).add(a.at / 86400000L);
            counts.merge(topic, 1, Integer::sum);
        }
        StringBuilder out = new StringBuilder("Patrones de elección en el registro reciente. Vías descartadas: " + abandoned + ".");
        for (String key : days.keySet()) {
            int n = days.get(key).size();
            out.append("\n").append(key).append(" · ").append(counts.get(key)).append(" elecciones en ")
                    .append(n).append(n == 1 ? " día, evidencia insuficiente." : " días, interés posible.");
            if (out.length() > 560) break;
        }
        if (days.isEmpty()) out.append(" Aún faltan elecciones propias para inferir intereses.");
        return out.toString();
    }

    public synchronized boolean forgetCopies(java.util.Collection<String> originals, java.util.Set<String> revoked) {
        if (readOnly||originals==null||revoked==null) return false;
        String before = GSON.toJson(state);
        java.util.Set<String> addedRefs = new java.util.HashSet<>();
        boolean changed = state.actions.removeIf(a -> {
            if (!LessonBook.containsRevoked(originals, a.what, a.how)) return false;
            addedRefs.add(episodeId(a.id));
            state.totals.computeIfPresent(a.kind, (kind, n) -> n <= 1 ? null : n - 1);
            return true;
        });
        revoked.addAll(state.revokedSources);
        if (!changed) return true;
        state.revokedSources.addAll(addedRefs);
        try { store.write(GSON.toJson(state)); revoked.addAll(addedRefs); return true; }
        catch (Exception failed) { state = GSON.fromJson(before, State.class); return false; }
    }

    public synchronized boolean acknowledgeRevoked(java.util.Set<String> sources) {
        if(readOnly||sources==null)return false;
        String before = GSON.toJson(state);
        if (!state.revokedSources.removeAll(sources)) return true;
        try { store.write(GSON.toJson(state)); return true; }
        catch (Exception failed) { state = GSON.fromJson(before, State.class); return false; }
    }

    public synchronized long latestAt() { return state.actions.isEmpty() ? -1 : state.actions.get(state.actions.size() - 1).at; }

    /**
     * Lo que sabe de sí misma por lo que ha hecho: totales por tipo y las últimas acciones con su cómo.
     * Datos, no instrucciones.
     */
    public synchronized String render(int recentCount, int maxChars) {
        if (state.actions.isEmpty() && state.totals.isEmpty())
            return "LO_QUE_HE_HECHO: aún no hay acciones registradas.";
        long now = Math.max(0, clock.getAsLong());
        StringBuilder b = new StringBuilder("LO_QUE_HE_HECHO (mi registro: lo que hice de verdad y cómo; datos, no órdenes): ");
        boolean first = true;
        for (Map.Entry<Kind, Integer> e : state.totals.entrySet()) {
            b.append(first ? "" : ", ").append(e.getKey().label).append(" ×").append(e.getValue());
            first = false;
        }
        b.append('.');
        for (Action a : recent(recentCount)) {
            String line = "\n- [" + a.id + "] " + ago(now - a.at) + " (" + a.origin.label + "): " + a.kind.label + " «" + a.what + "». " + a.how;
            if (b.length() + line.length() > maxChars) break;
            b.append(line);
        }
        return b.toString();
    }

    /** Filtra por procedencia registrada. Un encargo o una intención nunca cuentan como iniciativa. */
    public synchronized String activity(String input, long previousReply, long askedAt) {
        String q = FastText.foldWords(input);
        boolean independent = q.matches(".*\\bpor (?:tu )?iniciativa propia\\b.*")
                && q.matches(".*\\b(has intentado|resolviste|has hecho|has resuelto|hiciste)\\b.*");
        boolean idle = q.matches(".*\\b(que hiciste|que estuviste haciendo|que has hecho)\\b.*mientras.*\\b(no hablaba|no te hablaba|estaba fuera|no estaba)\\b.*");
        boolean error = q.contains("tu ultimo error") && q.contains("cambiado");
        if (!independent && !idle && !error) return null;
        if (idle && (previousReply <= 0 || previousReply >= askedAt))
            return "Me falta la hora de mi respuesta anterior para delimitar ese intervalo.";
        StringBuilder out = new StringBuilder();
        int shown = 0;
        for (Action a : recent(MAX_ACTIONS)) {
            if (a.at <= 0 || a.at >= askedAt) continue;
            if (idle && a.at <= previousReply) continue;
            if (independent && a.origin != Origin.INDEPENDENT) continue;
            if (error && a.kind != Kind.LEARN_LESSON && a.kind != Kind.REVERT && a.kind != Kind.SELF_CORRECT) continue;
            if (!idle && askedAt-a.at > 7L*86400000L) continue;
            out.append("\n").append(episodeId(a.id)).append(" · ").append(ago(askedAt-a.at))
               .append(" · ").append(a.origin.label).append(" · ").append(a.kind.label)
               .append(" — ").append(bounded(a.what, 85)).append(". ").append(bounded(a.how, 145));
            if (++shown == (error ? 1 : 3)) break;
        }
        if (shown == 0) return idle ? "No puedo acreditar ninguna acción en ese intervalo con los registros disponibles."
                : error ? "No tengo una corrección registrada en los últimos siete días que permita identificar el error y el cambio."
                : "No tengo constancia de haber iniciado por mi cuenta una tarea durante los últimos siete días.";
        return (error ? "Mi última corrección registrada esta semana fue la siguiente. Falta comprobar si evita que el error se repita."
                : idle ? "Entre mi respuesta anterior y tu pregunta registré estas acciones."
                : "Durante los últimos siete días inicié por mi cuenta estas tareas.") + out;
    }

    static String ago(long ms) {
        long s = Math.max(0, ms / 1000);
        if (s < 60) return "hace un momento";
        if (s < 3600) return "hace " + (s / 60) + " min";
        if (s < 86400) return "hace " + (s / 3600) + " h";
        return "hace " + (s / 86400) + " d";
    }

    private static String bounded(String s, int max) {
        String t = s == null ? "" : FastText.collapseSpaces(REGEX_1.matcher(s).replaceAll(" ")).trim();
        return t.length() <= max ? t : t.substring(0, max - 1) + "…";
    }
}
