package salve.core.tasks;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/** Explicit user commands only. Quoted observations and generated text never enter this parser. */
public final class TaskCommand {
    // Expresiones fijas compiladas una sola vez (antes se recompilaban en cada llamada).
    private static final java.util.regex.Pattern ACTION_PATTERN =
            java.util.regex.Pattern.compile("^(resultado(?: de)?|cancela(?:r)?|reanuda(?:r)?) (?:la )?tarea ([a-f0-9-]{8,36}|ultima)$");

    public enum Action { CREATE, LIST, RESULT, CANCEL, RESUME, PAUSE_ALL, RESUME_ALL }
    public final Action action;
    public final String argument;
    private TaskCommand(Action action, String argument) { this.action = action; this.argument = argument; }
    private static final Pattern CREATE = Pattern.compile(
            "^(?:salve[, ]+)?(?:investiga y recuerda|investiga en segundo plano|crea una tarea de investigacion)(?=\\s|:|$)\\s*:?\\s*(.*)$",
            Pattern.DOTALL);
    public static TaskCommand parse(String input) {
        if (!singleLine(input)) return null;
        // Accent removal preserves offsets; match the original topic to keep case-sensitive URLs intact.
        String original = Normalizer.normalize(input.trim(), Normalizer.Form.NFC);
        String plain = FastText.stripMarks(Normalizer.normalize(original, Normalizer.Form.NFD));
        String lower = plain.toLowerCase(Locale.ROOT);
        Matcher create = CREATE.matcher(lower);
        if (create.matches()) {
            int offset = create.start(1);
            if (offset > original.length()) return null;
            String prefix = FastText.stripMarks(Normalizer.normalize(original.substring(0, offset), Normalizer.Form.NFD)).toLowerCase(Locale.ROOT);
            if (!prefix.equals(lower.substring(0, offset))) return null;
            if (!prefix.contains(":") && (input.contains("?") || input.contains("¿"))) return null;
            return new TaskCommand(Action.CREATE, original.substring(offset).trim());
        }
        lower = FastText.collapseSpaces(lower);
        if (lower.equals("mis tareas") || lower.equals("estado de tareas") || lower.equals("estado tareas"))
            return new TaskCommand(Action.LIST, "");
        if (lower.equals("pausa tus tareas") || lower.equals("pausa tareas")) return new TaskCommand(Action.PAUSE_ALL, "");
        if (lower.equals("reanuda tus tareas") || lower.equals("reanuda tareas")) return new TaskCommand(Action.RESUME_ALL, "");
        Matcher action = ACTION_PATTERN.matcher(lower);
        if (!action.matches()) {
            if (lower.equals("resultado de la ultima tarea") || lower.equals("resultado de mi ultima tarea"))
                return new TaskCommand(Action.RESULT, "ultima");
            return null;
        }
        return new TaskCommand(action.group(1).startsWith("resultado") ? Action.RESULT
                : action.group(1).startsWith("cancela") ? Action.CANCEL : Action.RESUME, action.group(2));
    }
    private static boolean singleLine(String input) {
        return input != null && input.length() <= 2400 && input.codePoints().noneMatch(c ->
                Character.isISOControl(c) || Character.getType(c) == Character.FORMAT
                || Character.getType(c) == Character.LINE_SEPARATOR || Character.getType(c) == Character.PARAGRAPH_SEPARATOR);
    }
    public static Boolean globalAutonomyPause(String input) {
        if (!singleLine(input)) return null;
        String normalized = FastText.collapseSpaces(FastText.stripMarks(Normalizer.normalize(input == null ? "" : input.trim(), Normalizer.Form.NFD)).toLowerCase(Locale.ROOT));
        return normalized.equals("pausa tu autonomia") ? Boolean.TRUE
                : normalized.equals("reanuda tu autonomia") ? Boolean.FALSE : null;
    }
}
