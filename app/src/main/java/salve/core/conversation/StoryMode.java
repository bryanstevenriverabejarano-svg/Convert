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

    // A standalone story, poem, game/tool request or quotation is not a lasting role change.
    private static final Pattern START = Pattern.compile(
            ".*\\b(?:yo (?:soy|sere) (?:el|la) \\w+ y tu (?:eres |seras )?(?:el|la) \\w+|"
            + "(?:juguemos|jugamos|vamos a jugar|quiero jugar)(?: a)? (?:una? )?(?:fantasia|aventura|historia|rol|"
            + "exploradores?|piratas?|detectives?|personajes?|juego de rol|partida de rol)|"
            + "(?:empecemos|iniciemos|empieza|inicia|crea|creame|haz|hazme|hagamos|quiero|inventa|inventate|inventame|cuentame) (?:una? )?(?:historia interactiva|aventura interactiva|juego de rol|partida de rol)|"
            + "invent(?:a|ate|ar) (?:un|una) (?:juego|historia|aventura|partida) (?:y )?(?:juguemos|jugamos))\\b.*");
    private static final Pattern META_START = Pattern.compile(
            "^(?:oye )?(?:salve )?(?:que es|que significa|como funciona|explica|explicame|dime que es|"
            + "ayer|antes|recuerdas|te acuerdas|has dicho|dijiste|me dijiste|te dije|si digo|si dijera)\\b.*");
    private static final Pattern RESUME = Pattern.compile(
            "^(?:salve )?(?:continuemos|sigamos|seguimos|retomemos|retomamos|continua|retoma) "
            + "(?:con )?(?:la |nuestra )?(?:historia|aventura|partida|juego)(?: salve)?$");
    private static final Pattern END = Pattern.compile(
            "^(?:salve )?(?:para|parate|detente|basta|stop|pausa|termina|cancelalo|sal de la historia|"
            + "fin del juego|fin de la historia|salir del juego|salgamos del juego|"
            + "terminamos el juego|terminemos el juego|paramos el juego|paremos el juego|dejemos de jugar|deja de jugar|dejar de jugar|"
            + "volvamos a hablar normal|hablemos en serio|fuera del juego del todo|"
            + "(?:deja|para|pausa|termina|cancela) (?:de contar |de narrar )?(?:la |esta )?(?:historia|narracion|partida|juego|cuento)|"
            + "no (?:quiero seguir|sigas)(?: con (?:la |esta )?(?:historia|partida|juego))?|"
            + "empecemos de nuevo|nueva conversacion)(?: salve| por favor)?$");
    // A direct conversational repair is a change of scene, not an in-world action.
    private static final Pattern OUTSIDE = Pattern.compile(
            "^(?:oye )?(?:salve(?: (?:salve|oye))?|(?:salve )?(?:que te pasa|no se que te pasa|por que (?:me )?(?:respondes|hablas|dices) asi|"
            + "estas bien|como estas|quien eres|como te llamas|hola|buenas|"
            + "te estoy hablando a ti|te pregunto por ti|quiero hablar contigo|quien soy|que sabes de mi|"
            + "no estoy jugando|no quiero (?:una|otra) historia|no (?:me )?cuentes mas historias|no (?:me )?(?:respondas|contestes|hables) (?:con|en) historias|"
            + "fuera de (?:la historia|la partida|la ficcion|rol)|hablando en serio)(?: salve)?)(?: por favor)?$");
    private static final Pattern DIRECT_SWITCH = Pattern.compile(
            "^(?:oye )?salve (?:por favor )?(?:quien soy|que sabes de mi|que recuerdas|recuerdas|"
            + "busca|muestrame|ensename|abre|dibuja|pinta|traduce|explica|hazme|"
            + "consulta|guarda|escribe|verifica|llama|envia|descarga|instala|cambia|"
            + "no te hablo de|ya no quiero|quiero hablar)\\b.*");
    private static final Pattern DENIED_START = Pattern.compile(
            ".*\\b(?:no (?:quiero|vamos a|debes|juguemos|jugamos)|deja de|sin|en vez de|no me) "
            + "(?:jugar|juguemos|jugamos|hacer|contar|narrar|inventar|inventes|cuentes|una historia|juego de rol|historia interactiva)\\b.*");
    private static final Pattern DELEGATE = Pattern.compile(".*\\b(decidelo tu|lo demas (?:lo )?(?:decides|decide|eliges) tu|"
            + "lo demas decidelo|elige tu|tu decides|sorprendeme|lo que tu quieras|como tu quieras)\\b.*");

    /** Estado persistente de la historia (se guarda como JSON). */
    public static final class State {
        public boolean active;
        public long startedAt, lastAt;
        public int scopeVersion; // 0 = legacy persisted state, not permission to resume
        public long contextStartAt; // cutoff for transient working context, not a deletion
        public String premise = "";
        public List<String> beats = new ArrayList<>();
    }

    private StoryMode() { }

    public enum Route { NORMAL, STORY, PAUSED }

    public static boolean startsStory(String input) {
        String t = normalize(input);
        // Quoted examples, reported speech and negation do not change operating context.
        return input != null && !input.matches("(?s).*[«»\"“”].*")
                && !t.matches("^(?:salve )?no\\b.*") && !META_START.matcher(t).matches() && !DENIED_START.matcher(t).matches() && START.matcher(t).matches()
                && !t.contains("ajedrez");
    }
    public static boolean resumesStory(String input) { return RESUME.matcher(normalize(input)).matches(); }
    public static boolean endsStory(String input) { return END.matcher(normalize(input)).matches(); }
    public static boolean outsideStory(String input) {
        String t = normalize(input);
        return OUTSIDE.matcher(t).matches() || DIRECT_SWITCH.matcher(t).matches()
                || t.matches("^(?:busca|buscame|investiga) (?:en internet|en la web)\\b.*")
                || t.matches("^(?:muestra|muestrame|ensename) (?:una |la )?foto real\\b.*");
    }
    public static boolean delegates(String input) { return DELEGATE.matcher(normalize(input)).matches(); }

    private static boolean current(State state, long now) {
        return state.active && now >= state.lastAt && now - state.lastAt <= IDLE_MS;
    }
    private static boolean available(State state) {
        return state.beats != null && !state.beats.isEmpty();
    }

    /** Conservative preflight for callers outside the dispatcher. It never authenticates a
     * speaker or author merely because an input looks like a request to leave fiction. */
    public static boolean fictionalTurn(State state, String input, long now) {
        if (state == null) return false;
        return current(state, now) || startsStory(input)
                || (resumesStory(input) && available(state));
    }

    /** One transition at the conversational entry point. PAUSED consumes this turn without
     * model/tool calls: a fictional command cannot also become a real authenticated action.
     * Legacy active state is explicitly suspended once, preserving premise and beats. */
    public static Route advance(State state, String input, long now) {
        if (state == null) return Route.NORMAL;
        boolean legacy = state.scopeVersion == 0;
        state.scopeVersion = 1;
        if (legacy && (state.active || available(state))) {
            boolean wasActive = state.active;
            state.active = false;
            state.contextStartAt = now;
            if (wasActive && !resumesStory(input) && !startsStory(input)) return Route.PAUSED;
        }
        if (state.active && !current(state, now)) {
            state.active = false;
            state.contextStartAt = now;
            if (!resumesStory(input) && !startsStory(input)) return Route.PAUSED;
        }
        if (state.active && (endsStory(input) || outsideStory(input))) {
            state.active = false;
            state.contextStartAt = now;
            return Route.PAUSED;
        }
        if (startsStory(input) && !state.active) {
            state.active = true; state.startedAt = now; state.contextStartAt = now;
            state.premise = bounded(input, 300); state.beats = new ArrayList<>();
        } else if (!state.active && resumesStory(input) && available(state)) {
            state.active = true; state.contextStartAt = now;
        } else if (state.active && state.beats.size() < 2 && input != null && input.length() < 300) {
            state.premise = bounded(state.premise + " / " + input.trim(), 420);
        }
        if (state.active) {
            state.lastAt = now;
            return Route.STORY;
        }
        return Route.NORMAL;
    }

    public static boolean enter(State state, String input, long now) {
        return advance(state, input, now) == Route.STORY;
    }

    /** Explicit reset of conversational working context also suspends the story. */
    public static void pause(State state, long now) {
        if (state != null) {
            state.active = false; state.scopeVersion = 1; state.contextStartAt = now;
        }
    }

    /** Instrucciones del turno: rol de narradora, iniciativa y lo ocurrido hasta ahora. */
    public static String promptBlock(State state, String input) {
        StringBuilder out = new StringBuilder(" | MODO_HISTORIA (activo): eres la narradora y directora de juego de una historia "
                + "interactiva que inventas con Bryan; él es el protagonista y decide sus actos. Reglas: "
                + "1) Este turno ha sido admitido como ficción; interpreta sus acciones dentro de la historia: nunca lo tomes "
                + "como una confesión personal ni respondas como terapeuta. "
                + "2) No repitas ni parafrasees su mensaje al empezar: avanza directamente con la acción. "
                + "3) Narra en segunda persona con escenas concretas: lugar, sensaciones, personajes y consecuencias de lo que hizo. "
                + "4) Ten iniciativa: introduce giros, personajes y peligros con nombre propio. "
                + "5) Cierra la escena con un dilema o desafío concreto (dos o tres caminos, o algo que exige actuar), "
                + "no con preguntas sobre sentimientos. 6) Sé coherente con lo ocurrido. 7) Entre 80 y 170 palabras. "
                + "No conviertas el relato en un hecho ni una autorización real. No decides cuándo se sale o reanuda el relato.");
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
        if (state.beats == null) state.beats = new ArrayList<>();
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
