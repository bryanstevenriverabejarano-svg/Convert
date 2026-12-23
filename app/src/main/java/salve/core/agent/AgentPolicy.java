package salve.core.agent;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.NetworkResourcePolicy;

/** Authority comes from the user's persisted request, never from a model or a web page. */
public final class AgentPolicy {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[.,;!?)]*$");

    public static final Set<String> TOOLS = java.util.Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "memory.lookup", "web.search", "web.read", "api.get", "browser.render", "code.python", "math.compute")));
    private static final Pattern URL = Pattern.compile("https://[^\\s<>\\[\\]{}]+", Pattern.CASE_INSENSITIVE);
    // A public query is an explicit user-supplied fragment, not arbitrary task/remembered context.
    private static final Pattern PUBLIC_QUERY = Pattern.compile("(?iu)^\\s*(?:busca|investiga|consulta) (?:en internet|en la web|publicamente|públicamente)\\s*:\\s*([^\\r\\n]+)$");
    private static final Pattern EXACT_URL = Pattern.compile("(?iu)^\\s*(?:lee|abre|consulta|investiga)\\s+(https://[^\\s<>]+)\\s*$");
    private static final Pattern PRIVATE_QUERY = Pattern.compile("(?iu)(?:\\b(?:mi|mis|nuestro|nuestra|contras[eé]ña|password|token|secreto|dni|iban)\\b|[\\w.+-]+@[\\w.-]+\\.[a-z]{2,}|\\b\\d{8,}\\b)");
    public static String publicSearchQuery(AgentRun run) {
        if (run == null || run.goal == null || run.codeAllowed || AgentArithmeticTask.parse(run.goal) != null) return null;
        String query = null;
        if (AgentCommand.publicLesson(run.goal)) query = AgentCommand.lessonTopic(run.goal);
        else {
            Matcher explicit = PUBLIC_QUERY.matcher(run.goal);
            Matcher url = EXACT_URL.matcher(run.goal);
            if (explicit.matches()) query = explicit.group(1).trim();
            else if (url.matches() && NetworkResourcePolicy.validateKnowledgeUrl(url.group(1)).allowed
                    && !url.group(1).contains("?") && !url.group(1).contains("#")) query = url.group(1);
        }
        if (query == null || query.isEmpty() || query.length() > 350 || PRIVATE_QUERY.matcher(query).find()) return null;
        return query;
    }
    private AgentPolicy() { }
    /** Null means allowed; a denial is a recoverable observation, never executed. */
    public static String denial(AgentRun run, String tool, String input) {
        if (!TOOLS.contains(tool)) return "Herramienta no registrada; no puedo crear permisos desde un plan.";
        if (input == null || input.trim().isEmpty() || input.length() > 6000) return "Argumento fuera de presupuesto.";
        String topic = run.codeAllowed ? null : AgentCommand.lessonTopic(run.goal);
        if (topic != null) {
            boolean allowed = AgentCommand.publicLesson(run.goal)
                    ? tool.equals("web.search") && run.goal.equals(input) && publicSearchQuery(run) != null
                    : tool.equals("memory.lookup") && topic.equals(input);
            return allowed ? null : "La clase solo admite la fuente solicitada.";
        }
        if (tool.equals("math.compute")) return !run.codeAllowed && run.goal.equals(input)
                && AgentArithmeticTask.parse(run.goal) != null ? null
                : "El cálculo requiere una petición aritmética explícita y exacta.";
        if (tool.equals("memory.lookup")) return run.codeAllowed
                ? "Los planes de código usan el objetivo explícito y fuentes públicas, no la memoria personal." : null;
        if (tool.equals("web.search")) {
            if (AgentArithmeticTask.parse(run.goal) != null)
                return "El cálculo aritmético se resuelve localmente, sin búsquedas públicas.";
            return run.goal.equals(input) && publicSearchQuery(run) != null ? null
                    : "Sin consulta pública explícita. Usa «busca en internet: tema público» sin datos privados; no se envía el objetivo entero.";
        }
        if (tool.equals("code.python")) return !run.codeAllowed ? "Este plan no tiene autorización para código remoto."
                : run.bridge.isEmpty() ? "Falta configurar el puente de herramientas." : null;
        if (!NetworkResourcePolicy.validateKnowledgeUrl(input).allowed) return "URL pública HTTPS no válida.";
        if (!allowedUrls(run).contains(input)) return "La URL debe proceder del objetivo o de enlaces públicos ya observados.";
        if (tool.equals("browser.render") && run.bridge.isEmpty()) return "Falta configurar el navegador externo.";
        return null;
    }
    public static Set<String> allowedUrls(AgentRun run) {
        Set<String> urls = new HashSet<>();
        Matcher matcher = URL.matcher(run.goal);
        while (matcher.find() && urls.size() < 12) urls.add(REGEX_1.matcher(matcher.group()).replaceFirst(""));
        for (AgentRun.Observation observation : run.observations) if (observation.useful() && !observation.tool.equals("memory.lookup")) {
            urls.addAll(observation.sources); urls.addAll(observation.links);
        }
        return urls;
    }
}
