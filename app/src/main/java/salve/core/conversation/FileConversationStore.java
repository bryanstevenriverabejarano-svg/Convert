package salve.core.conversation;

import java.io.*;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

/** Bounded private checkpoint. One I/O queue orders writes across activity recreation. */
public final class FileConversationStore {
    private static final int MAGIC = 0x53414C31; // SAL1, versioned file format
    private static final int MAX_MESSAGES = 16, MAX_CHARS = 8000, MAX_BYTES = 48_000;
    private static final long IO_TIMEOUT_SECONDS = 3;
    private static final ThreadPoolExecutor IO = new ThreadPoolExecutor(1, 1, 0,
            TimeUnit.SECONDS, new ArrayBlockingQueue<>(64), r -> {
        Thread thread = new Thread(r, "salve-conversation-checkpoint");
        thread.setDaemon(true);
        return thread;
    });
    private static final Map<String, WeakReference<Epoch>> EPOCHS = new HashMap<>();

    private static final class Epoch {
        volatile long generation;
        volatile boolean clearPending;
        Pending latest;
        boolean drainScheduled;
    }

    private static final class Pending {
        final FileConversationStore owner;
        final long generation;
        final List<ChatMessage> messages;
        Pending(FileConversationStore owner, long generation, List<ChatMessage> messages) {
            this.owner = owner; this.generation = generation; this.messages = messages;
        }
    }

    private static synchronized Epoch epochFor(File file) {
        Iterator<WeakReference<Epoch>> entries = EPOCHS.values().iterator();
        while (entries.hasNext()) if (entries.next().get() == null) entries.remove();
        String key = file.getPath();
        WeakReference<Epoch> previous = EPOCHS.get(key);
        Epoch epoch = previous == null ? null : previous.get();
        if (epoch == null) {
            epoch = new Epoch();
            EPOCHS.put(key, new WeakReference<>(epoch));
        }
        return epoch;
    }

    private final File file;
    private final Epoch epoch;
    private volatile long generation;
    private volatile String warning = "";
    private volatile boolean unreadable;

    public FileConversationStore(File file) {
        // Keep the requested path. Canonicalizing a symlink would silently turn
        // a private checkpoint into a read/write of its target.
        this.file = file.getAbsoluteFile().toPath().normalize().toFile();
        epoch = epochFor(this.file);
        generation = epoch.generation;
    }

    /** Invalidation also applies to an older live session's in-memory transcript. */
    public boolean isCurrent() { return generation == epoch.generation; }

    public List<ChatMessage> load() {
        final long expected = generation;
        try {
            return IO.submit(() -> {
                if (expected != epoch.generation || epoch.clearPending) return Collections.<ChatMessage>emptyList();
                List<ChatMessage> messages = read();
                return expected == epoch.generation && !epoch.clearPending ? messages : Collections.<ChatMessage>emptyList();
            }).get(IO_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException | RejectedExecutionException failed) {
            // Keep the checkpoint intact on failure.
        }
        unreadable = true;
        warning = "No pude recuperar el hilo anterior; el archivo se conserva.";
        return Collections.emptyList();
    }

    private void checkPath() throws IOException {
        Path path = file.toPath();
        if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)
                && !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Checkpoint no regular");
        // The app supplies its private no-backup directory / conversation / file.
        // Check these local components without rejecting OS-owned aliases such as
        // Android's /data/user/0 (the app does not choose that root).
        int depth = 0;
        for (Path parent = path.getParent(); parent != null && depth < 2;
                parent = parent.getParent(), depth++) {
            if (Files.exists(parent, LinkOption.NOFOLLOW_LINKS)
                    && !Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS))
                throw new IOException("Directorio no regular");
        }
    }

    private List<ChatMessage> read() throws IOException {
        checkPath();
        if (!Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS)) return Collections.emptyList();
        if (file.length() > MAX_BYTES) throw new IOException("Checkpoint fuera de límites");
        try (DataInputStream input = new DataInputStream(new BufferedInputStream(Files.newInputStream(file.toPath(), LinkOption.NOFOLLOW_LINKS)))) {
            if (input.readInt() != MAGIC) throw new IOException("Versión desconocida");
            int count = input.readInt();
            if (count < 0 || count > MAX_MESSAGES) throw new IOException("Conteo inválido");
            List<ChatMessage> messages = new ArrayList<>();
            int chars = 0;
            for (int i = 0; i < count; i++) {
                int role = input.readUnsignedByte();
                long timestamp = input.readLong();
                String content = input.readUTF();
                chars += content.length();
                if (role > 1 || timestamp < 0 || content.trim().isEmpty() || chars > MAX_CHARS)
                    throw new IOException("Mensaje inválido");
                messages.add(new ChatMessage(ChatMessage.Role.values()[role], content, timestamp));
            }
            if (input.read() != -1) throw new IOException("Datos adicionales");
            return messages;
        }
    }

    public void save(List<ChatMessage> messages) {
        if (messages.isEmpty()) { clear(); return; }
        // Validate before allocating a copy of untrusted data.
        if (messages.size() > MAX_MESSAGES) { markWriteFailure(); return; }
        int chars = 0;
        for (ChatMessage m : messages) {
            if (m == null || m.getContent().isEmpty() || m.getTimestamp() < 0
                    || m.getContent().length() > MAX_CHARS - chars) {
                markWriteFailure();
                return;
            }
            chars += m.getContent().length();
        }
        synchronized (epoch) {
            if (unreadable || !isCurrent()) return;
            if (epoch.clearPending) { markWriteFailure(); return; }
            // Only the latest complete snapshot is needed. Bound the outstanding data
            // to one snapshot per path, plus the single current write.
            epoch.latest = new Pending(this, generation, new ArrayList<>(messages));
            if (epoch.drainScheduled) return;
            epoch.drainScheduled = true;
            try { IO.execute(this::drain); }
            catch (RejectedExecutionException full) {
                epoch.drainScheduled = false;
                epoch.latest = null;
                markWriteFailure();
            }
        }
    }

    private void drain() {
        Pending pending;
        synchronized (epoch) {
            pending = epoch.latest;
            epoch.latest = null;
            epoch.drainScheduled = false;
        }
        if (pending == null || pending.generation != epoch.generation || epoch.clearPending) return;
        try {
            pending.owner.write(pending.messages);
            if (pending.generation == epoch.generation) pending.owner.warning = "";
        } catch (IOException | RuntimeException failed) {
            pending.owner.markWriteFailure();
        }
    }

    /**
     * Explicit durable reset. Invalidate old activity instances before submitting
     * the empty checkpoint. A timed-out/failed reset remains blocked in this
     * process (and reports the error) until retried successfully.
     */
    public void clear() {
        Future<?> reset;
        synchronized (epoch) {
            if (!isCurrent()) return;
            generation = ++epoch.generation;
            final long expected = generation;
            epoch.latest = null;
            epoch.clearPending = true;
            try {
                reset = IO.submit(() -> {
                    if (expected != epoch.generation) return;
                    try {
                        write(Collections.emptyList());
                        synchronized (epoch) {
                            if (expected == epoch.generation) {
                                unreadable = false;
                                epoch.clearPending = false;
                                warning = "";
                            }
                        }
                    } catch (IOException | RuntimeException failed) { markClearFailure(); }
                });
            } catch (RejectedExecutionException full) { markClearFailure(); return; }
        }
        try { reset.get(IO_TIMEOUT_SECONDS, TimeUnit.SECONDS); }
        catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            markClearFailure();
        } catch (ExecutionException | TimeoutException failed) { markClearFailure(); }
    }

    private void markWriteFailure() {
        warning = "No pude guardar el hilo; los mensajes nuevos podrían perderse al cerrar Salve.";
    }

    private void markClearFailure() {
        warning = "No pude confirmar el borrado del hilo del disco. Vuelve a intentar el reinicio antes de cerrar Salve.";
    }

    private void write(List<ChatMessage> messages) throws IOException {
        if (messages.size() > MAX_MESSAGES) throw new IOException("Demasiados mensajes");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            output.writeInt(MAGIC); output.writeInt(messages.size());
            int chars = 0;
            for (ChatMessage message : messages) {
                chars += message.getContent().length();
                if (chars > MAX_CHARS || message.getContent().isEmpty() || message.getTimestamp() < 0)
                    throw new IOException("Mensaje fuera de límites");
                output.writeByte(message.getRole().ordinal());
                output.writeLong(message.getTimestamp());
                output.writeUTF(message.getContent());
            }
        }
        checkPath();
        File parent = file.getAbsoluteFile().getParentFile();
        if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("Directorio no disponible");
        File temporary = File.createTempFile("conversation-", ".tmp", parent);
        try {
            try (FileOutputStream output = new FileOutputStream(temporary)) {
                bytes.writeTo(output); output.getFD().sync();
            }
            checkPath();
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temporary.toPath()); }
    }

    public String warning() {
        if (!isCurrent()) return "Otra sesión reinició el hilo; el contexto anterior ya no es válido.";
        if (epoch.clearPending) return "El borrado del hilo todavía no está confirmado en disco.";
        return warning;
    }

    /** A test/maintenance barrier; normal chat writes never wait on disk. */
    public static void awaitWrites() throws InterruptedException, ExecutionException {
        try { IO.submit(() -> { }).get(IO_TIMEOUT_SECONDS, TimeUnit.SECONDS); }
        catch (TimeoutException timeout) { throw new ExecutionException(timeout); }
    }
}
