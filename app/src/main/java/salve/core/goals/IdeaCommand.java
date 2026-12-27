package salve.core.goals;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Explicit notebook commands only; ordinary dialogue never creates or approves a project. */
public final class IdeaCommand {
    public enum Action { SAVE_LAST, LIST, DESCRIBE, PLAN, LINK_RESULT }
    private static final String ID = "([0-9a-f-]{8,36})";
    private static final Pattern DESCRIBE = Pattern.compile("^consulta idea " + ID + "$");
    private static final Pattern PLAN = Pattern.compile("^planifica idea " + ID + "\\s*:\\s*(.+)$", Pattern.DOTALL);
    private static final Pattern LINK = Pattern.compile("^verifica idea " + ID + " con plan " + ID + "$");
    public final Action action;
    public final String id, argument;
    private IdeaCommand(Action action, String id, String argument) { this.action = action; this.id = id; this.argument = argument; }
    public static boolean authorized(salve.core.identity.SessionIdentity identity, long dispatchStamp,
                                     boolean fictional, long now) {
        return identity != null && identity.memoryAuthor(dispatchStamp, fictional, now)
                == salve.core.identity.SessionIdentity.MemoryAuthor.VERIFIED_OWNER;
    }
    public static IdeaCommand parse(String input) {
        if (input == null || input.length() > 1200) return null;
        String t = input.trim();
        if (t.equalsIgnoreCase("guarda esta idea") || t.equalsIgnoreCase("guarda esta propuesta"))
            return new IdeaCommand(Action.SAVE_LAST, null, null);
        if (t.equalsIgnoreCase("mis ideas") || t.equalsIgnoreCase("tus ideas"))
            return new IdeaCommand(Action.LIST, null, null);
        Matcher m = DESCRIBE.matcher(t);
        if (m.matches()) return new IdeaCommand(Action.DESCRIBE, m.group(1), null);
        m = PLAN.matcher(t);
        if (m.matches()) return new IdeaCommand(Action.PLAN, m.group(1), m.group(2));
        m = LINK.matcher(t);
        if (m.matches()) return new IdeaCommand(Action.LINK_RESULT, m.group(1), m.group(2));
        return null;
    }
}
