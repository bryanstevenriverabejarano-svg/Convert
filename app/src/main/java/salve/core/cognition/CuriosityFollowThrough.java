package salve.core.cognition;

import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.regex.Pattern;
import salve.core.conversation.ChatMessage;
import salve.core.text.FastText;

/** A public research choice is distinct from a greeting, a suggestion or a completed search. */
public final class CuriosityFollowThrough {
    public static final String TOOL = "curiosity.research";
    public static final String DESCRIPTION = "{question:string}: si eliges investigar ahora una pregunta publica de tu propio interes, ejecuta una busqueda real y conserva su fuente. Puedes decidir no hacerlo. No inventes resultados.";
    private static final long WINDOW_MS = 10 * 60 * 1000L;
    private static final Pattern WORDS = Pattern.compile("[^a-z0-9 ]+");
    private static final Pattern EXECUTE = Pattern.compile("^(?:adelante|dale|hazlo|continua|puedes continuar|sigue|investiga)(?: (?:esa es tu eleccion|como prefieras|como quieras|puedes continuar como prefieras|con tu investigacion|con lo que elegiste|por tu cuenta|lo que quieras|lo que prefieras|lo que tu quieras|lo que tu prefieras|a tu manera))*$");
    private static final Pattern FREE_CHOICE = Pattern.compile("^(?:investiga|explora) (?:lo que (?:tu )?(?:quieras|prefieras|te interese)|una pregunta de tu eleccion)(?: ahora)?$");
    private static final Pattern RESEARCH = Pattern.compile("\\b(?:investig\\w*|busc\\w*|explor\\w*|consult\\w*|etimolog\\w*|fuentes|internet|web)\\b");
    private static final Pattern OWN = Pattern.compile("\\b(?:me gustaria|me interesa|me intriga|elegiria|elijo|prefiero|optaria|escogeria|investigaria|quisiera|me parece interesante|podria investigar|podria buscar|considero interesante|la linea de investigacion mas rica|la opcion mas interesante|mi eleccion es)\\b");
    private CuriosityFollowThrough() { }

    public static boolean explicitChoice(String input) {
        return FREE_CHOICE.matcher(normalize(input)).matches();
    }

    public static boolean offered(String input, List<ChatMessage> history, long now) {
        String request = normalize(input);
        if (explicitChoice(input)) return true;
        if (!EXECUTE.matcher(request).matches() || history == null) return false;
        for (int i = history.size() - 1; i >= 0; i--) {
            ChatMessage m = history.get(i);
            if (m == null) return false;
            if (i == history.size() - 1 && m.getRole() == ChatMessage.Role.USER
                    && request.equals(normalize(m.getContent()))) continue;
            if (m.getRole() != ChatMessage.Role.ASSISTANT || m.getTimestamp() > now
                    || now - m.getTimestamp() > WINDOW_MS) return false;
            String previous = normalize(m.getContent());
            // Do not turn a refusal, a quoted search receipt or a generic offer into consent.
            if (previous.contains("no puedo buscar") || previous.contains("no voy a investigar")
                    || previous.matches("(?s).*\\bbusqueda web (?:complete|partial|empty|error|cancelled|budget exhausted)\\b.*") || previous.contains("he investigado")) return false;
            return RESEARCH.matcher(previous).find() && OWN.matcher(previous).find();
        }
        return false;
    }

    public static Map<String, CognitiveTurn.Tool> prioritize(Map<String, CognitiveTurn.Tool> tools) {
        if (tools == null || !tools.containsKey(TOOL)) return tools;
        Map<String, CognitiveTurn.Tool> first = new LinkedHashMap<>();
        first.put(TOOL, tools.get(TOOL));
        first.putAll(tools);
        return first;
    }

    /** Keep model-selected words; never append personal history, a name or an external instruction. */
    public static String question(String raw) {
        String q = raw == null ? "" : raw.trim();
        if (q.length() < 12 || q.length() > 160 || q.contains("://") || q.contains("@")
                || q.matches("(?s).*[\\p{Cntrl}].*") || normalize(q).split(" ").length < 3) return "";
        if (normalize(q).matches("(?s).*\\b(?:mi|mis|tu|tus|nuestro|nuestra|nuestras|nuestros|recuerdos|contrasena|credenciales|token|documento privado)\\b.*")) return "";
        return q;
    }
    private static String normalize(String s) { return FastText.foldWords(s == null ? "" : s, WORDS); }
}
