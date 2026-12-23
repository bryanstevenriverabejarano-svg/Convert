package salve.core.chess;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Local, deterministic chess state. Saved games are replayed, never interpreted as code. */
public final class ChessGame {
    public static final int MAX_PLIES = 1024;
    private static final String INITIAL = "RNBQKBNRPPPPPPPP................................pppppppprnbqkbnr";
    private static final int WK = 1, WQ = 2, BK = 4, BQ = 8;
    private final char[] board;
    private final boolean white;
    private final int castles, ep, halfmove;
    private final List<String> moves;
    private final List<String> positions;

    private ChessGame(char[] board, boolean white, int castles, int ep, int halfmove,
                      List<String> moves, List<String> positions) {
        this.board = board; this.white = white; this.castles = castles; this.ep = ep; this.halfmove = halfmove;
        this.moves = moves; this.positions = positions;
    }
    public static ChessGame start() {
        ChessGame g = new ChessGame(INITIAL.toCharArray(), true, 15, -1, 0,
                Collections.emptyList(), Collections.emptyList());
        return new ChessGame(g.board, true, 15, -1, 0, g.moves, Collections.singletonList(g.key()));
    }
    public boolean whiteToMove() { return white; }
    public char piece(int square) { return square >= 0 && square < 64 ? board[square] : '.'; }
    public List<String> history() { return Collections.unmodifiableList(moves); }
    public static int square(String name) {
        if (name == null || !name.matches("[a-h][1-8]")) return -1;
        return name.charAt(0) - 'a' + 8 * (name.charAt(1) - '1');
    }
    public static String name(int square) {
        if (square < 0 || square >= 64) throw new IllegalArgumentException("Casilla inválida");
        return "" + (char)('a' + square % 8) + (char)('1' + square / 8);
    }
    private static boolean sameSide(char p, boolean side) { return p != '.' && Character.isUpperCase(p) == side; }
    private static int row(int i) { return i / 8; }
    private static int col(int i) { return i % 8; }
    private boolean clear(int from, int to) {
        int dx = Integer.compare(col(to), col(from)), dy = Integer.compare(row(to), row(from));
        for (int x = col(from) + dx, y = row(from) + dy; x != col(to) || y != row(to); x += dx, y += dy)
            if (board[y * 8 + x] != '.') return false;
        return true;
    }

    private boolean attacks(int from, int to) {
        int dx = col(to) - col(from), dy = row(to) - row(from);
        int x = Math.abs(dx), y = Math.abs(dy);
        if (from == to) return false;
        switch (Character.toLowerCase(board[from])) {
            case 'p': return x == 1 && dy == (Character.isUpperCase(board[from]) ? 1 : -1);
            case 'n': return x * y == 2;
            case 'k': return x <= 1 && y <= 1;
            case 'b': return x == y && clear(from, to);
            case 'r': return (x == 0 || y == 0) && clear(from, to);
            case 'q': return (x == y || x == 0 || y == 0) && clear(from, to);
            default: return false;
        }
    }
    private boolean attacked(int target, boolean byWhite) {
        for (int i = 0; i < 64; i++) if (sameSide(board[i], byWhite) && attacks(i, target)) return true;
        return false;
    }
    public boolean inCheck(boolean side) {
        char king = side ? 'K' : 'k';
        for (int i = 0; i < 64; i++) if (board[i] == king) return attacked(i, !side);
        return true;
    }

    private boolean pseudo(int from, int to, char promotion) {
        char p = board[from], target = board[to];
        if (from == to || !sameSide(p, white) || sameSide(target, white) || Character.toLowerCase(target) == 'k')
            return false;
        int dx = col(to) - col(from), dy = row(to) - row(from);
        int forward = white ? 1 : -1;
        char type = Character.toLowerCase(p);
        boolean promotes = type == 'p' && (row(to) == (white ? 7 : 0));
        if (promotes ? "qrbn".indexOf(promotion) < 0 : promotion != 0) return false;
        if (type == 'p') {
            if (dx == 0 && target == '.') {
                if (dy == forward) return true;
                return dy == 2 * forward && row(from) == (white ? 1 : 6) && board[from + forward * 8] == '.';
            }
            return Math.abs(dx) == 1 && dy == forward && (target != '.' ||
                    (to == ep && board[to - forward * 8] == (white ? 'p' : 'P')));
        }
        if (type == 'k' && dy == 0 && Math.abs(dx) == 2) {
            int home = white ? 4 : 60, bit = white ? (dx > 0 ? WK : WQ) : (dx > 0 ? BK : BQ);
            int rook = home + (dx > 0 ? 3 : -4), step = dx > 0 ? 1 : -1;
            if (from != home || (castles & bit) == 0 || board[rook] != (white ? 'R' : 'r')
                    || !clear(home, rook) || inCheck(white)) return false;
            // Check the traversed square with the king removed from its old square.
            char[] crossing = board.clone();
            crossing[home] = '.'; crossing[home + step] = p;
            return !new ChessGame(crossing, white, castles, ep, halfmove, moves, positions).inCheck(white);
        }
        return attacks(from, to);
    }
    private ChessGame next(int from, int to, char promotion) {
        char[] copy = board.clone();
        char p = copy[from], captured = copy[to];
        int rights = castles, nextEp = -1;
        int dx = col(to) - col(from);
        copy[from] = '.';
        if (Character.toLowerCase(p) == 'p') {
            if (to == ep && captured == '.' && dx != 0) {
                int victim = to - (white ? 8 : -8);
                captured = copy[victim]; copy[victim] = '.';
            }
            if (Math.abs(row(to) - row(from)) == 2) nextEp = (from + to) / 2;
        }
        if (p == 'K' || p == 'k') {
            rights &= white ? ~(WK | WQ) : ~(BK | BQ);
            if (Math.abs(dx) == 2) {
                int rook = from + (dx > 0 ? 3 : -4);
                copy[from + (dx > 0 ? 1 : -1)] = copy[rook]; copy[rook] = '.';
            }
        }
        if (from == 0 || to == 0) rights &= ~WQ;
        if (from == 7 || to == 7) rights &= ~WK;
        if (from == 56 || to == 56) rights &= ~BQ;
        if (from == 63 || to == 63) rights &= ~BK;
        copy[to] = promotion == 0 ? p : (white ? Character.toUpperCase(promotion) : promotion);
        int clock = Character.toLowerCase(p) == 'p' || captured != '.' ? 0 : halfmove + 1;
        return new ChessGame(copy, !white, rights, nextEp, clock, moves, positions);
    }
    private boolean legal(int from, int to, char promotion) {
        return pseudo(from, to, promotion) && !next(from, to, promotion).inCheck(white);
    }
    public List<String> legalMoves() {
        List<String> result = new ArrayList<>();
        for (int from = 0; from < 64; from++) if (sameSide(board[from], white))
            for (int to = 0; to < 64; to++) {
                if (Character.toLowerCase(board[from]) == 'p' && row(to) == (white ? 7 : 0)) {
                    for (char p : new char[]{'q','r','b','n'}) if (legal(from, to, p)) result.add(name(from) + name(to) + p);
                } else if (legal(from, to, (char)0)) result.add(name(from) + name(to));
            }
        return result;
    }
    private String key() {
        int availableEp = -1;
        // A non-capturable en passant square does not distinguish repeated positions.
        if (ep >= 0) for (int from = 0; from < 64; from++)
            if (sameSide(board[from], white) && Character.toLowerCase(board[from]) == 'p'
                    && Math.abs(col(ep) - col(from)) == 1 && legal(from, ep, (char)0)) { availableEp = ep; break; }
        return new String(board) + white + ":" + castles + ":" + availableEp;
    }
    private boolean insufficient() {
        int minor = 0, bishops = 0, color = -1;
        boolean sameColor = true;
        for (int i = 0; i < 64; i++) switch (Character.toLowerCase(board[i])) {
            case 'p': case 'r': case 'q': return false;
            case 'n': minor++; break;
            case 'b':
                minor++; bishops++;
                int c = (col(i) + row(i)) % 2;
                if (color != -1 && color != c) sameColor = false;
                color = c; break;
            default: break;
        }
        return minor <= 1 || (minor == bishops && sameColor);
    }
    public String result() {
        if (legalMoves().isEmpty()) return inCheck(white) ? (white ? "Jaque mate. Gana Salve." : "Jaque mate. Ganas tú.") : "Tablas por ahogado.";
        if (insufficient()) return "Tablas por material insuficiente.";
        if (halfmove >= 100) return "Tablas por 50 movimientos (automáticas en esta modalidad).";
        String current = key(); int repeats = 0;
        for (String p : positions) if (p.equals(current)) repeats++;
        if (repeats >= 3) return "Tablas por triple repetición (automáticas en esta modalidad).";
        if (moves.size() >= MAX_PLIES) return "Límite de partida alcanzado.";
        return "";
    }
    public ChessGame play(String move) {
        if (move == null) throw new IllegalArgumentException("Jugada inválida.");
        String uci = move.trim().toLowerCase(Locale.ROOT);
        if (!uci.matches("[a-h][1-8][a-h][1-8][qrbn]?") || !result().isEmpty())
            throw new IllegalArgumentException("Jugada inválida o partida terminada.");
        int from = square(uci.substring(0,2)), to = square(uci.substring(2,4));
        char p = uci.length() == 5 ? uci.charAt(4) : 0;
        if (!legal(from, to, p)) throw new IllegalArgumentException("Jugada ilegal. El tablero no ha cambiado.");
        ChessGame n = next(from, to, p);
        List<String> h = new ArrayList<>(moves); h.add(uci);
        List<String> keys = new ArrayList<>(positions); keys.add(n.key());
        return new ChessGame(n.board, n.white, n.castles, n.ep, n.halfmove, h, keys);
    }
    public String save() { return "SALVE-CHESS-1\n" + String.join(" ", moves); }
    public static ChessGame restore(String text) {
        if (text == null || text.length() > 7200 || !text.startsWith("SALVE-CHESS-1\n"))
            throw new IllegalArgumentException("Partida no válida.");
        ChessGame g = start();
        String body = text.substring("SALVE-CHESS-1\n".length());
        if (body.isEmpty()) return g;
        String[] moves = body.split(" ", -1);
        if (moves.length > MAX_PLIES) throw new IllegalArgumentException("Partida demasiado larga.");
        for (String move : moves) g = g.play(move);
        return g;
    }
    /** Offline opponent: validate every candidate, prefer material and avoid immediate recaptures. */
    public String blackReply() {
        if (white || !result().isEmpty()) return null;
        String best = null; int score = Integer.MIN_VALUE;
        for (String m : legalMoves()) {
            int from = square(m.substring(0,2)), to = square(m.substring(2,4));
            ChessGame n = next(from, to, m.length() == 5 ? m.charAt(4) : 0);
            List<String> replies = n.legalMoves();
            int value;
            if (replies.isEmpty()) value = n.inCheck(true) ? 100000 : 0;
            else {
                int worst = Integer.MAX_VALUE;
                for (String reply : replies) {
                    int rf = square(reply.substring(0,2)), rt = square(reply.substring(2,4));
                    worst = Math.min(worst, n.next(rf, rt, reply.length() == 5 ? reply.charAt(4) : 0).material());
                }
                int centre = 7 - Math.abs(7 - 2*col(to))/2 - Math.abs(7 - 2*row(to))/2;
                value = 10 * worst + centre + (n.inCheck(true) ? 3 : 0);
            }
            if (value > score) { score = value; best = m; }
        }
        return best;
    }
    private int material() {
        int sum = 0;
        for (char p : board) {
            int v;
            switch (Character.toLowerCase(p)) {
                case 'p': v=100; break; case 'n': v=320; break; case 'b': v=330; break;
                case 'r': v=500; break; case 'q': v=900; break; default: v=0;
            }
            sum += Character.isUpperCase(p) ? -v : v;
        }
        return sum;
    }
}
