package salve.core.conversation;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * Fallos del borrador que se ven comparándolo con lo que Bryan preguntó (salen de su examen): no dice
 * su nombre cuando le pregunta «¿sabes quién soy?», contesta a una pregunta sobre ella sin hablar de
 * sí misma, o solo anuncia lo que va a hacer («Analizaré cada uno por separado») sin hacerlo.
 * Deterministas; se juntan con los demás fallos en una sola reescritura.
 */
public final class TurnChecks {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[¿?¡!,;«»()\"]");

    private TurnChecks() { }

    private static final Pattern WHO_AM_I = Pattern.compile(
            "\\b(sabes|recuerdas|conoces) (quien|a quien) (soy|te habla)|\\bquien soy( yo)?\\b|\\bme conoces\\b|\\bsabes como me llamo\\b");
    private static final Pattern ABOUT_HER = Pattern.compile(
            "\\b(tienes|eres|estas|te gustan?|te interesan?|te apasiona|sientes|piensas tu|has hecho|tu proposito|tus intereses|tu identidad|"
            + "sabes hacer|te formas)\\b");
    private static final Pattern NOT_ABOUT_HER = Pattern.compile(
            "\\b(tienes (que|razon)|estas segur|puedes|podrias|ayudame|busca|dibuja|explicame|ensename|cuentame un|escribeme)\\b");
    static final Pattern FIRST_PERSON = Pattern.compile(
            "\\b(soy|me|mi|mis|yo|estoy|tengo|siento|aprendo|recuerdo|dibujo|pienso|quiero|puedo|se hacer|conmigo|he|creo|disfruto|"
            + "intento|busco|noto|leo|juego|sueno|mio|mia)\\b");
    private static final Pattern CAUSAL_QUESTION = Pattern.compile(
            "(^|\\b)(por que|porque|a que se debe|cual es la razon|cual es el motivo)\\b");
    private static final Pattern CAUSAL_ANSWER = Pattern.compile(
            "\\b(porque|ya que|debido a|se debe a|por eso|puesto que|gracias a|la razon|el motivo|"
            + "lo que hace que|esto ocurre|me diferencia|me distingue|me distingo|por mi|por mis)\\b");
    private static final Pattern COMPARE_QUESTION = Pattern.compile(
            "\\b(compara|comparame|comparacion|diferencia entre|que es mejor entre|frente a|versus)\\b");
    private static final Pattern COMPARE_ANSWER = Pattern.compile(
            "\\b(mientras|en cambio|a diferencia|ambos|pero|distinto|diferente|comparado|"
            + "por otro lado|en comun|por el contrario|frente a)\\b");

    private static final Pattern PROMISE = Pattern.compile(
            "\\b(voy a|vamos a|te cuento (?:el|la|un|una|ese|esa)|te leo (?:el|la|ese|esa)|analizare|explicare|te explicare|te contare|contare|revisare|descompondre|desglosare|hare|preparare|buscare|"
            + "te dire|empezare|vere|examinare|comentare|abordare|dame un momento|enseguida te|a continuacion te)\\b");

    /**
     * La corrección para el modelo, o null si el borrador está bien.
     * @param creator si quien habla es Bryan (solo entonces se le pide decir «Bryan»)
     */
    private static boolean reflection(String q) {
        return q.matches(".*\\b(tus (propias )?(limitaciones|errores|fallos)|te equivocaste|sobre ti misma|tu desempeno|que has descubierto de ti)\\b.*");
    }

    /** Short task-specific constraints. No added history, model calls or tool privileges. */
    public static String guidance(String input) {
        String q = normalize(input);
        StringBuilder rules = new StringBuilder();
        if (reflection(q) || q.contains("mis ideas") || q.contains("tu desarrollo"))
            rules.append(" Habla como Salve. Cita un turno concreto y quién lo dijo. Una hipótesis del usuario no expresa necesariamente su opinión. "
                    + "Distingue lo que ocurrió del cambio propuesto y cómo comprobarlo. Si falta evidencia, dilo.");
        if (q.matches(".*\\b(inventa|disena|propone|propon|modificarias|experimento|mejorarias)\\b.*"))
            rules.append(" Considera dos mecanismos diferentes. Elige uno que cumpla las restricciones, muestra un ejemplo y una prueba de fallo. "
                    + "Distingue ficción, metas numéricas y mediciones reales. Comprueba qué pasaría si falta la fuente principal.");
        if (q.matches(".*\\b(ayer|manana|anteayer|pasado manana|miente|mentira|dice la verdad)\\b.*"))
            rules.append(" Comprueba cada alternativa contra todas las condiciones. Si varias son posibles, indícalas. Usa hoy como día cero.");
        if (q.matches(".*\\b(ensenaste|ensene|dedujiste|deduciste|desconoces|inventaste)\\b.*"))
            rules.append(" Separa lo que aportó el usuario, lo que inferiste tú y lo desconocido. Usa ejemplos con autoría comprobable.");
        return rules.toString();
    }

    public static String problem(String input, String draft, boolean creator) {
        if (draft == null || draft.trim().isEmpty() || input == null) return null;
        String in = normalize(input), d = normalize(draft);
        List<String> out = new ArrayList<>();
        if (LanguageGuard.requestsEnglish(input) && !LanguageGuard.englishReply(draft))
            out.add("responde directamente en inglés, sin anunciar el cambio en español");
        if (salve.core.mind.Interlocutor.asksAboutSelf(input)
                && !in.matches(".*\\b(ram|memoria disponible|telemetria|estado del sistema|fallo|diagnostico)\\b.*")
                && d.matches("(?s).*\\b(system_state|generating_local|low_memory|ram disponible|como salve tu|tu como salve)\\b.*"))
            out.add("relee USER_INPUT y habla de ti en primera persona con evidencia propia, sin arrastrar diagnósticos anteriores");
        if (creator && WHO_AM_I.matcher(in).find() && !d.contains("bryan"))
            out.add("te pregunta si sabes quién es: es Bryan, quien te creó; dilo con su nombre y algo concreto que sepas de él");
        boolean explainedHerCausally = CAUSAL_QUESTION.matcher(in).find()
                && CAUSAL_ANSWER.matcher(d).find() && count(FIRST_PERSON, d) >= 1;
        if (!LanguageGuard.requestsEnglish(input) && ABOUT_HER.matcher(in).find() && !NOT_ABOUT_HER.matcher(in).find()
                && in.length() < 90 && count(FIRST_PERSON, d) < 2 && !explainedHerCausally)
            out.add("te pregunta por ti: contesta hablando de ti en primera persona, con algo concreto tuyo (qué haces, qué te gusta, cómo estás y por qué)");
        if (reflection(in) && (d.contains("investiga por tu cuenta") ||
                d.matches(".*\\b(tus propias limitaciones|tu capacidad para|tus propios errores)\\b.*")))
            out.add("revisa un fallo tuyo con un ejemplo de esta conversación y conserva los roles");
        if (in.contains("mis ideas") && d.contains("si asumes"))
            out.add("localiza una afirmación real del usuario antes de cuestionarla o reconoce que te falta");
        String focusProblem = TurnFocus.problem(input, draft);
        if (focusProblem != null) out.add(focusProblem);
        if (claimsSaving(draft))
            out.add("dijiste que lo guardaste, pero en esta respuesta no has guardado nada: no lo afirmes; si Bryan quiere guardar un cuento, "
                    + "dile que te diga «guarda ese cuento»");
        if (announcesOnly(draft))
            out.add("solo anunciaste lo que ibas a hacer, sin hacerlo: hazlo ya en esta misma respuesta");
        // Ask-demand alignment, not model-supplied self-evaluation. A generic
        // greeting must not count as an explanation merely because it says "soy".
        if (CAUSAL_QUESTION.matcher(in).find() && !CAUSAL_ANSWER.matcher(d).find()
                && d.length() < 240)
            out.add("preguntó POR QUÉ: explica una causa o diferencia concreta usando lo que sabes; si no hay evidencia, reconócelo");
        if (COMPARE_QUESTION.matcher(in).find() && !COMPARE_ANSWER.matcher(d).find()
                && d.length() < 100)
            out.add("pidió COMPARAR: contrasta explícitamente las dos opciones y explica una diferencia comprobable");
        return out.isEmpty() ? null : String.join("; ", out);
    }

    private static final Pattern CLAIMS_SAVE = Pattern.compile(
            "\\b(he guardado|lo he guardado|la he guardado|ya lo guarde|ya la guarde|lo guarde|la guarde|queda guardad[oa]|ya esta guardad[oa]|"
            + "guardado en mi (repertorio|estanteria|memoria|biblioteca)|lo he anadido a mi|lo he apuntado)\\b");

    /**
     * Dice que ha guardado algo. Los guardados de verdad (cuentos, hitos, recuerdos pedidos) los
     * contesta el propio programa, nunca el modelo: si lo dice el modelo, se lo ha inventado.
     */
    public static boolean claimsSaving(String draft) {
        return draft != null && CLAIMS_SAVE.matcher(normalize(draft)).find();
    }

    /** «Analizaré cada uno por separado para ofrecerte una perspectiva clara.» y nada más. */
    public static boolean announcesOnly(String draft) {
        if (draft == null) return false;
        String d = normalize(draft);
        return d.length() < 220 && !draft.contains(":") && !draft.contains("\n") && PROMISE.matcher(d).find();
    }

    /** Las dos correcciones juntas (cualquiera puede ser null). */
    public static String join(String a, String b) {
        if (a == null || a.isEmpty()) return b;
        if (b == null || b.isEmpty()) return a;
        return a + "; " + b;
    }

    private static int count(Pattern p, String t) {
        Matcher m = p.matcher(t);
        int n = 0;
        while (m.find()) n++;
        return n;
    }

    static String normalize(String value) {
        return FastText.foldWords(value, REGEX_1);
    }
}
