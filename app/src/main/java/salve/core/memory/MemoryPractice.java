package salve.core.memory;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import salve.data.db.RecuerdoEntity;

/**
 * Local, bounded review metadata. Looking at a record or generating a model
 * answer is NOT positive feedback. Only an explicit, authorized "useful"
 * action may change this derived index. It owns no originals or sync events.
 */
public final class MemoryPractice {
    public static final int MAX_ENTRIES = 256;
    public static final int MAX_REVIEWS = 4;
    public static final long MIN_GAP_MS = 6L * 60 * 60 * 1000;
    public static final long DECAY_MS = 90L * 24 * 60 * 60 * 1000;
    public static final double MAX_BONUS = MemoryEvidenceRanker.MAX_PRACTICE_BONUS;
    private static final int MAGIC = 0x53525031; // SRP1
    private static final int SALT_SIZE = 16, DIGEST_SIZE = 16;
    private static final int HEADER_BYTES = 4 + SALT_SIZE + 4;
    private static final int ENTRY_BYTES = 4 + 8 + 8 + 1 + DIGEST_SIZE;
    public static final int MAX_FILE_BYTES = HEADER_BYTES + MAX_ENTRIES * ENTRY_BYTES;

    private final File file;
    private final byte[] salt;
    private Map<Integer, Entry> entries;

    private static final class Entry {
        final int id, reviews;
        final long recordTime, lastReview;
        final byte[] digest;
        Entry(int id, long recordTime, long lastReview, int reviews, byte[] digest) {
            this.id = id; this.recordTime = recordTime; this.lastReview = lastReview;
            this.reviews = reviews; this.digest = digest.clone();
        }
    }

    private MemoryPractice(File file, byte[] salt, Map<Integer, Entry> entries) {
        this.file = file;
        this.salt = salt.clone();
        this.entries = new HashMap<>(entries);
    }

    /** Read only on startup; absence/corruption of derived metadata does not change originals. */
    public static MemoryPractice open(File file) {
        Objects.requireNonNull(file, "file");
        try {
            if (file.isFile()) {
                long bytes = file.length();
                if (bytes < HEADER_BYTES || bytes > MAX_FILE_BYTES) throw new IOException("Tamaño");
                try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
                    if (in.readInt() != MAGIC) throw new IOException("Versión");
                    byte[] salt = new byte[SALT_SIZE]; in.readFully(salt);
                    int n = in.readInt();
                    if (n < 0 || n > MAX_ENTRIES || bytes != HEADER_BYTES + n * ENTRY_BYTES)
                        throw new IOException("Inventario");
                    Map<Integer, Entry> entries = new HashMap<>();
                    for (int i = 0; i < n; i++) {
                        int id = in.readInt();
                        long recordTime = in.readLong(), last = in.readLong();
                        int reviews = in.readUnsignedByte();
                        byte[] digest = new byte[DIGEST_SIZE]; in.readFully(digest);
                        if (id <= 0 || recordTime < 0 || last <= 0 || reviews < 1 || reviews > MAX_REVIEWS
                                || entries.put(id, new Entry(id, recordTime, last, reviews, digest)) != null)
                            throw new IOException("Entrada");
                    }
                    if (in.read() != -1) throw new IOException("Datos adicionales");
                    return new MemoryPractice(file, salt, entries);
                }
            }
        } catch (IOException | RuntimeException invalid) { /* Derived index: no original is lost or modified. */ }
        byte[] salt = new byte[SALT_SIZE];
        new SecureRandom().nextBytes(salt);
        return new MemoryPractice(file, salt, Collections.emptyMap());
    }

    public enum Result {
        MARKED, TOO_SOON, NO_ACCESS, STALE, FAILED;
        public String message() {
            switch (this) {
                case MARKED: return "Guardé la marca «útil» en este móvil. Puede ayudar a desempatar coincidencias equivalentes cuando estés verificado. No modifiqué el recuerdo ni sincronizo la marca.";
                case TOO_SOON: return "Ya registré una revisión reciente de este recuerdo; no se acumula por repetir el botón.";
                case NO_ACCESS: return "Necesito una sesión verificada y este recuerdo abierto para marcarlo. No registré una revisión.";
                case STALE: return "El registro ha cambiado o no está disponible. Actualiza la búsqueda antes de marcarlo.";
                default: return "No pude confirmar el refuerzo local. El recuerdo original sigue intacto.";
            }
        }
    }

    /**
     * Both rows must come from the same exact Room record; one was displayed,
     * the other read again immediately before the action. Never take a
     * guessed ID or a model candidate as a positive example.
     */
    public synchronized Result markUseful(RecuerdoEntity shown, RecuerdoEntity live,
            long now, BooleanSupplier authorized) {
        if (!allowed(authorized)) return Result.NO_ACCESS;
        if (now <= 0 || !valid(shown) || !valid(live) || shown.id != live.id
                || shown.timestamp != live.timestamp || !Objects.equals(shown.frase, live.frase)
                || !Objects.equals(shown.etiquetas, live.etiquetas)) return Result.STALE;
        byte[] digest = binding(salt, live);
        Entry old = entries.get(live.id);
        int count = 1;
        if (same(old, live, digest)) {
            long age = now - old.lastReview;
            if (age < MIN_GAP_MS) return Result.TOO_SOON;
            if (age < DECAY_MS) count = Math.min(MAX_REVIEWS, old.reviews + 1);
        }
        Map<Integer, Entry> next = new HashMap<>(entries);
        // Only disposable review metadata ages out. No record or embedding is deleted.
        next.values().removeIf(e -> now >= e.lastReview && now - e.lastReview >= DECAY_MS);
        next.put(live.id, new Entry(live.id, live.timestamp, now, count, digest));
        if (next.size() > MAX_ENTRIES) {
            Entry oldest = next.values().stream().filter(e -> e.id != live.id).min(
                    Comparator.comparingLong((Entry e) -> e.lastReview)
                            .thenComparingInt(e -> e.reviews).thenComparingInt(e -> e.id)).get();
            next.remove(oldest.id);
        }
        if (!allowed(authorized)) return Result.NO_ACCESS;
        try {
            save(next, authorized);
            entries = next;
            return Result.MARKED;
        } catch (AuthorizationLost revoked) { return Result.NO_ACCESS; }
        catch (IOException | RuntimeException failed) { return Result.FAILED; }
    }

    /** Explicitly forgotten source IDs also forget their derived review counters. */
    public synchronized boolean revoke(Collection<Integer> ids) {
        if (ids == null || ids.isEmpty()) return true;
        Map<Integer, Entry> next = new HashMap<>(entries);
        if (!next.keySet().removeAll(ids)) return true;
        try { save(next, () -> true); entries = next; return true; }
        catch (IOException | RuntimeException failed) { return false; }
    }

    /** Snapshot only existing local metadata; no access/lookup can write it. */
    public synchronized View snapshot() { return new View(salt, entries); }

    public static final class View {
        private final byte[] salt;
        private final Map<Integer, Entry> entries;
        private View(byte[] salt, Map<Integer, Entry> entries) {
            this.salt = salt.clone(); this.entries = Collections.unmodifiableMap(new HashMap<>(entries));
        }
        public int size() { return entries.size(); }
        public int reviews(RecuerdoEntity current, long now) {
            Entry entry = matching(current, now);
            return entry == null ? 0 : entry.reviews;
        }
        public double bonus(RecuerdoEntity current, long now) {
            Entry entry = matching(current, now);
            if (entry == null) return 0;
            double remaining = 1.0 - (double)(now - entry.lastReview) / DECAY_MS;
            return MAX_BONUS * remaining * entry.reviews / MAX_REVIEWS;
        }
        private Entry matching(RecuerdoEntity current, long now) {
            if (!valid(current) || now <= 0) return null;
            Entry entry = entries.get(current.id);
            if (entry == null || now < entry.lastReview || now - entry.lastReview >= DECAY_MS) return null;
            return same(entry, current, binding(salt, current)) ? entry : null;
        }
    }

    private static boolean valid(RecuerdoEntity r) {
        return r != null && r.id > 0 && r.timestamp >= 0 && r.frase != null
                && !r.frase.trim().isEmpty() && r.frase.length() <= 64000
                && (r.etiquetas == null || r.etiquetas.length() <= 8192);
    }
    private static boolean same(Entry entry, RecuerdoEntity row, byte[] digest) {
        return entry != null && entry.id == row.id && entry.recordTime == row.timestamp
                && MessageDigest.isEqual(entry.digest, digest);
    }
    private static boolean allowed(BooleanSupplier gate) {
        try { return gate != null && gate.getAsBoolean(); }
        catch (RuntimeException unavailable) { return false; }
    }
    /** Local salted fingerprint detects reuse/changes of a local ID, without persisting its text. */
    private static byte[] binding(byte[] salt, RecuerdoEntity row) {
        try {
            MessageDigest hash = MessageDigest.getInstance("SHA-256");
            hash.update(salt);
            hash.update(ByteBuffer.allocate(12).putInt(row.id).putLong(row.timestamp).array());
            digestField(hash, row.frase); digestField(hash, row.etiquetas);
            return Arrays.copyOf(hash.digest(), DIGEST_SIZE);
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
    private static void digestField(MessageDigest hash, String value) {
        byte[] data = value == null ? null : value.getBytes(StandardCharsets.UTF_8);
        hash.update(ByteBuffer.allocate(4).putInt(data == null ? -1 : data.length).array());
        if (data != null) hash.update(data);
    }

    /** Only the bounded metadata file is atomically replaced on positive feedback/revocation. */
    private static final class AuthorizationLost extends IOException { }
    private void save(Map<Integer, Entry> next, BooleanSupplier gate) throws IOException {
        if (next.size() > MAX_ENTRIES) throw new IOException("Límite");
        File parent = file.getAbsoluteFile().getParentFile();
        if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("Directorio");
        File temp = new File(parent, file.getName() + ".pending");
        try {
            try (FileOutputStream stream = new FileOutputStream(temp);
                 DataOutputStream out = new DataOutputStream(new BufferedOutputStream(stream))) {
                out.writeInt(MAGIC); out.write(salt); out.writeInt(next.size());
                ArrayList<Entry> ordered = new ArrayList<>(next.values());
                ordered.sort(Comparator.comparingInt(e -> e.id));
                for (Entry entry : ordered) {
                    out.writeInt(entry.id); out.writeLong(entry.recordTime); out.writeLong(entry.lastReview);
                    out.writeByte(entry.reviews); out.write(entry.digest);
                }
                out.flush(); stream.getFD().sync();
            }
            if (!allowed(gate)) throw new AuthorizationLost();
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temp.toPath()); }
    }
}
