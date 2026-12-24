package salve.core.agent;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/** Only user turns enter this parser; schedule creation is an explicit continuing grant. */
public final class AgentCommand {
    // Expresiones fijas compiladas una sola vez (antes se recompilaban en cada llamada).
    private static final java.util.regex.Pattern OBJECTIVE_PATTERN =
            java.util.regex.Pattern.compile("^(?:salve[, ]+)?(?:trabaja en (?:este|el) objetivo|planifica y ejecuta)\\s*:\\s*(\\S.*)$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.DOTALL);
    private static final java.util.regex.Pattern CREATE_PATTERN =
            java.util.regex.Pattern.compile("^(?:salve[, ]+)?resuelve (y recuerda|con codigo)\\s*:\\s*(.+)$", Pattern.DOTALL);
    private static final java.util.regex.Pattern SCHEDULE_PATTERN =
            java.util.regex.Pattern.compile("^vigila cada (\\d{1,3}) horas?\\s*:\\s*(.+)$", Pattern.DOTALL);
    private static final java.util.regex.Pattern EVENT_PATTERN =
            java.util.regex.Pattern.compile("^vigila (al abrir salve|mientras carga)\\s*:\\s*(.+)$", Pattern.DOTALL);
    private static final java.util.regex.Pattern TASK_PATTERN =
            java.util.regex.Pattern.compile("^(resultado(?: del?)?|cancela|reanuda) (?:el )?plan ([a-f0-9-]{8,36}|ultimo)$");
    private static final java.util.regex.Pattern STOP_PATTERN =
            java.util.regex.Pattern.compile("^cancela vigilancia ([a-f0-9-]{8,36})$");

    public enum Action { CREATE, LIST, RESULT, CANCEL, RESUME, SUBSCRIBE, SUBSCRIPTIONS, UNSUBSCRIBE, STATUS, CONFIGURE }
    public final Action action;
    public final String argument, event;
    public final boolean code;
    public final long interval;
    private AgentCommand(Action action, String argument, String event, boolean code, long interval) {
        this.action = action; this.argument = argument; this.event = event; this.code = code; this.interval = interval;
    }
    public boolean requiresOwner() { return action != Action.CANCEL && action != Action.UNSUBSCRIBE; }
    public static AgentCommand parse(String input) {
        if (input == null || input.length() > 2400) return null;
        String original = Normalizer.normalize(input.trim(), Normalizer.Form.NFC);
        if (lessonTopic(original) != null) return command(Action.CREATE, original);
        Matcher objective = OBJECTIVE_PATTERN.matcher(original);
        if (objective.matches()) return command(Action.CREATE, objective.group(1).trim());
        String plain = FastText.stripMarks(Normalizer.normalize(original, Normalizer.Form.NFD)).toLowerCase(Locale.ROOT);
        Matcher create = CREATE_PATTERN.matcher(plain);
        if (create.matches()) return new AgentCommand(Action.CREATE, original.substring(create.start(2)).trim(), "", create.group(1).equals("con codigo"), 0);
        Matcher schedule = SCHEDULE_PATTERN.matcher(plain);
        if (schedule.matches()) return new AgentCommand(Action.SUBSCRIBE, original.substring(schedule.start(2)).trim(), "TIMER", false,
                Long.parseLong(schedule.group(1)) * 3_600_000L);
        Matcher event = EVENT_PATTERN.matcher(plain);
        if (event.matches()) return new AgentCommand(Action.SUBSCRIBE, original.substring(event.start(2)).trim(),
                event.group(1).equals("al abrir salve") ? "APP_OPEN" : "CHARGING", false, 6 * 3_600_000L);
        plain = FastText.collapseSpaces(plain);
        if (plain.equals("mis planes")) return command(Action.LIST, "");
        if (plain.equals("mis vigilancias")) return command(Action.SUBSCRIPTIONS, "");
        if (plain.equals("estado del agente") || plain.equals("herramientas del agente")) return command(Action.STATUS, "");
        if (plain.equals("configura herramientas")) return command(Action.CONFIGURE, "");
        if (plain.equals("resultado de mi ultimo plan") || plain.equals("resultado del ultimo plan")) return command(Action.RESULT, "ultimo");
        Matcher task = TASK_PATTERN.matcher(plain);
        if (task.matches()) return command(task.group(1).startsWith("resultado") ? Action.RESULT
                : task.group(1).equals("cancela") ? Action.CANCEL : Action.RESUME, task.group(2));
        Matcher stop = STOP_PATTERN.matcher(plain);
        return stop.matches() ? command(Action.UNSUBSCRIBE, stop.group(1)) : null;
    }
    private static final Pattern LESSON = Pattern.compile(
            "(?iu)^(?:salve[, ]+)?(?:ens[eé][ñn]ame|clase)(?: (?:desde cero|avanzada))?(?: con internet)?\\s*:\\s*(\\S.*)$");
    static String lessonTopic(String goal) {
        Matcher match = LESSON.matcher(goal);
        return match.matches() ? match.group(1).trim() : null;
    }
    static boolean publicLesson(String goal) {
        return lessonTopic(goal) != null && goal.substring(0, goal.indexOf(':')).trim()
                .toLowerCase(Locale.ROOT).endsWith(" con internet");
    }
    private static AgentCommand command(Action action, String arg) { return new AgentCommand(action, arg, "", false, 0); }
}
