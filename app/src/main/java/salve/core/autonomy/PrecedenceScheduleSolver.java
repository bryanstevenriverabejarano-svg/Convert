package salve.core.autonomy;

import java.util.Arrays;
import java.util.function.BooleanSupplier;

/** Bounded scheduling of non-preemptive tasks on identical workers with a precedence DAG. */
public final class PrecedenceScheduleSolver {
    public static final int MAX_TASKS = 10, MAX_WORKERS = 8, MAX_NODES = 200_000;
    private static final int MAX_DURATION = 10_000;
    private PrecedenceScheduleSolver() {}

    public static final class Result {
        public final int makespan, lowerBound, explored;
        public final boolean optimal;
        private final int[] start, worker;
        Result(int makespan, int lowerBound, int explored, boolean optimal, int[] start, int[] worker) {
            this.makespan = makespan; this.lowerBound = lowerBound; this.explored = explored; this.optimal = optimal;
            this.start = start.clone(); this.worker = worker.clone();
        }
        public int[] starts() { return start.clone(); }
        public int[] workers() { return worker.clone(); }
    }

    /** prerequisites[i] has bit j set iff j must finish before i begins. */
    public static Result solve(int[] duration, int[] prerequisites, int workers, int nodeBudget, BooleanSupplier cancelled) {
        validate(duration, prerequisites, workers);
        if (nodeBudget < 1 || nodeBudget > MAX_NODES) throw new IllegalArgumentException("Invalid search budget");
        Search s = new Search(duration.clone(), prerequisites.clone(), Math.min(workers, duration.length), nodeBudget,
                cancelled == null ? () -> false : cancelled);
        s.seed();
        if (s.best > s.lower) s.visit(0, 0);
        Result result = new Result(s.best, s.lower, s.nodes, s.best == s.lower || !s.exhausted, s.bestStart, s.bestWorker);
        if (!verify(duration, prerequisites, workers, result.starts(), result.workers(), result.makespan))
            throw new IllegalStateException("Independent schedule verification failed");
        return result;
    }

    private static void validate(int[] d, int[] deps, int workers) {
        if (d == null || deps == null || d.length < 1 || d.length > MAX_TASKS || d.length != deps.length
                || workers < 1 || workers > MAX_WORKERS) throw new IllegalArgumentException("Invalid scheduling dimensions");
        int all = (1 << d.length) - 1;
        for (int i = 0; i < d.length; i++) {
            if (d[i] < 1 || d[i] > MAX_DURATION || (deps[i] & ~all) != 0 || (deps[i] & (1 << i)) != 0)
                throw new IllegalArgumentException("Invalid task or prerequisite");
        }
        int done = 0;
        while (done != all) {
            int before = done;
            for (int i = 0; i < d.length; i++)
                if ((deps[i] & ~done) == 0) done |= 1 << i;
            if (before == done) throw new IllegalArgumentException("Cyclic prerequisites");
        }
    }

    public static boolean verify(int[] d, int[] deps, int workers, int[] start, int[] assigned, int makespan) {
        try { validate(d, deps, workers); } catch (IllegalArgumentException invalid) { return false; }
        if (start == null || assigned == null || start.length != d.length || assigned.length != d.length || makespan < 1)
            return false;
        int actual = 0;
        for (int i = 0; i < d.length; i++) {
            if (start[i] < 0 || assigned[i] < 0 || assigned[i] >= workers || start[i] > makespan - d[i]) return false;
            actual = Math.max(actual, start[i] + d[i]);
            for (int j = 0; j < d.length; j++) {
                if ((deps[i] & (1 << j)) != 0 && ((long)start[j] + d[j]) > start[i]) return false;
                if (i < j && assigned[i] == assigned[j] && start[i] < (long) start[j] + d[j]
                        && start[j] < (long) start[i] + d[i]) return false;
            }
        }
        return actual == makespan;
    }

    private static final class Search {
        final int[] d, deps, critical, start, worker, free, end;
        final int n, all, budget, lower;
        final BooleanSupplier stop;
        int[] bestStart, bestWorker;
        int best = Integer.MAX_VALUE, nodes;
        boolean exhausted;
        Search(int[] duration, int[] prerequisites, int m, int budget, BooleanSupplier stop) {
            d = duration; deps = prerequisites; n = d.length; all = (1 << n) - 1; this.budget = budget; this.stop = stop;
            critical = new int[n]; start = new int[n]; worker = new int[n]; end = new int[n]; free = new int[m];
            int path = 0, work = 0;
            for (int i = 0; i < n; i++) { path = Math.max(path, critical(i)); work += d[i]; }
            lower = Math.max(path, (work + m - 1) / m);
        }
        int critical(int i) {
            if (critical[i] != 0) return critical[i];
            int successor = 0;
            for (int j = 0; j < n; j++) if ((deps[j] & (1 << i)) != 0)
                successor = Math.max(successor, critical(j));
            return critical[i] = d[i] + successor;
        }
        int release(int i) {
            int r = 0;
            for (int j = 0; j < n; j++) if ((deps[i] & (1 << j)) != 0) r = Math.max(r, end[j]);
            return r;
        }
        void seed() {
            int done = 0, max = 0;
            while (done != all) {
                int chosen = -1;
                for (int i = 0; i < n; i++) if ((done & (1 << i)) == 0 && (deps[i] & ~done) == 0
                        && (chosen < 0 || critical[i] > critical[chosen])) chosen = i;
                int m = 0;
                for (int j = 1; j < free.length; j++) if (free[j] < free[m]) m = j;
                int st = Math.max(free[m], release(chosen));
                start[chosen] = st; worker[chosen] = m; end[chosen] = free[m] = st + d[chosen];
                max = Math.max(max, end[chosen]); done |= 1 << chosen;
            }
            best = max; bestStart = start.clone(); bestWorker = worker.clone();
            Arrays.fill(free, 0); Arrays.fill(end, 0);
        }
        void visit(int done, int max) {
            if (best == lower || exhausted) return;
            if (stop.getAsBoolean() || nodes >= budget) { exhausted = true; return; }
            nodes++;
            if (max >= best) return;
            if (done == all) { best = max; bestStart = start.clone(); bestWorker = worker.clone(); return; }
            // Every feasible schedule can be topologically ordered by precedence and worker order.
            // Earliest starts for a fixed order are never worse; explore all ready tasks and worker assignments.
            for (int i = 0; i < n; i++) if ((done & (1 << i)) == 0 && (deps[i] & ~done) == 0) {
                int r = release(i);
                for (int m = 0; m < free.length; m++) {
                    boolean symmetric = false;
                    for (int j = 0; j < m; j++) if (free[j] == free[m]) { symmetric = true; break; }
                    if (symmetric) continue;
                    int st = Math.max(free[m], r), finish = st + d[i];
                    if (finish >= best || st + critical[i] >= best) continue;
                    int before = free[m];
                    free[m] = end[i] = finish; start[i] = st; worker[i] = m;
                    visit(done | (1 << i), Math.max(max, finish));
                    free[m] = before; end[i] = 0;
                    if (best == lower || exhausted) return;
                }
            }
        }
    }
}
