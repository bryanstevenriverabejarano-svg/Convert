package salve.core.cognition;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import salve.core.conversation.ChatMessage;
import salve.core.evaluation.SleepImprovementCycle;
import salve.core.text.FastText;

/**
 * Cheap, read-only retrieval hint. The LLM may choose a scope among authorized tools;
 * this guard only guarantees grounded fallback for *clearly* requested private records.
 * A hint never grants permission and does not run any model or action.
 */
public final class ConversationEvidenceIntent {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("^(?:inventa|imagina|escribe|crea|dibuja|simula|finge|no me)\\b.*");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile(".*\\b(?:mi|mis) (?:suenos|sueno|ubicacion|localizacion|posicion)\\b.*");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile(".*\\b(?:donde estoy|donde estuve|mi gps)\\b.*");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile(".*\\b(?:registro de ejecucion|registro de tareas|registro de acciones|historial de ejecucion|historial de tareas|log de ejecucion|logs de ejecucion|notas de tarea|tus registros de ejecucion)\\b.*");
    private static final java.util.regex.Pattern REGEX_5 = java.util.regex.Pattern.compile("^(?:muestrame|ensename|abre|ver|quiero ver|dame|lee) (?:el |tu |tus )?(?:registro|registros|logs|log)$");
    private static final java.util.regex.Pattern REGEX_6 = java.util.regex.Pattern.compile(".*\\b(?:tu|tus) (?:ultimo|ultimos|ultima|ultimas) (?:error|errores|fallo|fallos) (?:de |en )?(?:voz|audio|sintesis)\\b.*");
    private static final java.util.regex.Pattern REGEX_7 = java.util.regex.Pattern.compile(".*\\b(?:que|por que|porque|cual) (?:te |se )?(?:fallo|fallaron|corto|cortaron|paso) (?:la |tu |el )?(?:voz|audio|sintesis)\\b.*");
    private static final java.util.regex.Pattern REGEX_8 = java.util.regex.Pattern.compile(".*\\b(?:revisa|analiza|diagnostica|muestrame|explicame) (?:tu |tus |el |los )?(?:error|errores|fallo|fallos|registro|logs) (?:de |en )?(?:voz|audio|sintesis)\\b.*");
    private static final java.util.regex.Pattern REGEX_9 = java.util.regex.Pattern.compile("^(?:y |pues |entonces )?(?:el |tu |un )?(?:registro|logs|log|historial)(?: de (?:tareas|ejecucion|acciones))?$");
    private static final java.util.regex.Pattern REGEX_10 = java.util.regex.Pattern.compile(".*\\b(?:informe de sueno|informe de sueño|informe nocturno|actividad nocturna|aprendizaje nocturno)\\b.*");
    private static final java.util.regex.Pattern REGEX_11 = java.util.regex.Pattern.compile(".*\\b(?:aprend\\w*|mejor\\w*|progres\\w*|practic\\w*|consolid\\w*|investig\\w*|pens\\w*|hic\\w*|hiz\\w*|hech\\w*|trabaj\\w*|avanc\\w*|descubr\\w*|realiz\\w*)\\b.*");
    private static final java.util.regex.Pattern REGEX_12 = java.util.regex.Pattern.compile(".*\\b(?:duerm\\w*|dorm\\w*|durm\\w*|descans\\w*|sueno\\w*|noche|anoche|nocturn\\w*|reposo)\\b.*");
    private static final java.util.regex.Pattern REGEX_13 = java.util.regex.Pattern.compile("^(?:y )?(?:(?:muestrame|ensename|quiero|dame|prefiero) )?(?:los dos|las dos|ambos|ambas|todo|los dos informes)$");
    private static final java.util.regex.Pattern REGEX_14 = java.util.regex.Pattern.compile("^(?:y |pues |entonces )?(?:que|como|y|el|la|muest|ense|dime|cuentame|resum)\\w*\\b.*");
    private static final java.util.regex.Pattern REGEX_15 = java.util.regex.Pattern.compile(".*\\b(?:resultad\\w*|conclus\\w*|prueba\\w*|logr\\w*|hic\\w*|aprend\\w*|progres\\w*|informe\\w*|resumen\\w*)\\b.*");
    private static final java.util.regex.Pattern REGEX_16 = java.util.regex.Pattern.compile("[^a-z0-9 ]+");
    private static final java.util.regex.Pattern REGEX_17 = java.util.regex.Pattern.compile("^salve ");
    private static final java.util.regex.Pattern REGEX_18 = java.util.regex.Pattern.compile("^(?:que|como|cual|cuando|cuanto|en que|dime|muestrame|ensename|cuentame|quiero saber|explicame|resumeme|y|el|tu)\\b.*");
    private static final java.util.regex.Pattern REGEX_19 = java.util.regex.Pattern.compile(".*\\b(?:dorm\\w*|durm\\w*|sueno\\w*|nocturn\\w*|sleep.improvement|informe de mejora nocturna)\\b.*");

    public enum Scope { NONE, SLEEP, EXECUTION, BOTH }
    private ConversationEvidenceIntent() { }

    public static Scope classify(String input, List<ChatMessage> history) {
        if(!IntentSafety.clean(input,240)||IntentSafety.ambiguous(input)||ActionMeaning.refused(input))return Scope.NONE;
        String s = normalize(input);
        if (s.isEmpty() || s.length() > 240 || REGEX_1.matcher(s).matches())
            return Scope.NONE;
        if (REGEX_2.matcher(s).matches()
                || REGEX_3.matcher(s).matches())
            return Scope.NONE; // A geolocation history is not the execution journal.
        boolean execution = REGEX_4.matcher(s).matches()
                || REGEX_5.matcher(s).matches();
        if (REGEX_6.matcher(s).matches()
                || REGEX_7.matcher(s).matches()
                || REGEX_8.matcher(s).matches())
            execution = true;
        if (!execution && recentSleepContext(history)
                && REGEX_9.matcher(s).matches())
            execution = true;
        boolean sleep = SleepImprovementCycle.asksStatus(input)
                || REGEX_10.matcher(s).matches();
        boolean learn = REGEX_11.matcher(s).matches();
        boolean refer = REGEX_12.matcher(s).matches();
        if (!sleep && learn && refer && likelyQuestion(s)) sleep = true;
        // Multi-source question: "¿Qué aprendiste y dónde puedo ver el registro?"
        if (execution && (sleep || (learn && recentSleepContext(history)))) sleep = true;
        // Ellipsis "¿Y el registro?" adds a second source to the prior sleep question.
        if (execution && !sleep && recentSleepContext(history)
                && REGEX_9.matcher(s).matches())
            sleep = true;
        if (recentSleepContext(history)
                && REGEX_13.matcher(s).matches())
            return Scope.BOTH;
        if (!sleep && !execution && recentSleepContext(history) && likelyQuestion(s)
                && REGEX_14.matcher(s).matches()
                && REGEX_15.matcher(s).matches())
            sleep = true;
        return sleep ? (execution ? Scope.BOTH : Scope.SLEEP) : execution ? Scope.EXECUTION : Scope.NONE;
    }

    public static String normalize(String input) {
        return REGEX_17.matcher(FastText.collapseSpaces(REGEX_16.matcher(FastText.stripMarks(Normalizer.normalize(input == null ? "" : input.toLowerCase(Locale.ROOT), Normalizer.Form.NFD))).replaceAll(" ")).trim()).replaceFirst("");
    }

    private static boolean likelyQuestion(String s) {
        return REGEX_18.matcher(s).matches();
    }

    private static boolean recentSleepContext(List<ChatMessage> history) {
        if (history == null || history.isEmpty()) return false;
        int seen = 0;
        for (int i = history.size() - 1; i >= 0 && seen < 4; i--) {
            ChatMessage message = history.get(i);
            if(message==null)continue;seen++;
            if(message.getRole()!=ChatMessage.Role.USER||!IntentSafety.clean(message.getContent(),240)||IntentSafety.ambiguous(message.getContent()))continue;
            String content = normalize(message.getContent());
            if (content.length() > 600) content = content.substring(0, 600);
            if (REGEX_19.matcher(content).matches()&&(likelyQuestion(content)||SleepImprovementCycle.asksStatus(message.getContent())))
                return true;
        }
        return false;
    }
}
