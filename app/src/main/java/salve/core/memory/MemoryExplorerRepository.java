package salve.core.memory;

import salve.data.db.MemoriaDatabase;
import salve.data.db.RecuerdoDao;
import salve.data.db.RecuerdoEntity;

/** Read-only, bounded Room traversal. Only one result (and two SQL counts) crosses into the UI. */
public final class MemoryExplorerRepository {
    public enum Move { SEARCH, NEXT, PREVIOUS, FIRST, LAST, CURRENT }
    public static final class Page {
        public final MemoryExplorerQuery query;
        public final int maxId, total, position;
        public final RecuerdoEntity row;
        public final boolean boundary;
        Page(MemoryExplorerQuery query, int maxId, int total, int position, RecuerdoEntity row, boolean boundary) {
            this.query = query; this.maxId = maxId; this.total = total; this.position = position;
            this.row = row; this.boundary = boundary;
        }
    }

    private final MemoriaDatabase db;
    public MemoryExplorerRepository(MemoriaDatabase db) { this.db = db; }

    /** Must be called off the UI thread. Count, cursor and position share one SQLite snapshot. */
    public Page load(MemoryExplorerQuery query, Page previous, Move move) {
        return db.runInTransaction(() -> {
            RecuerdoDao dao = db.recuerdoDao();
            int max = previous == null || move == Move.SEARCH ? dao.explorerMaxId() : previous.maxId;
            boolean d = query.dated, h = query.hasText;
            long f = query.from, t = query.to;
            String e = query.expression;
            int total = dao.explorerCount(max, d, f, t, h, e);
            if (total == 0) return new Page(query, max, 0, 0, null, false);
            RecuerdoEntity cursor = previous == null ? null : previous.row;
            RecuerdoEntity row;
            boolean boundary = false;
            if (move == Move.LAST) {
                row = dao.explorerLast(max, d, f, t, h, e);
            } else if (cursor != null && move == Move.NEXT) {
                row = dao.explorerNext(max, d, f, t, h, e, cursor.timestamp, cursor.id);
                if (row == null) { row = dao.explorerLast(max, d, f, t, h, e); boundary = true; }
            } else if (cursor != null && move == Move.PREVIOUS) {
                row = dao.explorerPrevious(max, d, f, t, h, e, cursor.timestamp, cursor.id);
                if (row == null) { row = dao.explorerFirst(max, d, f, t, h, e); boundary = true; }
            } else if (cursor != null && move == Move.CURRENT) {
                row = dao.explorerCurrent(max, d, f, t, h, e, cursor.id);
                if (row == null) row = dao.explorerFirst(max, d, f, t, h, e);
            } else {
                row = dao.explorerFirst(max, d, f, t, h, e);
            }
            int position = row == null ? 0 : 1 + dao.explorerCountNewer(max, d, f, t, h, e, row.timestamp, row.id);
            return new Page(query, max, total, position, row, boundary);
        });
    }
}
