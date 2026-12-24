package salve.data.sync;

import java.util.List;
import java.util.function.BooleanSupplier;
import salve.data.db.*;

/** Restartable Room-to-outbox repair for memories written while sync was disabled. */
public final class MemoryCloudBackfill {
    private static final String CURSOR = "outbox_memory_cursor_v1";
    private MemoryCloudBackfill() { }
    public static boolean enqueueBatch(MemoriaDatabase db, int limit, BooleanSupplier enabled) {
        if (limit < 1 || limit > 200) throw new IllegalArgumentException("Lote de memoria inválido");
        // A legacy local record is not an explicit grant. Preserve it locally, never replay implicitly.
        return false;
    }
}
