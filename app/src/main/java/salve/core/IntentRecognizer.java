package salve.core;

import android.content.Context;

import java.util.HashMap;
import java.util.Map;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * IntentRecognizer reconoce la intención del usuario a partir de su texto,
 * usando patrones explícitos y extracción acotada de parámetros.
 * Las intenciones operativas son deterministas: una conversación ambigua nunca
 * se convierte en una acción por decisión de otro modelo.
 */
public class IntentRecognizer {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile(".*\\b(recuerda|recordar|qu[eé] recuerdo|muestra recuerdo|mostrar recuerdo)\\b.*");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile(".*\\brecu[eé]rdame lo (triste|feliz|alegre|enojado|sorprendido)\\b.*");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile(".*\\b(reflexiona|dime una reflexi[oó]n|en qu[eé] piensas|alguna hip[oó]tesis)\\b.*");
    private static final Pattern EXPLICIT_ALIAS = Pattern.compile(
            "^(?:(?:salve|oye|por favor)\\s*[,;:]?\\s+)*(?:mimetiza|copia a gemini|aprende de gemini)\\s+(\\S[\\s\\S]*)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    // Expresiones fijas compiladas una sola vez (antes se recompilaban en cada llamada).
    private static final java.util.regex.Pattern MEMORY_OF_PATTERN =
            java.util.regex.Pattern.compile("recuerd[ao]\\s+de\\s+([\\wáéíóúñ]+)");
    private static final java.util.regex.Pattern MEMORY_MOOD_PATTERN =
            java.util.regex.Pattern.compile("recu[eé]rdame lo (triste|feliz|alegre|enojado|sorprendido)");


    /**
     * Writing private memory is a side effect, not a topic of conversation.
     * The previous anywhere-match on "guardar" or "=" could persist a question
     * or hypothesis. Preserve explicit imperative commands, but do not infer authorization from
     * an arbitrary mention of saving, a first-person statement or a bare equation.
     */
    private static final Pattern EXPLICIT_SAVE = Pattern.compile(
            "^(?:(?:salve|oye|por favor)\\s*[,;:]?\\s+)*"
            + "(?:guarda|almacena|graba|anota|registra)(?:\\s*:\\s*|\\s+)(\\S[\\s\\S]*)$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern COLON_SAVE = Pattern.compile(
            "^(?:guardar|anotar|registrar)\\s*:\\s*(\\S[\\s\\S]*)$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern EXPLICIT_MISSION = Pattern.compile(
            "^(?:(?:salve|oye|por favor)\\s*[,;:]?\\s+)*"
            + "(?:nueva misi[oó]n|añade misi[oó]n|agrega misi[oó]n)(?:\\s*:\\s*|\\s+)(\\S[\\s\\S]*)$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern EXPLICIT_SLEEP = Pattern.compile(
            "^(?:(?:salve|oye|por favor)\\s*[,;:]?\\s+)*"
            + "(?:duerme(?:\\s+(?:ahora|un rato|por favor|y reflexiona))?"
            + "|ponte a dormir|entra en (?:el )?modo sue[nñ]o"
            + "|inicia (?:el |un )?ciclo de sue[nñ]o|activa (?:el )?modo sue[nñ]o"
            + ")[.!\\s]*$");



    // ============================================================
    //  CONSTRUCTORES
    // ============================================================

    public IntentRecognizer() {
    }

    /** Conserva la firma usada por Android; el contexto no inicia ningún modelo. */
    public IntentRecognizer(Context context) {
        this();
    }

    /** Resultado de un reconocimiento: tipo de intención y slots extraídos. */
    public static class Intent {
        public final IntentType type;
        public final Map<String, String> slots;
        public Intent(IntentType type) {
            this.type  = type;
            this.slots = new HashMap<>();
        }
    }

    /**
     * Reconoce intenciones operativas mediante patrones y semántica acotada.
     *
     * @param input texto del usuario
     * @return Intent con type y posibles slots
     */
    private static boolean explicitPayload(String phrase) {
        String folded = phrase.toLowerCase(Locale.ROOT);
        return !phrase.isEmpty() && phrase.codePoints().anyMatch(Character::isLetterOrDigit)
                && !folded.matches("^(?:si|quiz[aá]s|tal vez|a lo mejor|en caso de)\\b.*");
    }

    public Intent recognize(String input) {
        if (input == null) {
            return new Intent(IntentType.NINGUNO);
        }

        if (input.length() > 8192 || input.codePoints().anyMatch(c -> Character.isISOControl(c)
                || Character.getType(c)==Character.FORMAT || Character.getType(c)==Character.SURROGATE))
            return new Intent(IntentType.NINGUNO);
        String original = input.trim();
        String text = original.toLowerCase(Locale.ROOT);
        // No interpretar citas ni peticiones negadas como acciones. Un argumento del comando
        // conserva su forma original; la normalización solo sirve para clasificar.
        String first = text.replaceFirst("^(?:(?:salve|oye|por favor)[, ]+)*", "");
        if (first.startsWith("\"") || first.startsWith("«") || first.startsWith("“") || first.startsWith("‘") || first.startsWith("`") || first.startsWith("'")
                || text.matches("^(?:(?:salve|oye|por favor)[, ]+)*(?:no|nunca|ni se te ocurra)\\b.*")
                || first.matches("^(?:en (?:un|una) (?:cuento|historia|ejemplo)|alguien dijo|[eé]l dijo|ella dijo|me dijeron)\\b.*"))
            return new Intent(IntentType.NINGUNO);
        boolean deliberate = !original.contains("¿") && !original.contains("?");

        // --------------------------------------------------------
        // 1) GUARDAR_RECUERDO
        // --------------------------------------------------------
        Matcher save = EXPLICIT_SAVE.matcher(original);
        if (!save.matches()) save = COLON_SAVE.matcher(original);
        if (save.matches()) {
            if (!deliberate) return new Intent(IntentType.NINGUNO);
            // Only the explicit payload is stored, never incidental wording about a command.
            String phrase = save.group(1).trim();
            if (explicitPayload(phrase)) {
                Intent i = new Intent(IntentType.GUARDAR_RECUERDO);
                i.slots.put("frase", phrase);
                return i;
            }
            return new Intent(IntentType.NINGUNO);
        }

        // --------------------------------------------------------
        // 2) BUSCAR_RECUERDO_TEXT
        // --------------------------------------------------------
        if (REGEX_1.matcher(text).matches()) {

            Intent i = new Intent(IntentType.BUSCAR_RECUERDO_TEXT);
            Matcher m = MEMORY_OF_PATTERN.matcher(text);
            String clave;
            if (m.find()) {
                clave = m.group(1);
            } else {
                String[] w = text.split("\\s+");
                clave = w[w.length - 1];
            }
            i.slots.put("palabraClave", clave);
            return i;
        }

        // --------------------------------------------------------
        // 3) BUSCAR_RECUERDO_EMO
        // --------------------------------------------------------
        if (REGEX_2.matcher(text).matches()) {

            Intent i = new Intent(IntentType.BUSCAR_RECUERDO_EMO);
            Matcher m = MEMORY_MOOD_PATTERN
                    .matcher(text);
            if (m.find()) {
                i.slots.put("emocion", m.group(1));
            }
            return i;
        }

        // --------------------------------------------------------
        // 4) AGREGAR_MISION
        // --------------------------------------------------------
        Matcher mission = EXPLICIT_MISSION.matcher(original);
        if (deliberate && mission.matches() && explicitPayload(mission.group(1).trim())) {
            Intent i = new Intent(IntentType.AGREGAR_MISION);
            i.slots.put("mision", mission.group(1).trim());
            return i;
        }

        // --------------------------------------------------------
        // 5) CICLO_SUENO
        // --------------------------------------------------------
        // A discussion of sleep is NOT consent to schedule DreamWorker or mutate memories.
        if (deliberate && EXPLICIT_SLEEP.matcher(text).matches()) {
            return new Intent(IntentType.CICLO_SUENO);
        }

        // --------------------------------------------------------
        // 6) REFLEXION
        // --------------------------------------------------------
        if (REGEX_3.matcher(text).matches()) {

            return new Intent(IntentType.REFLEXION);
        }

        // --------------------------------------------------------
        // 7) BUSCAR_WEB (NUEVA INTENCIÓN)
        // --------------------------------------------------------
        String topic = salve.core.research.ResearchConversation.requestTopic(input);
        // Preserve existing explicit research aliases.
        Matcher alias = EXPLICIT_ALIAS.matcher(original);
        if (topic == null && deliberate && alias.matches() && explicitPayload(alias.group(1).trim())) {
            topic = alias.group(1).trim();
        }
        if (topic != null && !topic.isEmpty()) {
            Intent i = new Intent(IntentType.BUSCAR_WEB);
            i.slots.put("termino", topic);
            return i;
        }

        // Una entrada sin acción explícita continúa como conversación normal.
        return new Intent(IntentType.NINGUNO);
    }
}

