package salve.core.conversation;

import java.util.List;
import java.util.regex.Pattern;

/** Final delivery guard, not a relevance oracle. Detects only an exact stale previous long answer. */
public final class StaleReplyGuard {
    private static final Pattern REPEAT_REQUEST=Pattern.compile(
            "^(?:salve )?(?:por favor )?(?:repite(?:lo|la|me)?|repitemelo|dilo otra vez|dimelo otra vez"
            + "|vuelve a decir(?:lo|me)?|copia(?:me)?|lee de nuevo|recita(?:me)?|otra vez lo mismo"
            + "|puedes repetir(?:lo|me)?|podrias repetir(?:lo|me)?)\\b.*");
    private StaleReplyGuard() {}

    public static boolean rejects(String input,String answer,List<ChatMessage> history) {
        if(input==null||answer==null||history==null||history.size()<3) return false;
        String current=TurnThought.key(input);
        if(current.isEmpty()||REPEAT_REQUEST.matcher(current).matches()
                ||ReplyStyle.normalize(answer).length()<80) return false;
        // Only use the immediate previous answered turn, not arbitrarily similar older text.
        // The current user message must be present in the actual conversation snapshot.
        int n=history.size();
        ChatMessage now=history.get(n-1),previousAnswer=history.get(n-2),previousUser=history.get(n-3);
        if(now.getRole()!=ChatMessage.Role.USER||!current.equals(TurnThought.key(now.getContent()))
                ||previousAnswer.getRole()!=ChatMessage.Role.ASSISTANT||previousUser.getRole()!=ChatMessage.Role.USER)
            return false;
        if(TurnThought.same(current,TurnThought.key(previousUser.getContent()))) return false;
        return ReplyStyle.repeats(answer,java.util.Collections.singletonList(previousAnswer.getContent()));
    }
}
