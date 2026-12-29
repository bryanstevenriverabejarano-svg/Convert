package salve.core.memory;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import salve.core.text.FastText;

/** Bounded multi-term evidence ranking, not a truth classifier or entity resolver. */
public final class MemoryEvidenceRanker {
    public static final int MAX_CANDIDATES = 32;
    public static final int MAX_EXPANDED_CANDIDATES = 56;
    /** Bound kept in the pure ranker, independent of the optional local feedback store. */
    public static final double MAX_PRACTICE_BONUS = .08;
    public static final class Candidate {
        public final int id;
        public final String text;
        public final long timestamp;
        /** 0..1 de {@link MemorySalience#score}: desempata a igualdad de parecido. */
        public final double salience;
        /** Optional bounded local feedback, never a relevance score or a new candidate. */
        public final double practiceBonus;
        public Candidate(int id, String text, long timestamp) { this(id, text, timestamp, 0); }
        public Candidate(int id, String text, long timestamp, double salience) {
            this(id, text, timestamp, salience, 0);
        }
        public Candidate(int id, String text, long timestamp, double salience, double practiceBonus) {
            this.id = id; this.text = text == null ? "" : text; this.timestamp = timestamp; this.salience = salience;
            this.practiceBonus = Double.isFinite(practiceBonus)
                    ? Math.max(0, Math.min(MAX_PRACTICE_BONUS, practiceBonus)) : 0;
        }
    }
    private MemoryEvidenceRanker() {}

    /** Group coverage first, exact vocabulary second; opposing statements remain separate. */
    public static List<Integer> rankExpanded(List<Candidate> candidates, MemorySearchQuery query, int limit) {
        return rankExpanded(candidates, query, limit, MemorySalience.When.ANY);
    }

    /**
     * Primero el parecido con la pregunta (temas y palabras exactas); a igualdad, si pide algo
     * reciente o antiguo manda la fecha, después lo que más le importó y por último lo más nuevo.
     */
    public static List<Integer> rankExpanded(List<Candidate> candidates, MemorySearchQuery query, int limit,
                                             MemorySalience.When when) {
        if (candidates == null || candidates.size() > MAX_EXPANDED_CANDIDATES
                || query == null || limit < 0 || limit > 4) throw new IllegalArgumentException("Evidence budget exceeded");
        List<Scored> unique = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        for (Candidate candidate : candidates) if (candidate != null && seen.add(candidate.id)) {
            String text = candidate.text.substring(0, Math.min(candidate.text.length(), 64_000));
            Set<String> words = new HashSet<>(java.util.Arrays.asList(normalize(text).split("[^\\p{L}0-9]+")));
            int groups = 0, exact = 0;
            for (List<String> group : query.groups())
                for (String term : group) if (words.contains(term)) { groups++; break; }
            for (String term : query.terms()) if (words.contains(term)) exact++;
            unique.add(new Scored(candidate, groups, exact, words));
        }
        Comparator<Scored> order = Comparator.<Scored>comparingInt(c -> c.groups).reversed()
                .thenComparing(Comparator.comparingInt((Scored c) -> c.exact).reversed());
        if (when == MemorySalience.When.RECENT)
            order = order.thenComparing(Comparator.comparingLong((Scored c) -> c.record.timestamp).reversed());
        else if (when == MemorySalience.When.OLD)
            order = order.thenComparing(Comparator.comparingLong((Scored c) -> c.record.timestamp <= 0 ? Long.MAX_VALUE : c.record.timestamp));
        // Positive reviews may only be a small tie-breaker after lexical
        // coverage/exact phrase relevance and explicit chronology. Partial
        // candidates never receive a review boost merely for being familiar.
        int fullGroups = query.groups().size(), fullTerms = query.terms().size();
        unique.sort(order
                .thenComparing(Comparator.comparingDouble((Scored c) ->
                        reviewedSalience(c, fullGroups, fullTerms)).reversed())
                .thenComparing(Comparator.comparingLong((Scored c) -> c.record.timestamp).reversed())
                .thenComparingInt(c -> c.record.id));
        List<Integer> result = new ArrayList<>();
        // Reserve at most one candidate for each explicit subject, if it exists.
        // A stored question is useful history, but prefer a statement to answer a named-topic query.
        Set<String> covered=new HashSet<>();
        for(String anchor:query.anchors()){
            if(result.size()>=limit||covered.contains(anchor))continue;
            Scored fallback=null,chosen=null;
            for(Scored c:unique){
                if(c.groups<=0||!c.words.contains(anchor)||result.contains(c.record.id))continue;
                if(fallback==null)fallback=c;
                if(!isQuestion(c.record.text)){chosen=c;break;}
            }
            if(chosen==null)chosen=fallback;
            if(chosen!=null){result.add(chosen.record.id);for(String t:query.anchors())if(chosen.words.contains(t))covered.add(t);}
        }
        for (Scored candidate : unique) {
            if (result.size() == limit) break;
            if (candidate.groups > 0 && !result.contains(candidate.record.id)) result.add(candidate.record.id);
        }
        return result;
    }
    private static double reviewedSalience(Scored c, int groups, int terms) {
        double base = c.record.salience;
        if (groups <= 0 || terms <= 0 || c.groups != groups || c.exact != terms
                || c.record.practiceBonus <= 0 || !Double.isFinite(base) || base >= 1.0) return base;
        return Math.min(1.0, base + c.record.practiceBonus);
    }
    private static final class Scored {
        final Candidate record;
        final int groups, exact;
        final Set<String> words;
        Scored(Candidate record, int groups, int exact, Set<String> words) { this.record = record; this.groups = groups; this.exact = exact; this.words=words; }
    }

    static boolean isQuestion(String text){
        if(text==null)return false;
        String s=normalize(text).trim();
        return text.indexOf('?')>=0||s.matches("^(?:compara|dime|recuerdas|sabes|what|which|who|compare)\\b.*");
    }

    /** Coverage first, recency only as a tie breaker. Keeps contradictory evidence distinct. */
    public static List<Integer> rank(List<Candidate> candidates, List<String> queryTerms, int limit) {
        if (candidates == null || candidates.size() > MAX_CANDIDATES || queryTerms == null
                || queryTerms.size() > 12 || limit < 0 || limit > MAX_CANDIDATES)
            throw new IllegalArgumentException("Evidence budget exceeded");
        Set<String> terms = new HashSet<>();
        for (String term : queryTerms) {
            String normalized = normalize(term);
            if (!normalized.isEmpty()) terms.add(normalized);
        }
        List<Candidate> unique = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        for (Candidate candidate : candidates)
            if (candidate != null && seen.add(candidate.id)) unique.add(candidate);
        unique.sort(Comparator.<Candidate>comparingInt(c -> coverage(c.text, terms)).reversed()
                .thenComparing(Comparator.comparingLong((Candidate c) -> c.timestamp).reversed())
                .thenComparingInt(c -> c.id));
        List<Integer> result = new ArrayList<>();
        for (Candidate candidate : unique) {
            if (result.size() == limit) break;
            if (coverage(candidate.text, terms) > 0) result.add(candidate.id);
        }
        return result;
    }
    private static int coverage(String text, Set<String> terms) {
        String normalized = normalize(text.length() > 64_000 ? text.substring(0, 64_000) : text);
        int score = 0;
        for (String term : terms) {
            int at = -1;
            while ((at = normalized.indexOf(term, at + 1)) >= 0) {
                int end = at + term.length();
                if ((at == 0 || !Character.isLetterOrDigit(normalized.charAt(at - 1)))
                        && (end == normalized.length() || !Character.isLetterOrDigit(normalized.charAt(end)))) {
                    score++; break;
                }
            }
        }
        return score;
    }
    private static String normalize(String value) {
        return FastText.foldWords(value);
    }
}
