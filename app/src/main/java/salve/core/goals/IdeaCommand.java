package salve.core.goals;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Explicit notebook commands only; ordinary dialogue never creates or approves a project. */
public final class IdeaCommand {
    public enum Action { SAVE_LAST, LIST, DESCRIBE, RECALL_EARLIER, PLAN, LINK_RESULT }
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
    /** Natural recall of the assistant's own earlier project; not generic topic/keyword search. */
    private static final Pattern RECALL_START = Pattern.compile("^(?:que|cual(?: era| fue| es)?|recuerdas|te acuerdas|dime|puedes recordar|podrias recordar)\\b");
    private static final Pattern RECALL_SUBJECT = Pattern.compile("\\b(proyecto(?: creativo)?|idea|propuesta|(?:micro[- ]?)?ensayo|experimento)\\b");
    private static final Pattern RECALL_AUTHOR = Pattern.compile("\\b(propusi?ste|sugeriste|planteaste|ideaste|tu propuesta|tu proyecto|tu idea|tu experimento|habias propuesto)\\b");
    private static final Pattern RECALL_PAST = Pattern.compile("\\b(antes|anterior(?:mente)?|hace (?:un|unos|una|unas|poco|rato|\\d+)|recuerdas|te acuerdas|recordar|propusiste|sugeriste|planteaste|ideaste|habias propuesto)\\b");

    public boolean readOnly() {
        return action == Action.LIST || action == Action.DESCRIBE || action == Action.RECALL_EARLIER;
    }

    private static boolean earlierProposalQuestion(String input) {
        String q = salve.core.text.FastText.foldWords(input).replaceFirst("^[¿¡\\s]+", "");
        // Exact direct question only. Do not route fictional prompts or arbitrary discussion.
        return q.length() <= 240 && RECALL_START.matcher(q).find() && RECALL_SUBJECT.matcher(q).find()
                && RECALL_AUTHOR.matcher(q).find() && RECALL_PAST.matcher(q).find()
                && !salve.core.memory.MemoryWritePolicy.nonFactualNarrative(input);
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
        if (earlierProposalQuestion(t)) return new IdeaCommand(Action.RECALL_EARLIER, null, null);
        return null;
    }
}
