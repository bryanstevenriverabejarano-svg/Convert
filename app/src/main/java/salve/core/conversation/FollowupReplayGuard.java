package salve.core.conversation;

import java.util.List;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * Detects a narrow delivery failure after the normal bounded review: the
 * final text is an exact replay of the preceding answer, although the user
 * explicitly requested a different, forward step in the same discussion.
 *
 * Not a semantic correctness classifier. No extra inference, new data
 * acquisition or persistence; explicit repeats and creative routes are
 * handled elsewhere.
 */
public final class FollowupReplayGuard {
    private FollowupReplayGuard() { }

    private static final Pattern PROGRESS = Pattern.compile(
            "\\b(?:ahora|siguiendo|continuando|ademas|siguiente paso|a continuacion|profundiza\\p{L}*|amplia\\p{L}*|otro enfoque|otro ejemplo|nueva propuesta|proximo paso)\\b");
    private static final Pattern DEMAND = Pattern.compile(
            "\\b(?:propon\\p{L}*|propong\\p{L}*|disen\\p{L}*|planific\\p{L}*|plane\\p{L}*|organiz\\p{L}*|experiment\\p{L}*|comprueb\\p{L}*|comprob\\p{L}*|verific\\p{L}*|evalu\\p{L}*|detall\\p{L}*|explic\\p{L}*|m[eé]d\\p{L}*|medi\\p{L}*|contrast\\p{L}*|compara\\p{L}*|analiz\\p{L}*)\\b");
    private static final Pattern REPEAT = Pattern.compile(
            "\\b(?:repite\\p{L}*|repit\\p{L}*|repet\\p{L}*|reenvia\\p{L}*|otra vez|de nuevo|exactamente lo mismo|mismo texto|misma respuesta|sin cambiar|vuelve a decir|vuelve a mostrar|tal cual|literalmente)\\b");

    /**
     * Requires an ordinary, intact USER/ASSISTANT/USER suffix with the current
     * request already recorded. Missing/evicted/ambiguous history is not proof.
     */
    public static boolean replayed(String input, String finalReply, List<ChatMessage> history) {
        if (input == null || finalReply == null || history == null || history.size() < 3
                || input.length() > 1600 || finalReply.length() > 12000) return false;
        String q = FastText.foldWords(input);
        if (!PROGRESS.matcher(q).find() || !DEMAND.matcher(q).find() || REPEAT.matcher(q).find()) return false;
        ChatMessage current = history.get(history.size() - 1);
        ChatMessage priorReply = history.get(history.size() - 2);
        ChatMessage priorInput = history.get(history.size() - 3);
        if (current.getRole() != ChatMessage.Role.USER
                || priorReply.getRole() != ChatMessage.Role.ASSISTANT
                || priorInput.getRole() != ChatMessage.Role.USER
                || !FastText.foldWords(current.getContent()).equals(q)
                || FastText.foldWords(priorInput.getContent()).equals(q)) return false;
        String answer = ReplyStyle.normalize(finalReply);
        return answer.length() >= 40 && answer.equals(ReplyStyle.normalize(priorReply.getContent()));
    }

    /** Technical failure message, never a fabricated answer to the new demand. */
    public static String failureMessage() {
        return "He repetido mi respuesta anterior y no he logrado desarrollar el nuevo paso que me pediste.";
    }
}
