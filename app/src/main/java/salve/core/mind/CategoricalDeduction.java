package salve.core.mind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * Pure, bounded categorical deduction contract. No memory, world knowledge, model or dispatch.
 * Only an unambiguous three-term, two-premise exercise can be formalized. A future caller
 * may pass a typed proposal, but it must equal the literal controller formalization.
 */
public final class CategoricalDeduction {
    public enum Quantifier { ALL, NONE, SOME, SOME_NOT }
    public enum Outcome { ENTAILED, REFUTED, UNDETERMINED, INCONSISTENT }
    public enum QueryKind { NECESSITY, POSSIBILITY }
    public static final class Clause {
        public final String subject, predicate;
        public final Quantifier quantifier;
        public Clause(String subject, String predicate, Quantifier quantifier) {
            this.subject = subject; this.predicate = predicate; this.quantifier = quantifier;
        }
        private boolean same(Clause other) {
            return other != null && quantifier == other.quantifier
                    && subject.equals(other.subject) && predicate.equals(other.predicate);
        }
    }
    public static final class Form {
        public final Clause premise1, premise2, query;
        public final QueryKind kind;
        private Form(Clause a, Clause b, Clause q) {
            this(a,b,q,QueryKind.NECESSITY);
        }
        // Only a package-local literal parser can create the extended form.
        Form(Clause a, Clause b, Clause q, QueryKind kind) {
            premise1 = a; premise2 = b; query = q; this.kind=kind;
        }
    }
    public static final class Receipt {
        public final Outcome outcome;
        public final List<String> terms;
        // An integer bitmask indicates occupied regions; bit index = 3-term membership mask.
        // Zero means no compatible witness. Both nonzero means underdetermined.
        public final int trueWitness, falseWitness;
        private Receipt(Outcome outcome, List<String> terms, int yes, int no) {
            this.outcome = outcome; this.terms = Collections.unmodifiableList(new ArrayList<>(terms));
            trueWitness = yes; falseWitness = no;
        }
    }
    private static final String QUANT = "(?:todos los|todas las|algunos|algunas|ninguno de los|ninguna de las)";
    private static final String TERM = "[\\p{L}]{1,32}";
    private static final String CLAUSE = QUANT + " " + TERM + " (?:no )?(?:son|es|tienen|tiene) " + TERM;
    private static final Pattern TASK = Pattern.compile("^(" + CLAUSE + ")(?: y |; |\\. )(" + CLAUSE
            + ")\\. ¿?(?:se deduce necesariamente|se sigue necesariamente|es necesariamente cierto) que (" + CLAUSE
            + ")\\?(?: (?:una frase(?: con el motivo)?|explica el motivo|justifica tu respuesta)\\.?)?$");
    private static final Pattern STATEMENT = Pattern.compile("^(" + QUANT + ") (" + TERM
            + ") (no )?(son|es|tienen|tiene) (" + TERM + ")$");
    private static final Pattern AMBIGUOUS = Pattern.compile("^(?:ellos|ellas|estos|estas|esos|esas|otros|otras|alguno|alguna|nadie|nada|todo|todos|ninguno|ninguna|algo|solo|siempre|nunca|jamás|jamas|algunos|algunas|ambos|ambas)$");

    private CategoricalDeduction() { }

    private static Clause clause(String text) {
        Matcher m = STATEMENT.matcher(text);
        if (!m.matches() || AMBIGUOUS.matcher(m.group(2)).matches() || AMBIGUOUS.matcher(m.group(5)).matches()) return null;
        String subject = m.group(2), predicate = m.group(5), verb = m.group(4);
        boolean negated = m.group(3) != null;
        Quantifier q;
        if (m.group(1).startsWith("todos") || m.group(1).startsWith("todas"))
            // "Todos no ..." has ambiguous scope; do not silently read it as NONE.
            q = negated ? null : Quantifier.ALL;
        else if (m.group(1).startsWith("ningun"))
            q = negated ? null : Quantifier.NONE;
        else q = negated ? Quantifier.SOME_NOT : Quantifier.SOME;
        // Property "tienen X" and membership "son X" are different terms.
        if (verb.startsWith("tien")) predicate = "tener:" + predicate;
        return q == null || subject.equals(predicate) ? null : new Clause(subject, predicate, q);
    }

    /** Null = outside the narrow literal grammar; never infer or repair missing terms. */
    public static Form parse(String input) {
        if (input == null) return null;
        String q = FastText.collapseSpaces(input.toLowerCase(java.util.Locale.ROOT)).trim();
        if (q.length() > 350) return ExplicitDeductionGrounding.parseForm(input);
        Matcher m = TASK.matcher(q);
        if (!m.matches()) return ExplicitDeductionGrounding.parseForm(input);
        Clause a = clause(m.group(1)), b = clause(m.group(2)), c = clause(m.group(3));
        if (a == null || b == null || c == null) return null;
        List<String> terms = terms(a,b,c);
        if (terms.size() != 3) return null;
        // Do not collapse distinct terms by accent folding, nor interpret inconsistent spellings.
        java.util.Set<String> folded = new java.util.HashSet<>();
        for (String term : terms) if (!folded.add(FastText.fold(term))) return null;
        return new Form(a,b,c);
    }

    private static List<String> terms(Clause... clauses) {
        List<String> terms = new ArrayList<>();
        for (Clause c : clauses) {
            if (!terms.contains(c.subject)) terms.add(c.subject);
            if (!terms.contains(c.predicate)) terms.add(c.predicate);
        }
        return terms;
    }

    private static DeductionOracle.Statement statement(Clause c, List<String> terms) {
        return new DeductionOracle.Statement(terms.indexOf(c.subject), terms.indexOf(c.predicate),
                DeductionOracle.Relation.valueOf(c.quantifier.name()));
    }

    /** A model-proposed formalization is data, never authority. No proposal repair or guess. */
    public static Receipt verify(String original, Clause p1, Clause p2, Clause query) {
        Form literal = parse(original);
        if (literal == null || !literal.premise1.same(p1) || !literal.premise2.same(p2) || !literal.query.same(query))
            return null;
        List<String> terms = terms(literal.premise1,literal.premise2,literal.query);
        DeductionOracle.Statement[] premises = {statement(p1,terms),statement(p2,terms)};
        DeductionOracle.Statement conclusion = statement(query,terms);
        int classification = DeductionOracle.classify(premises,conclusion);
        int yes = 0, no = 0;
        for (int world = 1; world < 256; world++) {
            if (!premises[0].holds(world) || !premises[1].holds(world)) continue;
            if (conclusion.holds(world)) { if (yes == 0) yes = world; }
            else if (no == 0) no = world;
        }
        Outcome result;
        switch (classification) {
            case 1: result = Outcome.ENTAILED; break;
            case 2: result = Outcome.REFUTED; break;
            case 3: result = Outcome.UNDETERMINED; break;
            default: result = Outcome.INCONSISTENT;
        }
        return new Receipt(result,terms,yes,no);
    }
}
