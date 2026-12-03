package salve.core.research;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.conversation.ChatMessage;
import salve.core.text.FastText;

/** Read-only research requests and their short-lived conversational continuity. */
public final class ResearchConversation {
    // Expresiones fijas compiladas una sola vez (antes se recompilaban en cada llamada).
    private static final java.util.regex.Pattern URL_PATTERN =
            java.util.regex.Pattern.compile("https?://[^\\s<>]+", Pattern.CASE_INSENSITIVE);

    public enum Kind { SEARCH, REPLAY, CLARIFY, NONE }
    public static final class Route {
        public final Kind kind;
        public final String question, text;
        private Route(Kind kind, String question, String text) {
            this.kind = kind; this.question = question; this.text = text;
        }
    }
    private static final Pattern REQUEST = Pattern.compile(
            "^(?:(?:salve[, ]+|por favor[, ]+|oye[, ]+|ahora[, ]+))*"
            + "(?:(?:puedes|podrias|quiero que|necesito que|te pido que)\\s+)?"
            + "(?:busca(?:r|s|me|lo|lo de nuevo|s otra vez)?|busques|investiga(?:r|s)?|investigues|"
            + "(?:haz|hacer|hagas|realiza|realizar|realices)\\s+(?:(?:una|la)\\s+)?busqueda)\\b\\s*(.*)$");
    private static final Pattern CONFIRM = Pattern.compile(
            "^(?:si(?:[, ]+(?:por favor|adelante|hazlo|busca(?:lo)?))?|te lo confirmo|confirmo|"
            + "adelante|hazlo|me parece bien|vale|de acuerdo|tienes mi permiso|te autorizo)$");
    private static final Pattern RETRY = Pattern.compile(
            "^(?:intentalo (?:de nuevo|otra vez)|vuelve a (?:buscar|intentarlo)|busca(?:lo)? (?:de nuevo|otra vez))$");
    private String lastQuestion = "";
    private String lastResult = "";
    private boolean adjacent;

    /** Input is already in history. Only an explicit request can start a network read. */
    public synchronized Route route(String input, List<ChatMessage> history) {
        String normalized = normalize(input);
        if (adjacent && !lastQuestion.isEmpty() && RETRY.matcher(normalized).matches()) {
            return new Route(Kind.SEARCH, lastQuestion, "");
        }
        if (adjacent && CONFIRM.matcher(normalized).matches() && !lastResult.isEmpty()) {
            return new Route(Kind.REPLAY, lastQuestion, lastResult);
        }
        boolean followUp = normalized.matches("^(?:y |por que|que significa eso|explica|amplia|resume|"
                + "cuales son las fuentes|de donde|segun esas fuentes).*");
        String topic = requestTopic(input);
        if (topic == null) topic = currentInfoTopic(input);
        if (topic == null) {
            adjacent = adjacent && followUp;
            return new Route(Kind.NONE, "", "");
        }
        String question = resolveName(topic);
        if (isReference(question)) {
            question = adjacent && !lastQuestion.isEmpty() ? lastQuestion : previousUserTopic(history, input);
        }
        adjacent = false;
        if (question.isEmpty() || isReference(question)) {
            return new Route(Kind.CLARIFY, "", "¿Qué tema quieres que busque?");
        }
        return new Route(Kind.SEARCH, question, "");
    }

    public synchronized void complete(String question, String result) {
        lastQuestion = limit(question, 2048);
        lastResult = limit(result, 6000);
        adjacent = true;
    }

    /** The last tool result survives eviction of a long assistant turn from the transcript. */
    public synchronized String context() {
        return adjacent && !lastResult.isEmpty()
                ? "ÚLTIMA BÚSQUEDA FINALIZADA: " + lastQuestion + "\n" + lastResult : "";
    }

    public synchronized void clear() {
        lastQuestion = ""; lastResult = ""; adjacent = false;
    }

    public static String requestTopic(String input) {
        String text = normalize(input);
        // Negation and discussion of someone else's request never authorize a read.
        Matcher request = REQUEST.matcher(text);
        String topic;
        if (request.matches()) topic = request.group(1);
        else return null;
        topic = topic.replaceFirst("^(?:en (?:internet|la web|wikipedia)|por internet)\\s*", "")
                .replaceFirst("^(?:sobre|acerca de)\\s+", "")
                .replaceFirst("\\s+(?:en internet|en la web|por favor)$", "").trim();
        // URLs have case-sensitive paths; do not send the normalized spelling to the reader.
        Matcher url = URL_PATTERN.matcher(input);
        if (url.find()) {
            String originalUrl = url.group().replaceFirst("[.,;!?]+$", "");
            // Preserve the actual objectives alongside links; a URL alone loses "compare age/studies".
            if (normalize(originalUrl).equals(topic)) return limit(originalUrl, 2048);
            return limit(input.trim(), 2048);
        }
        return limit(topic, 2048);
    }

    private static final Pattern CURRENT = Pattern.compile(
            "^(?:salve,? )?(?:sabes |me dices |dime )?(?:que|como) (?:tiempo|clima) (?:hace|va a hacer|hara|tenemos)\\b(.*)$"
            + "|^(?:salve,? )?(?:va a llover|llueve|llovera|nieva|nevara)\\b(.*)$"
            + "|^(?:salve,? )?(?:que|cuales son las) (?:noticias|ultimas noticias)\\b(.*)$");

    /**
     * Lo que solo se sabe mirando ahora (el tiempo de hoy, las noticias): sin buscar, el modelo lo
     * inventaría. Es una lectura pública, como «busca…», y se hace sin preguntar.
     */
    /**
     * Hechos que cambian con el tiempo y que un modelo local inventaría sin fuente: quién ocupa hoy un
     * cargo, precios y cotizaciones, resultados, fechas de eventos, horarios, últimas versiones.
     * Saber cuándo no sabe: en vez de contestar de memoria, lo mira (lectura pública, como el tiempo).
     */
    private static final Pattern CHANGING_FACT = Pattern.compile(
            "^(?:salve,? )?(?:sabes |me dices |dime )?(?:"
            + "quien es (?:el|la) (?:actual |nuev[oa] )?(?:presidente|presidenta|primer ministro|primera ministra|alcalde|alcaldesa|rey|reina|papa"
            + "|ceo|director|directora|ministro|ministra|lehendakari|entrenador|entrenadora|seleccionador)\\b"
            + "|quien (?:gano|ha ganado|va ganando|quedo primero)\\b"
            + "|como (?:quedo|ha quedado|va) (?:el|la) (?:partido|carrera|final|liga|eleccion|elecciones|clasificacion)\\b"
            + "|(?:cual es el |que )?precio (?:de|del|de la|actual)\\b|a cuanto esta (?:el|la)\\b|cuanto (?:cuesta|vale) (?:el|la|un|una|ahora)\\b"
            + "|cotizacion (?:de|del)\\b|como esta (?:el bitcoin|la bolsa|el euribor|el ibex)\\b"
            + "|cuando (?:es|sale|se estrena|empieza|termina|abre|cierra|juega) (?:el|la|los|las)\\b"
            + "|(?:cual es )?(?:la |el )?(?:ultima|ultimo) (?:version|modelo|actualizacion) de\\b"
            + "|(?:esta|estan) abiert[oa]s? (?:el|la|los|las|hoy)\\b|(?:cual es el )?horario de\\b"
            + ").*$");

    public static String currentInfoTopic(String input) {
        String normalized = normalize(input);
        // Lo personal («¿cuándo es el cumpleaños de mi madre?») está en su memoria, no en internet.
        if (CHANGING_FACT.matcher(normalized).matches() && !normalized.matches(".*\\b(?:mi|mis|tu|tus|nuestro|nuestra|nuestros|nuestras|conmigo|contigo)\\b.*")) {
            String topic = normalized.replaceFirst("^salve,? ", "").replaceFirst("^(?:sabes |me dices |dime )", "").trim();
            return topic.length() < 8 ? null : limit(topic, 200);
        }
        Matcher m = CURRENT.matcher(normalized);
        if (!m.matches()) return null;
        String t = normalize(input).replaceFirst("^salve,? ", "").replaceFirst("^(?:sabes |me dices |dime )", "");
        if (t.matches("^(?:que|cuales son las) (?:noticias|ultimas noticias).*")) return limit(t.replaceFirst("^(?:que|cuales son las) ", ""), 200);
        String where = (m.group(1) != null ? m.group(1) : m.group(2) != null ? m.group(2) : "").trim()
                .replaceFirst("^(?:hoy|manana|ahora|esta semana)\\s*", "").replaceFirst("^(?:en|por)\\s+", "").trim();
        String when = t.matches(".*\\bmanana\\b.*") ? "mañana" : t.matches(".*\\besta semana\\b.*") ? "esta semana" : "hoy";
        where = FastText.collapseSpaces(where.replaceAll("\\b(?:hoy|manana|ahora|esta semana)\\b", "")).trim();
        return limit("tiempo " + when + (where.isEmpty() ? " Vitoria-Gasteiz" : " " + where), 200);
    }

    private static final Pattern FILLERS = Pattern.compile(
            "(?iu)^(?:busca(?:r|me|lo)?|investiga|dime|quiero saber)\\s+|\\b(?:porfa(?:vor)?|por favor|plis|please|ect|etc|gracias)\\b\\.?"
            + "|\\b(?:info|infor?macion|informaci[oó]n|datos|cosas)\\s+(?:sobre|de|acerca de)\\s+|^(?:sobre|acerca de)\\s+");

    /** Lo que sobra en un buscador: «busca info sobre la catedral porfa ect» → «la catedral». */
    public static String stripFillers(String query) {
        if (query == null) return "";
        String q = query.trim(), before;
        do { before = q; q = FastText.collapseSpaces(FILLERS.matcher(q).replaceAll(" ")).trim(); } while (!q.equals(before));
        return q.replaceFirst("^[,.;:]+\\s*", "").replaceFirst("\\s*[,.;:]+$", "").trim();
    }

    public static String lookupQuery(String question) {
        if (question.contains("://")) return limit(question, 2048);
        String query = resolveName(stripFillers(salve.core.web.SearchEngine.cleanQuery(question))).replaceFirst("^(?:que (?:es|significa)|quien es|(?:el )?significado de)\\s+", "")
                .replaceFirst("^(?:el |la )?(?:nombre|palabra|termino)\\s+", "");
        return limit(query.trim(), 256);
    }

    private static String resolveName(String text) {
        return text.replaceAll("\\b(?:tu|su) nombre(?:\\s+salve)?\\b", "Salve");
    }

    private static boolean isReference(String text) {
        return text.isEmpty() || text.matches("(?:eso|esto|lo|lo anterior|sobre eso|lo que te (?:dije|pedi)|"
                + "lo que acabamos de hablar)");
    }

    private static String previousUserTopic(List<ChatMessage> history, String current) {
        if (history == null) return "";
        boolean skippedCurrent = false;
        for (int i = history.size() - 1; i >= 0; i--) {
            ChatMessage message = history.get(i);
            if (message.getRole() != ChatMessage.Role.USER) continue;
            if (!skippedCurrent && message.getContent().equals(current)) { skippedCurrent = true; continue; }
            String previous = normalize(message.getContent());
            if (CONFIRM.matcher(previous).matches()) continue;
            String topic = requestTopic(previous);
            // Resolve only the nearest meaningful user topic, never an assistant suggestion.
            if (topic != null && !isReference(topic)) return resolveName(topic);
            if (previous.matches("^(?:que|como|cual|quien|por que)\\b.*")) return resolveName(previous);
            return "";
        }
        return "";
    }

    private static String normalize(String text) {
        return FastText.collapseSpaces(FastText.stripMarks(Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFD)).toLowerCase(Locale.ROOT)
                .replaceAll("[¿?¡!]", " ").replaceFirst("[.,;]+$", "")).trim();
    }

    private static String limit(String text, int max) {
        if (text == null) return "";
        return text.substring(0, Math.min(text.length(), max));
    }
}
