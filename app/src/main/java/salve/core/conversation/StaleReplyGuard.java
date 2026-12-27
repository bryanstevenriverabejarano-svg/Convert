package salve.core.conversation;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * Final conservative guard for a verbatim resend of the immediately previous answer to
 * a clearly different explicit question. Not a general semantic relevance classifier.
 */
public final class StaleReplyGuard {
    private StaleReplyGuard() { }

    private static final Pattern REPEAT_OR_REFERENCE = Pattern.compile(
            "\\b(?:repite|repiteme|repetir|otra vez|de nuevo|lo mismo|misma pregunta|anterior|"
            + "lo que dijiste|dijiste|confirmas|segur[oa]|en otras palabras|explicalo|aclaralo|"
            + "que quisiste decir|a que te referias|que significa eso|esa respuesta|eso|esa|ese|esas|esos|aclarame|explicame eso)\\b");
    private static final Set<String> COMMON = new HashSet<>(Arrays.asList(
            "una","uno","unos","unas","dos","tres","el","la","los","las","de","del","al","en","un","que","como",
            "cual","quien","cuando","donde","cuanto","por","porque","para","si","no","y","o","es","son","era",
            "ha","hay","se","lo","le","te","me","mi","mis","tu","tus","su","sus","yo","el","ella","ellos","ellas",
            "eso","ese","esa","este","esta","estas","estos","sin","con","sobre","pero","tambien","asi","entre",
            "hoy","ahora","hace","antes","despues","mismo","misma","mas","menos","puedes","podrias","puedo",
            "responde","respuesta","pregunta","dime","explica","frase","frases","oracion","oraciones","breve",
            "brevemente","solo","conversemos","salve","bryan","bien"));

    public static boolean exactUnrelatedEcho(String input, String reply, List<ChatMessage> history) {
        if (input == null || reply == null || history == null || history.size() < 3) return false;
        String q = FastText.foldWords(input);
        if (!q.contains("?") || REPEAT_OR_REFERENCE.matcher(q).find()) return false;
        // Only the immediately preceding complete exchange is eligible. If history has been
        // edited or another turn intervened, do not infer which previous question a reply answered.
        int last = history.size() - 1;
        ChatMessage current = history.get(last);
        if (current.getRole() != ChatMessage.Role.USER || !input.equals(current.getContent())) return false;
        ChatMessage previousAnswer = history.get(last - 1);
        ChatMessage previousQuestion = history.get(last - 2);
        if (previousAnswer.getRole() != ChatMessage.Role.ASSISTANT
                || previousQuestion.getRole() != ChatMessage.Role.USER) return false;
        String normalized = ReplyStyle.normalize(reply);
        if (normalized.length() < 80 || ReplyStyle.sentences(reply).size() < 2
                || !normalized.equals(ReplyStyle.normalize(previousAnswer.getContent()))) return false;
        if (TurnThought.same(TurnThought.key(input), TurnThought.key(previousQuestion.getContent()))) return false;

        Set<String> now = words(input);
        Set<String> oldQuestion = words(previousQuestion.getContent());
        Set<String> oldAnswer = words(reply);
        if (now.size() < 3 || oldQuestion.size() < 3) return false;
        // The repeated text must carry at least two actual terms of the former topic.
        // Any salient overlap with the new question makes the case uncertain: preserve it.
        Set<String> anchors = new HashSet<>(oldQuestion);
        anchors.retainAll(oldAnswer);
        if (anchors.size() < 2) return false;
        return java.util.Collections.disjoint(now, oldQuestion)
                && java.util.Collections.disjoint(now, oldAnswer);
    }

    private static Set<String> words(String value) {
        Set<String> result = new HashSet<>();
        for (String word : FastText.foldWords(value).split("[^\\p{L}\\p{N}]+"))
            if (word.length() > 2 && !COMMON.contains(word)) result.add(word);
        return result;
    }
}
