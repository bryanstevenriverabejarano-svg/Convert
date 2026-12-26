package salve.core.research;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Conservative lexical grounding: an autonomous rewrite cannot replace the actual user topic.
 * This is a gate, not a relevance score or a claim that a search found evidence.
 */
final class ResearchQueryGrounding {
    private static final Pattern WORDS = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Set<String> STOP = new HashSet<>(Arrays.asList(
            "a","al","ante","bajo","con","contra","de","del","desde","durante","en","entre","hacia","hasta",
            "para","por","segun","sin","sobre","tras","el","la","los","las","lo","un","una","unos","unas",
            "y","e","o","u","que","como","cual","cuales","quien","cuando","donde","cuanto","cuantos",
            "es","son","era","esta","estan","estar","ser","hay","tiene","tienen","se","su","sus",
            "mi","mis","tu","tus","nos","nosotros","yo","te","me","muy","mas","menos","mismo","misma",
            "mismos","mismas","casi","siempre","tambien","solo","si","no","puede","puedes","podrias",
            "investiga","investigar","investigame","busca","buscar","buscame","consulta","dime","explica",
            "internet","web","google","porfavor","favor","quiero","saber","necesito",
            "contrasta","compara","verifica","fuente","fuentes","fiable","fiables",
            "a","an","the","of","from","in","on","to","for","and","or","with","why","how","what","is","are","do","does"));

    private ResearchQueryGrounding() {}

    static boolean accepts(String question, String subject, List<String> queries) {
        if (question == null || subject == null || queries == null || queries.isEmpty()) return false;
        // Only the first substantive clause sets the topic; subsequent instructions
        // ("contrast two sources", "look at an image") are objectives, not the topic itself.
        String topic = ResearchConversation.lookupQuery(question).split("[.!?;\\n]", 2)[0].trim();
        Set<String> anchors = terms(topic);
        if (anchors.isEmpty()) {
            // A word like "desde" may itself be the topic of an explicit dictionary request.
            // Permit ONLY an exact one-word topic, never a stopword picked out of a longer question.
            String literal = ResearchIntent.normalized(topic);
            if (!literal.matches("[\\p{L}\\p{N}]+") || !literal.equals(ResearchIntent.normalized(subject))) return false;
            return queries.size() == 1 && literal.equals(ResearchIntent.normalized(queries.get(0)));
        }
        Set<String> subjectAnchors = terms(subject);
        subjectAnchors.retainAll(anchors);
        if (subjectAnchors.isEmpty()) return false;
        for (String query : queries) {
            Set<String> q = terms(ResearchConversation.stripFillers(salve.core.web.SearchEngine.cleanQuery(query)));
            if (q.isEmpty() || anchors.size() > 1 && q.size() < 2) return false;
            Set<String> matched = new HashSet<>(q);
            matched.retainAll(anchors);
            // Accept sensible semantic expansions anchored in the named subject,
            // or paraphrases that still preserve at least two literal topic words.
            Set<String> subjectMatches = new HashSet<>(q);
            subjectMatches.retainAll(subjectAnchors);
            if (subjectMatches.isEmpty() && matched.size() < Math.min(2, anchors.size())) return false;
        }
        return true;
    }

    /** A strong literal seed protects multi-concept questions even when the subject is just one word. */
    static boolean needsLiteralSeed(String question, List<String> queries) {
        String topic = ResearchConversation.lookupQuery(question).split("[.!?;\\n]", 2)[0].trim();
        Set<String> anchors = terms(topic);
        if (anchors.size() < 3) return false;
        for (String query : queries) {
            Set<String> matched = terms(query);
            matched.retainAll(anchors);
            if (matched.size() >= 2) return false;
        }
        return true;
    }

    /** Compact original keywords, in the order the user supplied, never invented by the model. */
    static String compactTopic(String topic) {
        Set<String> words = terms(topic);
        if (words.size() < 3) return "";
        StringBuilder out = new StringBuilder();
        for (String word : words) {
            if (out.length() + word.length() + 1 > 160) break;
            if (out.length() > 0) out.append(' ');
            out.append(word);
        }
        return out.toString();
    }

    static Set<String> terms(String text) {
        Set<String> words = new java.util.LinkedHashSet<>();
        for (String word : WORDS.split(ResearchIntent.normalized(text))) {
            if (word.length() > 1 && !STOP.contains(word)) words.add(word);
        }
        return words;
    }
}
