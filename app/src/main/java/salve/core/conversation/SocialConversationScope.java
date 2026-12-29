package salve.core.conversation;

import java.util.regex.Pattern;
import salve.core.text.FastText;

/** Narrow intent boundary: ordinary human conversation is not a request for diagnostics or archival recall. */
public final class SocialConversationScope {
    private SocialConversationScope() {}

    private static final Pattern TECH = Pattern.compile("\\b(motor|sistema|rendimiento|latencia|ram|cpu|npu|gpu|hexagon|inferencia|modelo|backend|version|compilacion|diagnostico|fallo tecnico|error tecnico|registro de ejecucion|microfono|audio|altavoz)\\b");
    private static final Pattern RECALL = Pattern.compile("\\b(recuerdas|recuerda|recordar|te acuerdas|recuerdos|memoria|historial|me dijiste|te dije|hablamos|fuente)\\b");
    private static final Pattern SOCIAL = Pattern.compile(
            "^(?:hola|buenas|como estas(?: hoy)?|estas bien|que tal(?: estas| te va| vas)?|como te (?:encuentras|sientes)|"
            + "que te pasa|no se que te pasa|por que dices eso|antes nunca decias eso|quien eres|quien es salve|"
            + "(?:sabes )?que significa tu nombre|(?:solo )?queria verte(?: ha sido un dia duro)?|ha sido un dia duro|"
            + "me alegro de verte|te echaba de menos|como va tu dia|buenos dias|buenas noches|"
            + "que te gustaria preguntarme(?: hoy| ahora)?|que me quieres preguntar(?: hoy| ahora)?)(?: hoy| salve)?$");

    /** Clauses that only set up an interpersonal check-in; never an action or archival request. */
    private static final Pattern INTRO = Pattern.compile(
            "^(?:salve|oye salve|soy [a-z][a-z0-9]{1,24}|(?:solo )?queria hablar contigo(?: un momento| un poco)?|"
            + "te pregunto por ti(?: salve)?|no me refiero al tablero|no hablaba de la partida|"
            + "(?:muchas )?gracias(?: salve| por (?:esa|esta|tu) (?:frase|respuesta|explicacion|ayuda|idea|imagen|foto))?|"
            + "(?:yo )?estoy bien(?: gracias)?|bien gracias)$");
    // A check-in can follow a clarification of the addressee, with or without punctuation.
    // These are grammatical frames, not canned responses. All other clauses still pass the
    // existing recall, technical, and mixed-action checks before a social route is selected.
    private static final String CHECK_IN = "(?:como (?:estas|te encuentras|te sientes|te va|vas)|que tal(?: estas| te va| vas)?|(?:ya )?estas bien)(?: (?:hoy|ahora|de verdad))?";
    private static final String PERSONAL_LEAD = "(?:(?:me refiero|me referia) a ti|(?:hablo|hablaba) de ti|(?:te pregunto|te preguntaba) por ti|quiero saber de ti)";
    private static final Pattern PERSONAL_CHECK_IN = Pattern.compile(
            "^(?:(?:pero|y|entonces|ahora) )?(?:" + PERSONAL_LEAD + "(?: salve)? )?" + CHECK_IN + "(?: salve)?$");
    private static final Pattern PERSONAL_INTRO = Pattern.compile("^(?:(?:pero|y|entonces|ahora) )?" + PERSONAL_LEAD + "(?: salve)?$");

    private static final Pattern CLAUSE_BREAK = Pattern.compile("[,.!?¿¡;:]+");

    // Whole, short, explicitly hypothetical questions about an imagined choice.
    // A real instruction, quoted text, mixed request, or factual decision is not
    // routed as small talk. We do not decide which alternative the model picks.
    private static final String OPTION = "[a-z][a-z0-9 ]{1,110}";
    private static final Pattern IMAGINED_CHOICE = Pattern.compile(
            "^(?:imagina|imaginate) un(?:a)? [a-z0-9 ]{2,85}\\. *¿?te parece mejor "
            + OPTION + " o " + OPTION + "(?:,? y por que)?\\?$");
    private static final Pattern CONDITIONAL_CHOICE = Pattern.compile(
            "^si (?:pudieras|tuvieras que) (?:elegir|escoger) entre " + OPTION + " (?:o|y) " + OPTION
            + ", *¿?(?:que|cual) (?:elegirias|escogerias|preferirias)(?: y por que)?\\?$");
    private static final Pattern STORY_CHOICE = Pattern.compile(
            "^si estuvieras [a-z0-9 ]{2,120}, *¿?(?:empezarias|comenzarias|terminarias) con "
            + OPTION + " o (?:con )?" + OPTION + "\\?$");
    private static final Pattern STORY_FOLLOWUP_CHOICE = Pattern.compile(
            "^en (?:nuestro|nuestra|este|esta) (?:cuento|historia|relato|escena), *¿?cual de (?:esas|estas) dos opciones (?:elegirias|escogerias|preferirias)(?: y por que)?\\?$");
    private static final Pattern NON_DIALOGUE_CHOICE = Pattern.compile(
            "\\b(abre|busca|descarga|instala|borra|guarda|envia|manda|llama|ejecuta|compra|paga|"
            + "muestrame|ensename|dibuja|traduce|escribe|crea|haz|consulta|comprueba|verifica|"
            + "precio|medicamento|tratamiento|diagnostico|paciente|dosis|inversion|contrato|ley|seguridad|permiso)\\b");

    /** Strict literal frame; a narrative follow-up may refer to the nearest dialogue pair. */
    public static boolean hypotheticalChoice(String input) {
        if (input == null || input.length() > 250 || input.matches("(?s).*[\\r\\n].*")) return false;
        String q = FastText.foldWords(input).replaceFirst("^(?:oye )?salve[, ]+", "")
                .replaceFirst("^¿", "");
        if (TECH.matcher(q).find() || RECALL.matcher(q).find() || NON_DIALOGUE_CHOICE.matcher(q).find()) return false;
        return IMAGINED_CHOICE.matcher(q).matches() || CONDITIONAL_CHOICE.matcher(q).matches()
                || STORY_CHOICE.matcher(q).matches() || STORY_FOLLOWUP_CHOICE.matcher(q).matches();
    }

    private static String normalize(String input) {
        return FastText.collapseSpaces(FastText.fold(input).replaceAll("[^a-z0-9 ]", " ")).trim()
                .replaceFirst("^(?:salve|oye salve)\\s+", "");
    }

    public static boolean diagnosticsRequested(String input) {
        String q = normalize(input);
        return !salve.core.mind.Interlocutor.asksConversationalName(input) && TECH.matcher(q).find();
    }

    public static boolean social(String input) {
        String q = normalize(input);
        // A whole name question may explicitly contrast the application with its engine.
        // Unlike a compound diagnostic or archival lookup, it needs no technical tool.
        if (salve.core.mind.Interlocutor.asksConversationalName(input)) return true;
        if (TECH.matcher(q).find() || RECALL.matcher(q).find()) return false;
        if (SOCIAL.matcher(q).matches() || PERSONAL_CHECK_IN.matcher(q).matches() || hypotheticalChoice(input)) return true;
        // A multi-clause greeting may contain a name, a wish to chat or a correction of the
        // previous topic. ALL clauses must remain interpersonal. Do not match merely because
        // an arbitrary task finishes with "¿cómo estás?".
        if (input == null || input.length() > 350) return false;
        boolean actualCheckin = false;
        for (String clause : CLAUSE_BREAK.split(FastText.fold(input))) {
            String part = normalize(clause);
            if (part.isEmpty()) continue;
            if (SOCIAL.matcher(part).matches() || PERSONAL_CHECK_IN.matcher(part).matches()) { actualCheckin = true; continue; }
            if (!INTRO.matcher(part).matches() && !PERSONAL_INTRO.matcher(part).matches()) return false;
        }
        return actualCheckin;
    }

    /** Only context selection; the actual response is generated by the model. */
    public static String guide(String input) {
        return social(input) ? "CONVERSACION_COTIDIANA: responde al mensaje actual con naturalidad. No recites estado interno, telemetria ni recuerdos no solicitados. El historial es contexto de diálogo, no prueba de un recuerdo duradero ni motivo para repetir un error. " : "";
    }
}
