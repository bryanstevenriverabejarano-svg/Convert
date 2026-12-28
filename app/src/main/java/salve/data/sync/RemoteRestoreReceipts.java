package salve.data.sync;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import salve.data.db.MemorySyncStateEntity;

/**
 * Bounded Room receipt lookups while walking an already ordered remote inventory.
 * Only one window of keys and receipts is kept; payloads are never loaded here.
 * An absent receipt still requires an authenticated download and import.
 */
final class RemoteRestoreReceipts {
    static final int WINDOW = 128;
    private static final String PREFIX = "remote:";
    private final List<String> paths;
    private final Function<List<String>, List<MemorySyncStateEntity>> query;
    private final Map<String, MemorySyncStateEntity> current = new HashMap<>();
    private int start = -1;

    RemoteRestoreReceipts(List<String> paths,
                          Function<List<String>, List<MemorySyncStateEntity>> query) {
        this.paths = Objects.requireNonNull(paths);
        this.query = Objects.requireNonNull(query);
    }

    MemorySyncStateEntity at(int index) {
        if (index < 0 || index >= paths.size()) throw new IndexOutOfBoundsException();
        int window = index / WINDOW * WINDOW;
        if (window != start) {
            List<String> keys = new ArrayList<>();
            for (int i = window; i < Math.min(paths.size(), window + WINDOW); i++)
                keys.add(PREFIX + paths.get(i));
            List<MemorySyncStateEntity> receipts = Objects.requireNonNull(query.apply(keys), "Room no confirmó los recibos");
            current.clear();
            for (MemorySyncStateEntity receipt : receipts) {
                if (receipt == null || !keys.contains(receipt.key))
                    throw new IllegalStateException("Recibo inesperado");
                current.put(receipt.key, receipt);
            }
            start = window;
        }
        return current.get(PREFIX + paths.get(index));
    }

    /** Sorted equal paths are adjacent. Collapse duplicate listing entries in place. */
    static void deduplicateSorted(List<String> paths) {
        int keep = 0;
        for (int i = 0; i < paths.size(); i++) {
            String path = paths.get(i);
            if (keep == 0 || !path.equals(paths.get(keep - 1)))
                paths.set(keep++, path);
        }
        paths.subList(keep, paths.size()).clear();
    }

    /** A zero count is meaningful only after the whole inventory was verified. */
    static String recoveredPrefix(int projected, boolean complete, boolean cancelled) {
        if (projected > 0) return "He recuperado " + projected + " registros de memoria nuevos o actualizados de pCloud. ";
        if (complete && !cancelled) return "No había registros de memoria nuevos que incorporar de pCloud. ";
        return "Todavía no puedo afirmar que no haya recuerdos nuevos en pCloud. ";
    }

    static boolean countsAsMemory(boolean projected, boolean deletion, boolean newVisual) {
        return newVisual || (projected && !deletion);
    }
}
