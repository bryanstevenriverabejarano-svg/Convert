package salve.data.salvente;

import java.util.Arrays;
import java.util.function.LongSupplier;

/** Legacy import/export boundary disabled: no remote callback and no agent state transfer. */
public final class SalventeGuardianBackup {
    public static final String BLOB = "salventes";
    public static final String UNAVAILABLE = "La copia y restauración de Salventes está deshabilitada por seguridad.";

    public interface Remote {
        void put(String name, byte[] sealed) throws Exception;
        byte[] get(String name) throws Exception;
    }

    public static final class Summary {
        public final int salventes, memories, skipped;
        public final long bytes;
        Summary(int salventes, int memories, int skipped, long bytes) {
            this.salventes = salventes; this.memories = memories; this.skipped = skipped; this.bytes = bytes;
        }
    }

    /** Arguments retained for source compatibility; never retain or invoke the transport. */
    public SalventeGuardianBackup(SalventeRepository repository, Remote remote, LongSupplier clock) { }

    public Summary backup(char[] passphrase) {
        clear(passphrase);
        throw new IllegalStateException(UNAVAILABLE);
    }

    public Summary restore(char[] passphrase) {
        clear(passphrase);
        throw new IllegalStateException(UNAVAILABLE);
    }

    private static void clear(char[] chars) { if (chars != null) Arrays.fill(chars, '\0'); }
}
