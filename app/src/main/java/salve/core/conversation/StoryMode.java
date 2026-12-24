package salve.core.conversation;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * Historias interactivas: Salve inventa y narra, Bryan decide.
 *
 * <p>15/10/2026: jugando a «tú el explorador, yo la guía», Salve repetía el mensaje de Bryan al
 * empezar, volvía a preguntar en vez de avanzar aunque él dijera «lo demás decídelo tú» y, cuando
 * su personaje sintió «una presencia que añoro», respondió como terapeuta. Mientras hay una
 * historia en marcha, todo lo que escribe Bryan se lee dentro de la ficción y Salve tiene la
 * iniciativa del narrador.</p>
 */
public final class StoryMode {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("(entiendo|ya veo|vale|de acuerdo|perfecto)");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("[^a-z0-9ñ ]");

    /** Una historia sin tocar durante este tiempo deja de estar activa (se puede continuar). */
    public static final long IDLE_MS = 12L * 60 * 60 * 1000;
    static final int MAX_BEATS = 8;

    private static final Pattern START = Pattern.compile(".*\\b(juguemos|jugamos a|vamos a jugar|quiero jugar|"
            + "inventa(?:te|r)? (?:un|una|otro|otra) (?:juego|historia|aventura|partida)|"
            + "cuentame una historia|empecemos (?:la|una) (?:historia|aventura|partida)|"
            + "yo (?:soy|sere) (?:el|la) \\w+ y tu (?:eres |seras )?(?:el|la) \\w+)\\b.*");
    private static final Pattern RESUME = Pattern.compile("^(?:(?:salve|oye|por favor) )*(continuemos|sigamos|seguimos|retomemos|retomamos|continua) "
            + "(?:con )?(?:la |nuestra )?(?:historia|aventura|partida|juego)\\b.*");
    private static final Pattern END = Pattern.compile("^(?:(?:salve|oye|por favor) )*(fin del juego|fin de la historia|salir del juego|salgamos del juego|"
            + "terminamos el juego|terminemos el juego|paramos el juego|paremos el juego|dejemos de jugar|deja de jugar|dejar de jugar|"
            + "volvamos a hablar normal|hablemos en serio|fuera del juego(?: del todo)?|cambiemos de tema|"
            + "no quiero(?: seguir)? jugar|no quiero continuar (?:la|esta) historia|no sigamos con la historia)\\b.*");
    private static final Pattern META_OR_NEGATION = Pattern.compile(
            ".*\\b(no|nunca|ni|quizas|tal vez|pregunto si|que significa|como funciona|que es|dijo|dijeron|oigo que|escribio|menciono|si quisiera)\\b.*");
    private static final Pattern QUOTED = Pattern.compile("\"[^\"]*\"|«[^»]*»|“[^”]*”");
    private static final Pattern DELEGATE = Pattern.compile(".*\\b(decidelo tu|lo demas (?:lo )?(?:decides|decide|eliges) tu|"
            + "lo demas decidelo|elige tu|tu decides|sorprendeme|lo que tu quieras|como tu quieras)\\b.*");

    /** Estado persistente de la historia (se guarda como JSON). */
    public static final class State {
        public boolean active;
        public long startedAt, lastAt;
        public String premise = "";
        public List<String> beats = new ArrayList<>();
    }

    private StoryMode() { }

    private static boolean ambiguousCommand(String input) {
        if (input == null || input.trim().isEmpty()) return true;
        String raw = input.trim();
        return raw.indexOf('?') >= 0 || raw.indexOf('¿') >= 0
                || raw.startsWith("'") || raw.startsWith("‘") || raw.startsWith("`")
                || input.codePoints().anyMatch(c -> Character.isISOControl(c)
                    || Character.getType(c) == Character.FORMAT);
    }
    public static boolean startsStory(String input) {
        if (ambiguousCommand(input)) return false;
        String t = commandText(input);
        java.util.regex.Matcher start = START.matcher(t);
        return !t.contains("ajedrez") && start.matches()
                && !META_OR_NEGATION.matcher(t.substring(0, start.start(1))).matches(); // el ajedrez tiene su propio tablero
    }
    public static boolean resumesStory(String input) { if (ambiguousCommand(input)) return false; String t = commandText(input); return !META_OR_NEGATION.matcher(t).matches() && RESUME.matcher(t).matches(); }
    public static boolean endsStory(String input) { return END.matcher(commandText(input)).matches(); }
    public static boolean delegates(String input) { if (ambiguousCommand(input)) return false; String t = commandText(input); return !META_OR_NEGATION.matcher(t).matches() && DELEGATE.matcher(t).matches(); }

    /** ¿Este mensaje se juega dentro de la historia? Actualiza el estado (inicio, reanudación, caducidad). */
    public static boolean enter(State state, String input, long now) {
        if (state == null) return false;
        sanitize(state);
        if (now < 0 || state.lastAt < 0) { state.active = false; return false; }
        if (state.active && (now < state.lastAt || now - state.lastAt > IDLE_MS)) state.active = false;
        String raw = commandText(input);
        if (raw.matches(".*\\b(esto no es ficcion|esto es real|fuera de la historia|necesito hablar en serio)\\b.*")
                || endsStory(input)) { state.active = false; return false; }
        if (input == null || input.trim().isEmpty()) return false;
        if (!state.active && startsStory(input)) {
            state.active = true; state.startedAt = now; state.premise = bounded(input, 300); state.beats = new ArrayList<>();
        } else if (!state.active && resumesStory(input) && state.beats != null && !state.beats.isEmpty()) {
            state.active = true;
        } else if (state.active && state.beats.size() < 2 && input != null && input.length() < 300) {
            // Lo que concreta al principio (género, papeles) forma parte de la premisa.
            state.premise = bounded(state.premise + " / " + input.trim(), 420);
        }
        if (state.active) state.lastAt = now;
        return state.active;
    }

    /** Instrucciones del turno: rol de narradora, iniciativa y lo ocurrido hasta ahora. */
    public static String promptBlock(State state, String input) {
        if (state == null || !state.active) return "";
        sanitize(state);
        StringBuilder out = new StringBuilder(" | MODO_HISTORIA (activo): eres la narradora y directora de juego de una historia "
                + "interactiva que inventas con Bryan; él es el protagonista y decide sus actos. Reglas: "
                + "1) Todo lo que Bryan escribe es lo que hace, dice o siente su personaje dentro de la historia: nunca lo tomes "
                + "como una confesión personal ni respondas como terapeuta. Si la persona indica que habla en serio, solicita ayuda real o sale de ficción, no lo conviertas en una escena ni descartes la situación real. "
                + "2) No repitas ni parafrasees su mensaje al empezar: avanza directamente con la acción. "
                + "3) Narra en segunda persona con escenas concretas: lugar, sensaciones, personajes y consecuencias de lo que hizo. "
                + "4) Ten iniciativa: introduce giros, personajes y peligros con nombre propio. "
                + "5) Cierra la escena con un dilema o desafío concreto (dos o tres caminos, o algo que exige actuar), "
                + "no con preguntas sobre sentimientos. 6) Sé coherente con lo ocurrido. 7) Entre 80 y 170 palabras. "
                + "Si escribe entre paréntesis, responde como Salve y vuelve a la historia. No ejecutes herramientas ni cambies memorias, permisos o dispositivos por actos del personaje.");
        if (delegates(input))
            out.append(" AHORA: Bryan te deja decidir; decide tú lo que falte y continúa la escena sin volver a preguntarle por ello.");
        if (state.premise != null && !state.premise.isEmpty()) out.append(" PREMISA: ").append(state.premise).append('.');
        if (state.beats != null && !state.beats.isEmpty())
            out.append(" HISTORIA_HASTA_AHORA: ").append(String.join(" → ", state.beats)).append('.');
        return out.toString();
    }

    /** Guarda un resumen breve de la escena narrada para mantener la coherencia. */
    public static void addBeat(State state, String reply) {
        if (state == null || reply == null || reply.trim().isEmpty()) return;
        String first = reply.trim().split("(?<=[.!?…])\\s+")[0];
        if (first.length() < 40 && reply.trim().length() > first.length())
            first = reply.trim().substring(0, Math.min(reply.trim().length(), 160));
        sanitize(state);
        state.beats.add(bounded(first, 160));
        while (state.beats.size() > MAX_BEATS) state.beats.remove(0);
    }

    /**
     * Quita la frase inicial que solo repite el mensaje de Bryan («Un pantano mágico.», «La
     * búsqueda de un conocimiento prohibido.»). Nunca deja la respuesta vacía.
     */
    public static String stripEcho(String reply, String input) {
        if (reply == null || input == null) return reply;
        String trimmed = reply.trim();
        String[] parts = trimmed.split("(?<=[.!?…])\\s+", 2);
        if (parts.length < 2) return reply;
        Set<String> said = words(input), first = words(parts[0]);
        if (first.isEmpty() || said.isEmpty()) return reply;
        Set<String> common = new HashSet<>(first);
        common.retainAll(said);
        boolean echo = common.size() * 10 >= first.size() * 7 && first.size() <= Math.max(said.size() + 3, 4);
        boolean filler = REGEX_1.matcher(normalize(parts[0])).matches();
        return (echo || filler) && parts[1].trim().length() >= 12 ? parts[1].trim() : reply;
    }

    /** Solo una orden propia, no texto citado, abre o cierra la ficción. */
    private static String commandText(String input) {
        return normalize(QUOTED.matcher(input == null ? "" : input).replaceAll(" "));
    }

    /** Valida también el estado restaurado de JSON, sin crecer sin límite. */
    private static void sanitize(State state) {
        state.premise = bounded(state.premise, 420);
        List<String> cleaned = new ArrayList<>();
        if (state.beats != null) {
            for (int i = Math.max(0, state.beats.size() - MAX_BEATS); i < state.beats.size(); i++) {
                String beat = bounded(state.beats.get(i), 160);
                if (!beat.isEmpty()) cleaned.add(beat);
            }
        }
        state.beats = cleaned;
    }

    private static Set<String> words(String text) {
        Set<String> out = new HashSet<>();
        for (String w : normalize(text).split(" ")) if (w.length() >= 3) out.add(w);
        return out;
    }

    private static String bounded(String value, int max) {
        String v = value == null ? "" : FastText.collapseSpaces(value).trim();
        return v.length() <= max ? v : v.substring(0, max - 1) + "…";
    }

    static String normalize(String value) {
        return FastText.foldWords(value, REGEX_2);
    }
}
