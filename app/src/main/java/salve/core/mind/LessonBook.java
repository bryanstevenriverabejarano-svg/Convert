package salve.core.mind;

import com.google.gson.Gson;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * Lo que aprende de sus errores, sin reentrenar el modelo: cada vez que Bryan la corrige («no te
 * pedí eso», «otra vez lo mismo», «no me estás mostrando el dibujo») o ella misma se pilla un fallo
 * antes de hablar, guarda una lección (qué hizo → qué se esperaba). Las lecciones parecidas se
 * refuerzan en vez de duplicarse, y las relevantes entran en su contexto en cada turno.
 *
 * Datos, no órdenes de terceros: sólo las escriben las correcciones de Bryan y su autocrítica.
 *
 * <p>Además aprende QUÉ lecciones le sirven (memoria de experiencia con utilidad, como RetroAgent
 * —SimUtil-UCB— o ExpGraph, 2026). Solo una valoración explícita del turno entregado
 * afecta a la utilidad. Cambiar de tema cierra la observación sin puntuar.
 * Las lecciones se ordenan por relevancia + utilidad + un poco de exploración, y la que falla una
 * y otra vez se le presenta como estrategia que no funciona, para que cambie de enfoque.
 */
public final class LessonBook {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[^a-z0-9ñ ]");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("[\\p{Cntrl}\\p{Cf}]+");

    public static final class Lesson {
        public long at, lastAt;
        public int times = 1;
        /** «bryan» si la corrigió él; «yo» si se pilló ella antes de hablar. */
        public String source;
        public String situation, did, expected;
        /** Veces que entró en su contexto, aprobaciones y correcciones explícitas. */
        public int shown, held, failedAfter;

        /** Utilidad estimada (media de una Beta(1,1)): 0,5 sin datos. */
        public double utility() { return (held + 1.0) / (held + failedAfter + 2.0); }

        /** Sigue fallando: se ha aplicado y Bryan ha vuelto a corregirla más veces de las que sirvió. */
        public boolean notWorking() { return failedAfter >= 2 && failedAfter > held; }
    }

    static final class State { int schema = 1; List<Lesson> lessons = new ArrayList<>(); }

    public static final int MAX = 40;
    private static final Gson GSON = new Gson();
    private final SelfModelJournal.Store store;
    private final LongSupplier clock;
    private State state;
    private boolean readOnly;
    /** Lecciones que entraron en el último turno, pendientes de saber si sirvieron. */
    private long deliveredAt = -1;
    private final List<Lesson> pendingOutcome = new ArrayList<>();

    public LessonBook(SelfModelJournal.Store store, LongSupplier clock) {
        this.store = store; this.clock = clock;
        try {
            String raw = store.read();
            if(raw!=null) {
                if(raw.length()>100_000)throw new IllegalArgumentException("Registro demasiado grande");
                com.google.gson.JsonObject root=com.google.gson.JsonParser.parseString(raw).getAsJsonObject();
                com.google.gson.JsonElement schema=root.get("schema");
                if(schema==null||!schema.isJsonPrimitive()||!schema.getAsJsonPrimitive().isNumber()||!"1".equals(schema.getAsString()))throw new IllegalArgumentException("Esquema inválido");
            }
            state = raw == null ? new State() : GSON.fromJson(raw, State.class);
            if(state==null||state.schema!=1||state.lessons==null||state.lessons.size()>MAX)throw new IllegalArgumentException("Registro inválido");
            for(Lesson l:state.lessons)if(l==null||l.expected==null||l.expected.trim().isEmpty()||
                    !("bryan".equals(l.source)||"yo".equals(l.source))||l.times<=0||l.at<=0||l.lastAt<l.at||l.shown<0||l.held<0||l.failedAfter<0||
                    (long)l.held+l.failedAfter>l.shown||l.shown>1_000_000)
                throw new IllegalArgumentException("Lección inválida");
        } catch (Exception damaged) { state = new State(); readOnly=true; }
    }

    private static final Pattern CORRECTION = Pattern.compile(
            "^(no[ ,.]|no$)|\\b(no te pedi|no es eso|eso no|te equivocas|no me (estas|has)|otra vez lo mismo|ya te (lo )?dije|"
            + "no me hagas|no hagas|deja de|no entiendes|no has entendido|no era eso|te he dicho|no quiero que|"
            + "por que no me|no lo hiciste|no lo has hecho|sigues sin|me estas repitiendo|no me repitas|joder)\\b");

    /** ¿El mensaje corrige lo que ella acaba de hacer? */
    public static boolean isCorrection(String input) {
        if(input==null||input.length()>400||input.contains("?")||input.contains("¿")||
                input.matches("(?s).*[«»“”\"ʻ‘’`].*")||
                input.codePoints().anyMatch(c->Character.isISOControl(c)||Character.getType(c)==Character.FORMAT))return false;
        String t = normalize(input);
        return !t.isEmpty() && t.length() <= 400 && CORRECTION.matcher(t).find();
    }

    /** Guarda (o refuerza) una lección. @return la lección guardada */
    public synchronized Lesson learn(String source, String situation, String did, String expected) {
        if(readOnly||!("bryan".equals(source)||"yo".equals(source)))return null;
        String e = bounded(expected, 200);
        if (e.isEmpty()) return null;
        long now = clock.getAsLong();
        if(now<=0)return null;
        for(Lesson l:state.lessons)if(now<l.lastAt)return null;
        for (Lesson l : state.lessons) {
            if (similar(l.expected, e) && (l.situation == null || situation == null || similar(l.situation, situation) || similar(l.expected, e))) {
                if(l.times==Integer.MAX_VALUE)return null;
                long last=l.lastAt;String previousDid=l.did;
                l.times++; l.lastAt = now;
                if (did != null && !did.isEmpty()) l.did = bounded(did, 160);
                if(!save()){l.times--;l.lastAt=last;l.did=previousDid;return null;}
                return l;
            }
        }
        List<Lesson> before=new ArrayList<>(state.lessons);
        Lesson l = new Lesson();
        l.at = l.lastAt = now; l.source = source; l.situation = bounded(situation, 140);
        l.did = bounded(did, 160); l.expected = e;
        state.lessons.add(l);
        if (state.lessons.size() > MAX) {
            // Olvida la menos reforzada y más antigua.
            state.lessons.sort((a, b) -> a.times != b.times ? Integer.compare(a.times, b.times) : Long.compare(a.lastAt, b.lastAt));
            state.lessons.remove(0);
        }
        if(!save()){state.lessons=before;return null;}
        return state.lessons.contains(l)?l:null;
    }

    /**
     * Las lecciones que más aplican a este mensaje. Solo cuentan las que comparten alguna palabra
     * con él (antes, una lección muy reforzada entraba aunque no tuviera nada que ver); entre ellas
     * se ordenan por relevancia, refuerzo, utilidad comprobada y una pequeña exploración (UCB) para
     * que una lección nueva también tenga ocasión de demostrar si sirve.
     */
    public synchronized List<Lesson> relevant(String input, int max) {
        Set<String> said = words(input);
        int totalShown = 0;
        for (Lesson l : state.lessons) totalShown += l.shown;
        final int n = totalShown;
        List<Lesson> scored = new ArrayList<>();
        for (Lesson l : state.lessons) if (overlap(l, said) > 0) scored.add(l);
        scored.sort((a, b) -> Double.compare(score(b, said, n), score(a, said, n)));
        return scored.size() <= max ? scored : new ArrayList<>(scored.subList(0, Math.max(0, max)));
    }

    /**
     * Cierra el aprendizaje del turno anterior: ¿sirvieron las lecciones que se le dieron? Llamar al
     * llegar el siguiente mensaje de Bryan, antes de {@link #learn}.
     */
    public synchronized void delivered(boolean eligible) {
        if (!eligible) pendingOutcome.clear();
        deliveredAt = eligible && !pendingOutcome.isEmpty() ? clock.getAsLong() : -1;
    }

    public synchronized void observeFeedback(SkillLab.Feedback feedback) {
        long now=clock.getAsLong();
        long elapsed = now>=deliveredAt && deliveredAt>=0 ? now-deliveredAt : -1;
        if (deliveredAt < 0 || elapsed < 0 || elapsed > SkillLab.PENDING_MS
                || feedback == null || feedback == SkillLab.Feedback.NONE) {
            delivered(false);
            return;
        }
        observeOutcome(feedback == SkillLab.Feedback.CORRECTION);
    }

    /** Exclusivamente para un resultado binario ya comprobado. */
    public synchronized void observeOutcome(boolean correctedAgain) {
        deliveredAt = -1;
        if (pendingOutcome.isEmpty()) return;
        List<Lesson> changed=new ArrayList<>();
        for (Lesson l : pendingOutcome) {
            if (!state.lessons.contains(l) || (long)l.held+l.failedAfter>=l.shown) continue;
            if (correctedAgain) l.failedAfter++; else l.held++;
            changed.add(l);
        }
        pendingOutcome.clear();
        if(!changed.isEmpty()&&!save()) for(Lesson l:changed) {
            if(correctedAgain)l.failedAfter--;else l.held--;
        }
    }

    public synchronized int size() { return state.lessons.size(); }

    /** Bloque para su contexto; vacío si no hay ninguna que aplicar. */
    public String render(String input, int max) {
        List<Lesson> list;
        synchronized (this) {
            deliveredAt = -1;
            list = relevant(input, max);
            pendingOutcome.clear();
            for(Lesson l:list)if(l.shown>=1_000_000)return "";
            for (Lesson l : list) { l.shown++; pendingOutcome.add(l); }
            if (!list.isEmpty()&&!save()) {
                for(Lesson l:list)l.shown--;
                pendingOutcome.clear();return "";
            }
        }
        if (list.isEmpty()) return "";
        StringBuilder b = new StringBuilder(" | LECCIONES_APRENDIDAS (de mis errores; aplícalas): ");
        for (Lesson l : list) {
            b.append("• ").append(l.expected);
            if (l.did != null && !l.did.isEmpty()) b.append(" (antes hice: «").append(l.did).append("»)");
            if (l.times > 1) b.append(" ×").append(l.times);
            if (l.notWorking()) b.append(" [lo que hiciste hasta ahora con esta lección NO funcionó ")
                    .append(l.failedAfter).append(" veces: cambia de estrategia, no repitas el mismo enfoque]");
            b.append(' ');
        }
        return b.toString().trim();
    }

    private static int overlap(Lesson l, Set<String> said) {
        Set<String> lw = words((l.situation == null ? "" : l.situation) + " " + l.expected);
        int common = 0;
        for (String w : said) if (lw.contains(w)) common++;
        return common;
    }

    /** Relevancia + refuerzo + origen + utilidad comprobada + exploración (UCB1 con peso pequeño). */
    static double score(Lesson l, Set<String> said, int totalShown) {
        double explore = 0.3 * Math.sqrt(Math.log(totalShown + 2.0) / (l.shown + 1.0));
        return overlap(l, said) + Math.min(3, l.times) * 0.5 + ("bryan".equals(l.source) ? 0.5 : 0)
                + 1.5 * l.utility() + explore;
    }

    static boolean similar(String a, String b) {
        Set<String> wa = words(a), wb = words(b);
        if (wa.isEmpty() || wb.isEmpty()) return false;
        int common = 0;
        for (String w : wa) if (wb.contains(w)) common++;
        return common * 2 >= Math.min(wa.size(), wb.size());
    }

    private static final Set<String> STOP = new HashSet<>(java.util.Arrays.asList(
            "que", "con", "los", "las", "una", "uno", "para", "por", "como", "pero", "esto", "eso", "esta", "este", "salve",
            "bryan", "cuando", "antes", "hice", "porque", "sobre", "desde", "muy", "mas"));

    static Set<String> words(String text) {
        Set<String> out = new HashSet<>();
        for (String w : normalize(text).split(" ")) if (w.length() >= 4 && !STOP.contains(w)) out.add(w);
        return out;
    }

    /** Solo copias literales completas de filas revocadas. Nunca se borra por una coincidencia temática. */
    static boolean containsRevoked(java.util.Collection<String> originals, String... fields) {
        for (String raw : originals) {
            if (raw == null || raw.trim().isEmpty()) continue;
            String value = raw.trim();
            for (String field : fields) if (field != null && (value.equals(field.trim())
                    || field.contains("«" + value + "»") || value.length() >= 12 && field.contains(value))) return true;
        }
        return false;
    }

    public synchronized boolean forgetCopies(java.util.Collection<String> originals) {
        if(readOnly||originals==null)return false;
        List<Lesson> before = new ArrayList<>(state.lessons);
        if (!state.lessons.removeIf(l -> containsRevoked(originals, l.expected, l.did, l.situation))) return true;
        try { store.write(GSON.toJson(state)); pendingOutcome.retainAll(state.lessons); return true; }
        catch (Exception failed) { state.lessons = before; return false; }
    }

    private boolean save() {
        if(readOnly)return false;
        try { store.write(GSON.toJson(state));return true; } catch (Exception ignored) {return false;}
    }

    static String normalize(String value) {
        return FastText.foldWords(value, REGEX_1);
    }

    private static String bounded(String s, int max) {
        String t = s == null ? "" : FastText.collapseSpaces(REGEX_2.matcher(s).replaceAll(" ")).trim();
        return t.length() <= max ? t : t.substring(0, max - 1) + "…";
    }

    /** Lecciones como texto (para la reflexión y el descubrimiento propio). */
    public synchronized List<Lesson> all() { return Collections.unmodifiableList(new ArrayList<>(state.lessons)); }
}
