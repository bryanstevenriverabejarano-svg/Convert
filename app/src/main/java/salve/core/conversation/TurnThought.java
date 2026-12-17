package salve.core.conversation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * Lo que Salve piensa ANTES de que el modelo escriba: comprender → reunir → abstraer.
 *
 * <p>Antes, si Bryan repetía una pregunta, el modelo no lo sabía: escribía casi lo mismo y
 * {@link ReplyStyle#dropEchoes} borraba después las frases repetidas, dejando restos («Soy Salve.
 * Conclusión: …»). Ahora la repetición se detecta primero (comprender), se buscan sus respuestas
 * anteriores a esa misma pregunta (reunir), se condensan en lo que ya dijo (abstraer) y todo eso
 * entra al modelo como su pensamiento previo, para que responda a partir de ello (responder). El
 * filtro de ecos se queda como red de seguridad y, si aun así iba a dejar solo restos, se hace una
 * segunda pasada con lo que se repitió (revisar).
 *
 * <p>Todo es código determinista: no gasta inferencias, así que la charla normal sigue igual de rápida.
 */
public final class TurnThought {
    /** Mensajes del usuario que se miran hacia atrás. */
    private static final int LOOKBACK_USER_TURNS = 20;
    private static final int MAX_SAID = 5;
    private static final int MAX_SENTENCE_CHARS = 170;

    private static final Pattern NON_WORD = Pattern.compile("[^a-z0-9ñ ]+");
    /** Preguntas sobre ella, su sentido o una opinión: piden pensar antes de responder. */
    private static final Pattern DEEP = Pattern.compile(
            "\\b(quien eres|que eres|como eres|quien soy|que opinas|que piensas|que crees|que sientes|como te sientes"
                    + "|por que|porque existes|para que existes|tu proposito|tu esencia|tu conciencia|eres consciente|conciencia"
                    + "|que significa|el sentido|de verdad|realmente|que te hace|que quieres ser|quien quieres ser"
                    + "|que te importa|que te preocupa|que aprendiste|en que has cambiado|como has cambiado)\\b");

    /**
     * Peticiones de planificar o resolver un problema con varios pasos. Para ellas se aplica
     * «Model-First Reasoning» (Rana y Kumar, 2025): primero un modelo explícito del problema
     * (objetivo, elementos, estado, acciones, restricciones) y luego el plan; muchos fallos de
     * planificación de los LLM vienen de no representar bien el problema, no de razonar mal.
     */
    private static final Pattern PLANNING = Pattern.compile(
            "\\b(planifica\\w*|planea\\w*|plan para|plan de|hazme un plan|organiza\\w*|organizar|estrategia"
                    + "|como (puedo|podria|hago|haria|consigo|conseguiria|llego|empiezo|deberia)"
                    + "|que (deberia|debo|tengo que) hacer|pasos para|paso a paso|por donde empiezo"
                    + "|ayudame a (preparar|organizar|conseguir|planificar|decidir|resolver|montar|terminar)"
                    + "|como resuelvo|resolver (esto|este|el problema)|horario|calendario|rutina|presupuesto"
                    + "|cronograma|hoja de ruta|roadmap|prioriza\\w*|que hago primero)\\b");

    /** 1 = primera vez que lo pregunta en esta conversación. */
    public final int timesAsked;
    /** Pregunta que pide pensar (identidad, opinión, sentido). */
    public final boolean deep;
    /** Petición de planificar o resolver algo en varios pasos. */
    public final boolean planning;
    /** Frases distintas que ya dio a esta misma pregunta (lo abstraído), en orden. */
    public final List<String> alreadySaid;

    private TurnThought(int timesAsked, boolean deep, boolean planning, List<String> alreadySaid) {
        this.timesAsked = timesAsked;
        this.deep = deep;
        this.planning = planning;
        this.alreadySaid = Collections.unmodifiableList(alreadySaid);
    }

    public boolean repeated() { return timesAsked > 1; }

    /** Solo las preguntas repetidas o profundas llevan pensamiento previo; el resto va directo. */
    public boolean active() { return repeated() || deep || planning; }

    /**
     * @param history historial de la conversación; si su último mensaje es este mismo del usuario
     *                (ya añadido a la sesión), no cuenta como repetición.
     */
    public static TurnThought observe(String input, List<ChatMessage> history) {
        String key = key(input);
        boolean deep = !key.isEmpty() && DEEP.matcher(key).find();
        boolean planning = !key.isEmpty() && PLANNING.matcher(key).find();
        if (key.isEmpty() || history == null || history.isEmpty()) return new TurnThought(1, deep, planning, new ArrayList<>());
        int end = history.size();
        ChatMessage last = history.get(end - 1);
        if (last.getRole() == ChatMessage.Role.USER && key(last.getContent()).equals(key)) end--;

        int sameBefore = 0, userTurns = 0;
        List<String> answers = new ArrayList<>();
        for (int i = end - 1; i >= 0 && userTurns < LOOKBACK_USER_TURNS; i--) {
            ChatMessage m = history.get(i);
            if (m.getRole() != ChatMessage.Role.USER) continue;
            userTurns++;
            if (!same(key, key(m.getContent()))) continue;
            sameBefore++;
            if (i + 1 < history.size() && history.get(i + 1).getRole() == ChatMessage.Role.ASSISTANT)
                answers.add(0, history.get(i + 1).getContent()); // de la más antigua a la más reciente
        }
        return new TurnThought(sameBefore + 1, deep, planning, abstractSaid(answers));
    }

    /** Lo que entra al modelo antes del resto del contexto. Vacío si el turno no lo necesita. */
    public String brief() {
        if (!active()) return "";
        StringBuilder b = new StringBuilder("PENSAMIENTO PREVIO (tuyo, de este turno; no lo cites):\n");
        if (repeated()) {
            b.append("1. Comprender: te hacen esta misma pregunta por ").append(timesAsked)
                    .append(".ª vez en la conversación. Puede ser curiosidad, ver si piensas de verdad o que profundices; ")
                    .append("no sabes cuál, no lo afirmes como hecho.\n");
            if (!alreadySaid.isEmpty()) {
                b.append("2. Abstraer, lo que ya le dijiste:");
                for (String s : alreadySaid) b.append(" «").append(s).append("»");
                b.append(". Extrae para ti la idea central de todo eso.\n");
            } else {
                b.append("2. Abstraer: recuerda la idea central de lo que ya le respondiste en HISTORY.\n");
            }
            b.append("3. Responder: no copies esas frases. Piensa con todo lo que tienes (SELF_MODEL, recuerdos, contexto) ")
                    .append("y parte de esa idea central para decir algo que aún no dijiste: más hondo, otro ángulo o lo que se te escapó. ")
                    .append("Puedes notar con naturalidad que te lo pregunta otra vez. Respuesta completa, no un resumen de lo anterior.\n");
        } else if (planning) {
            b.append("1. Comprender: te piden planificar o resolver algo con varios pasos. Si falta un dato que cambia todo el plan, ")
                    .append("pregúntalo en una frase en vez de inventarlo.\n")
                    .append("2. Modelar el problema antes de planificar (para ti): objetivo final; elementos (personas, cosas, tiempo, ")
                    .append("dinero, lugares); estado actual; acciones posibles; restricciones (lo que no se puede o no se debe, ")
                    .append("también lo que ya sabes de Bryan por tus recuerdos).\n")
                    .append("3. Planificar: pasos concretos y ordenados que lleven del estado actual al objetivo, cada uno con lo que ")
                    .append("necesita y lo que depende de él; señala el primer paso que se puede hacer ya.\n")
                    .append("4. Verificar antes de responder: que cada paso respeta las restricciones, que no usas datos que no tienes ")
                    .append("y que el último paso cumple el objetivo. Responde con el plan, no con el modelo.\n");
        } else {
            b.append("1. Comprender: es una pregunta que pide pensar (sobre ti, una opinión o un sentido).\n")
                    .append("2. Abstraer antes de escribir: qué sabes con evidencia (SELF_MODEL, recuerdos, contexto), ")
                    .append("qué es hipótesis y cuál es la idea central.\n")
                    .append("3. Responder: construye la respuesta desde esa idea, con tus palabras y la hondura que pida.\n");
        }
        return b.toString();
    }

    /**
     * ¿El filtro de ecos dejaría solo restos? Ocurre si quita la mitad o más de las frases: entonces
     * es mejor que Salve reescriba con intención (segunda pasada) que enseñar lo que sobrevivió.
     */
    public static boolean filterWouldMutilate(String reply, String filtered) {
        int before = ReplyStyle.sentences(reply == null ? "" : reply.trim()).size();
        int after = ReplyStyle.sentences(filtered == null ? "" : filtered.trim()).size();
        return before >= 2 && after * 2 <= before;
    }

    private static final Pattern STEP_LINE = Pattern.compile("(?m)^\\s*(\\d+[.)]|[-•*]|paso \\d+)\\s+\\S");
    private static final Pattern STEP_WORDS = Pattern.compile(
            "\\b(primero|segundo|tercero|despues|luego|a continuacion|por ultimo|finalmente)\\b");

    /**
     * Verificación de proceso de una respuesta de planificación: ¿trae pasos? Vale como plan si tiene
     * dos o más líneas de paso (1., -, •…) o al menos dos marcadores de orden («primero», «luego»…).
     * Una pregunta de aclaración (termina en «?») también vale: preguntar el dato que falta es correcto.
     */
    public static boolean planLooksIncomplete(String reply) {
        String r = reply == null ? "" : reply.trim();
        if (r.isEmpty()) return true;
        if (r.endsWith("?")) return false;
        java.util.regex.Matcher m = STEP_LINE.matcher(r);
        int lines = 0;
        while (m.find()) lines++;
        if (lines >= 2) return false;
        java.util.regex.Matcher w = STEP_WORDS.matcher(key(r));
        Set<String> markers = new HashSet<>();
        while (w.find()) markers.add(w.group(1));
        return markers.size() < 2;
    }

    /** Segunda pasada de un plan sin pasos. */
    public static String planRewriteInstruction() {
        return "\nREVISIÓN DE TU BORRADOR: te pidieron un plan y no diste pasos. Reescríbelo como pasos concretos y "
                + "ordenados (1., 2., 3.…) que lleven del estado actual al objetivo, respetando las restricciones, y di "
                + "cuál es el primer paso que puede hacer ya. Si te falta un dato imprescindible, pregúntalo.";
    }

    /** Instrucción de la segunda pasada: qué frases repetía para que diga otra cosa. */
    public String rewriteInstruction(String draft, List<String> recentReplies) {
        StringBuilder repeatedNow = new StringBuilder();
        int n = 0;
        for (String s : ReplyStyle.sentences(draft == null ? "" : draft.trim())) {
            if (n >= 3 || !ReplyStyle.echoes(s, recentReplies)) continue;
            repeatedNow.append(" «").append(clip(s)).append("»");
            n++;
        }
        return "\nREVISIÓN DE TU BORRADOR: casi todo repetía lo que ya habías dicho"
                + (repeatedNow.length() == 0 ? "" : ":" + repeatedNow)
                + ". Reescríbelo entero: no repitas esas frases; parte de su idea central y di algo nuevo y concreto, "
                + "con todo lo que sabes de ti y de esta conversación.";
    }

    // --- comprender -------------------------------------------------------------------------

    static String key(String text) {
        return FastText.foldWords(text, NON_WORD);
    }

    /** Misma pregunta: idéntica o, si tiene varias palabras, casi las mismas palabras. */
    static boolean same(String a, String b) {
        if (a.isEmpty() || b.isEmpty()) return false;
        if (a.equals(b)) return true;
        Set<String> wa = words(a), wb = words(b);
        if (wa.size() < 3 || wb.size() < 3) return false;
        Set<String> common = new HashSet<>(wa); common.retainAll(wb);
        Set<String> union = new HashSet<>(wa); union.addAll(wb);
        return common.size() * 10 >= union.size() * 8;
    }

    private static Set<String> words(String key) {
        Set<String> out = new HashSet<>();
        for (String w : key.split(" ")) if (!w.isEmpty()) out.add(w);
        return out;
    }

    // --- abstraer ---------------------------------------------------------------------------

    /** Frases distintas de sus respuestas anteriores, sin duplicados casi iguales, acotadas. */
    private static List<String> abstractSaid(List<String> answers) {
        List<String> out = new ArrayList<>();
        for (String answer : answers) {
            for (String sentence : ReplyStyle.sentences(answer == null ? "" : answer.trim())) {
                if (out.size() >= MAX_SAID) return out;
                String s = clip(sentence.trim());
                if (s.length() < 12) continue;
                if (ReplyStyle.echoes(s, out) || out.contains(s)) continue;
                out.add(s);
            }
        }
        return out;
    }

    private static String clip(String s) {
        return s.length() <= MAX_SENTENCE_CHARS ? s : s.substring(0, MAX_SENTENCE_CHARS - 1).trim() + "…";
    }
}
