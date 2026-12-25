package salve.core.mind;

import java.util.Random;

/**
 * Synthetic quantified deduction tasks. The model never receives the expected
 * answer. A finite-model oracle enumerates every possible occupancy of the
 * eight membership regions of three sets, including empty sets.
 */
final class DeductionOracle {
    enum Relation { ALL, NONE, SOME, SOME_NOT }

    static final class Statement {
        final int from, to;
        final Relation relation;
        Statement(int from, int to, Relation relation) {
            if (from < 0 || from > 2 || to < 0 || to > 2 || from == to || relation == null)
                throw new IllegalArgumentException("Invalid relation");
            this.from = from;
            this.to = to;
            this.relation = relation;
        }

        boolean holds(int world) {
            boolean both = false, onlyFrom = false;
            for (int region = 0; region < 8; region++) {
                if ((world & (1 << region)) == 0 || (region & (1 << from)) == 0) continue;
                if ((region & (1 << to)) == 0) onlyFrom = true;
                else both = true;
            }
            switch (relation) {
                case ALL: return !onlyFrom;
                case NONE: return !both;
                case SOME: return both;
                case SOME_NOT: return onlyFrom;
                default: throw new AssertionError(relation);
            }
        }

        String render(String[] names) {
            String a = "el grupo " + names[from], b = "el grupo " + names[to];
            switch (relation) {
                case ALL: return "Todo objeto que pertenece a " + a + " pertenece también a " + b + ".";
                case NONE: return "Ningún objeto de " + a + " pertenece a " + b + ".";
                case SOME: return "Existe al menos un objeto que pertenece a " + a + " y a " + b + ".";
                case SOME_NOT: return "Existe al menos un objeto de " + a + " que no pertenece a " + b + ".";
                default: throw new AssertionError(relation);
            }
        }
    }

    /** 0: inconsistent premises; 1: entailed; 2: refuted; 3: underdetermined. */
    static int classify(Statement[] premises, Statement conclusion) {
        boolean possibleTrue = false, possibleFalse = false;
        // A nonempty universe can have any nonempty collection of occupied regions.
        // Region 0 represents objects outside all three groups.
        for (int world = 1; world < 256; world++) {
            boolean valid = true;
            for (Statement premise : premises) {
                if (!premise.holds(world)) { valid = false; break; }
            }
            if (!valid) continue;
            if (conclusion.holds(world)) possibleTrue = true;
            else possibleFalse = true;
            if (possibleTrue && possibleFalse) return 3;
        }
        return possibleTrue ? 1 : possibleFalse ? 2 : 0;
    }

    static final class Case {
        final String question;
        final int expected;
        Case(String question, int expected) { this.question = question; this.expected = expected; }
    }

    private static Statement randomStatement(Random random) {
        int from = random.nextInt(3), to = (from + 1 + random.nextInt(2)) % 3;
        return new Statement(from, to, Relation.values()[random.nextInt(Relation.values().length)]);
    }

    /**
     * Reproducible, balanced cases: premises, symbols and relation directions vary.
     * The oracle, not the prompt template or the learner, assigns the answer.
     */
    static Case generate(int number) {
        if (number < 0 || number > 10000) throw new IllegalArgumentException("Invalid case number");
        Random random = new Random(0x5A17E320L ^ (number * 0x9E3779B9L));
        int target = 1 + number % 3;
        String[] names = {"L" + Integer.toString(random.nextInt(100000), 36),
                "M" + Integer.toString(random.nextInt(100000), 36),
                "N" + Integer.toString(random.nextInt(100000), 36)};
        // Reject inconsistent or redundant conclusions; no direct premise is the query.
        for (int attempt = 0; attempt < 512; attempt++) {
            Statement a = randomStatement(random), b = randomStatement(random), query = randomStatement(random);
            if (same(a, b) || same(a, query) || same(b, query)) continue;
            // Both premises must involve all three groups together, not a single pair.
            if ((1 << a.from | 1 << a.to | 1 << b.from | 1 << b.to) != 7) continue;
            // Avoid trivial one-premise examples when a two-premise proof or refutation is sought.
            if (target != 3 && (classify(new Statement[]{a}, query) != 3
                    || classify(new Statement[]{b}, query) != 3)) continue;
            Statement[] premises = {a, b};
            int answer = classify(premises, query);
            if (answer == target) return render(names, premises, query, answer);
        }
        // Guaranteed valid templates as a bounded fallback, still classified by the oracle.
        Statement[] premises;
        Statement query;
        if (target == 1) {
            premises = new Statement[]{new Statement(0, 1, Relation.ALL), new Statement(1, 2, Relation.ALL)};
            query = new Statement(0, 2, Relation.ALL);
        } else if (target == 2) {
            premises = new Statement[]{new Statement(0, 1, Relation.SOME), new Statement(1, 2, Relation.NONE)};
            query = new Statement(0, 2, Relation.ALL);
        } else {
            premises = new Statement[]{new Statement(0, 1, Relation.ALL), new Statement(1, 2, Relation.SOME)};
            query = new Statement(0, 2, Relation.SOME);
        }
        return render(names, premises, query, classify(premises, query));
    }

    private static boolean same(Statement a, Statement b) {
        return a.from == b.from && a.to == b.to && a.relation == b.relation;
    }

    private static Case render(String[] names, Statement[] premises, Statement query, int answer) {
        String question = "Los grupos pueden estar vacíos; no supongas que existen miembros sin una premisa existencial. "
                + "Premisas: " + premises[0].render(names) + " " + premises[1].render(names)
                + " Conclusión: " + query.render(names) + " Según las premisas, elige: "
                + "1 si la conclusión es necesariamente verdadera, 2 si es necesariamente falsa, "
                + "3 si ambas posibilidades son compatibles con las premisas.";
        return new Case(question, answer);
    }

    private DeductionOracle() {}
}
