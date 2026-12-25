package salve.core.chess;

import java.util.List;
import java.util.Arrays;
import java.util.Random;

/**
 * Bounded online contextual reward learner for black. No opening book, material
 * values, tactical search, pretraining or speculative opponent play.
 * Only actual legal moves supply experience; initialized with neutral weights.
 */
public final class ChessLearning {
    private static final int SIZE = 120, FEATURES = 7, MAX_COUNT = 1_000_000_000;
    private static final String VERSION = "SALVE-CHESS-LEARNING-1";
    private final double[] weights = new double[SIZE];
    private final double[] trace = new double[SIZE];
    private int observations, captures, losses, wins, defeats, draws, last;
    private int[] pending;
    private int pendingCapture;

    private static int type(char p) { return "pnbrqk".indexOf(Character.toLowerCase(p)); }
    private static boolean side(char p, boolean white) {
        return p != '.' && Character.isUpperCase(p) == white;
    }
    private static int count(ChessGame game, boolean white) {
        int n = 0;
        for (int i = 0; i < 64; i++) if (side(game.piece(i), white)) n++;
        return n;
    }
    private static int threatened(ChessGame game, boolean white) {
        int n = 0;
        for (int i = 0; i < 64; i++)
            if (side(game.piece(i), white) && game.attacked(i, !white)) n++;
        return Math.min(n, 5);
    }
    /** Geometry and piece categories are observations, not prescribed values. */
    static int[] features(ChessGame before, String move) {
        int from = ChessGame.square(move.substring(0,2)), to = ChessGame.square(move.substring(2,4));
        ChessGame after = before.candidate(move);
        int mover = type(before.piece(from));
        int taken = type(before.piece(to));
        if (taken < 0 && count(after, true) < count(before, true)) taken = 0; // en passant
        return new int[] {mover, 6 + to, 70 + 2*mover + (after.attacked(to, true) ? 1 : 0),
                82 + taken + 1, 89 + threatened(after, false), 95 + threatened(after, true),
                101 + 2*mover + (before.attacked(from, true) ? 1 : 0)};
    }
    private double value(int[] context) {
        double sum = 0;
        for (int id : context) sum += weights[id];
        return sum / context.length;
    }
    double score(ChessGame before, String move) { return value(features(before, move)); }

    /** At most one scan of legal candidates, 15% exploration, random ties. */
    public String choose(ChessGame board, Random random) {
        return choose(board, random, null);
    }
    public String choose(ChessGame board, Random random, ChessExperience.Memory memory) {
        if (board.whiteToMove() || !board.result().isEmpty()) return null;
        List<String> legal = board.legalMoves();
        if (random.nextDouble() < .15) return legal.get(random.nextInt(legal.size()));
        double best = Double.NEGATIVE_INFINITY;
        String chosen = null;
        int ties = 0;
        for (String m : legal) {
            double value = score(board, m) + (memory == null ? 0 : memory.recall(board,m,false).score);
            if (value > best + 1e-10) { best = value; chosen = m; ties = 1; }
            else if (Math.abs(value-best) <= 1e-10 && random.nextInt(++ties) == 0) chosen = m;
        }
        return chosen;
    }
    /** Apply exactly the selected legal move, not a predicted reply. */
    public ChessGame black(ChessGame before, String move) {
        if (before.whiteToMove() || pending != null) throw new IllegalArgumentException("Turno de aprendizaje inválido.");
        ChessGame after = before.play(move);
        pending = features(before, move);
        pendingCapture = count(before, true) - count(after, true);
        if (!after.result().isEmpty()) observe(0, after);
        return after;
    }
    /** Reward the preceding black action only when the real human reply is recorded. */
    public ChessGame white(ChessGame before, String move) {
        if (!before.whiteToMove()) throw new IllegalArgumentException("No es el turno blanco.");
        ChessGame after = before.play(move);
        if (pending != null) observe(count(before, false) - count(after, false), after);
        return after;
    }
    private static int add(int old, int n) { return Math.min(MAX_COUNT, old + n); }
    private void observe(int lost, ChessGame actual) {
        int outcome = 0;
        if (!actual.result().isEmpty()) {
            if (actual.legalMoves().isEmpty() && actual.inCheck(actual.whiteToMove())) {
                if (actual.whiteToMove()) { wins = add(wins,1); outcome = 4; }
                else { defeats = add(defeats,1); outcome = -4; }
            } else draws = add(draws,1);
        }
        captures = add(captures,pendingCapture); losses = add(losses,lost);
        last = pendingCapture - lost + outcome; observations = add(observations,1);
        double error = pendingCapture - lost - value(pending);
        for (int i = 0; i < SIZE; i++) trace[i] *= .65;
        for (int id : pending) {
            weights[id] = clamp(weights[id] + .20 * error);
            trace[id] = 1;
        }
        // Actual game result distributes credit over recent decisions, not a search.
        if (outcome != 0) for (int i = 0; i < SIZE; i++)
            weights[i] = clamp(weights[i] + .20 * outcome * trace[i]);
        pending = null; pendingCapture = 0;
        if (!actual.result().isEmpty()) clearPending();
    }
    private static double clamp(double value) { return Math.max(-4, Math.min(4, value)); }
    /** Drop unfinished feedback and recent credit when replacing the board. */
    public void clearPending() { pending = null; pendingCapture = 0; Arrays.fill(trace, 0); }
    public int observations() { return observations; }
    public String summary() {
        return "Aprendizaje local: " + observations + " jugadas evaluadas · " + captures
                + " capturas · " + losses + " pérdidas\nVictorias: " + wins + " · Derrotas: " + defeats
                + " · Tablas: " + draws + (observations == 0 ? "" : " · Última recompensa: " + last);
    }
    public String encode() {
        StringBuilder out = new StringBuilder(VERSION);
        for (int n : new int[]{observations,captures,losses,wins,defeats,draws,last,pendingCapture})
            out.append(',').append(n);
        for (double w : weights) out.append(',').append(w);
        for (double t : trace) out.append(',').append(t);
        if (pending != null) for (int id : pending) out.append(',').append(id);
        return out.toString();
    }
    public static ChessLearning decode(String raw) {
        if (raw == null) return new ChessLearning();
        if (raw.length() > 8192) throw new IllegalArgumentException("Aprendizaje demasiado grande.");
        String[] parts = raw.split(",", -1);
        if (!VERSION.equals(parts[0]) || (parts.length != 9+2*SIZE && parts.length != 9+2*SIZE+FEATURES))
            throw new IllegalArgumentException("Aprendizaje no válido.");
        ChessLearning p = new ChessLearning();
        int[] counts = new int[8];
        for (int i = 0; i < 8; i++) {
            counts[i] = Integer.parseInt(parts[1+i]);
            if (i < 6 && (counts[i] < 0 || counts[i] > MAX_COUNT))
                throw new IllegalArgumentException("Contador no válido.");
        }
        // Each recorded observation accounts for at most one capture, loss and terminal outcome.
        // At saturation the independently capped outcome counters need not sum to observations.
        if (counts[1] > counts[0] || counts[2] > counts[0]
                || (counts[0] < MAX_COUNT && (long)counts[3] + counts[4] + counts[5] > counts[0]))
            throw new IllegalArgumentException("Contadores de partidas incoherentes.");
        if (Math.abs((long)counts[6]) > 5 || counts[7] < 0 || counts[7] > 1)
            throw new IllegalArgumentException("Recompensa no válida.");
        p.observations=counts[0]; p.captures=counts[1]; p.losses=counts[2]; p.wins=counts[3];
        p.defeats=counts[4]; p.draws=counts[5]; p.last=counts[6]; p.pendingCapture=counts[7];
        for (int i=0; i<SIZE; i++) {
            double w = Double.parseDouble(parts[9+i]);
            if (Double.isNaN(w) || Double.isInfinite(w) || Math.abs(w)>4)
                throw new IllegalArgumentException("Peso no válido.");
            p.weights[i]=w;
            double t = Double.parseDouble(parts[9+SIZE+i]);
            if (Double.isNaN(t) || Double.isInfinite(t) || t<0 || t>1)
                throw new IllegalArgumentException("Traza no válida.");
            p.trace[i]=t;
        }
        if (parts.length > 9+2*SIZE) {
            int[] lo={0,6,70,82,89,95,101}, hi={5,69,81,88,94,100,112};
            p.pending = new int[FEATURES];
            for (int i=0; i<FEATURES; i++) {
                int id = Integer.parseInt(parts[9+2*SIZE+i]);
                if (id<lo[i] || id>hi[i]) throw new IllegalArgumentException("Contexto no válido.");
                p.pending[i]=id;
            }
        } else if (p.pendingCapture != 0) throw new IllegalArgumentException("Captura pendiente sin jugada.");
        return p;
    }
}
