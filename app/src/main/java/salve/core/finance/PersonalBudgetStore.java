package salve.core.finance;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.LinkOption;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.channels.FileChannel;

/** One local budget file. Caller places it in Android's no-backup application directory. */
public final class PersonalBudgetStore {
    private static final int MAX_BYTES = 128_000;
    private final File file;
    public PersonalBudgetStore(File file) { this.file=file; }

    private Path ledger() throws IOException {
        Path path = file.toPath().toAbsolutePath().normalize();
        Path parent = path.getParent();
        // The app supplies its own no-backup root; never follow a link at the store's directory or files.
        if (parent == null || Files.isSymbolicLink(parent)) throw new IOException("Almacenamiento del presupuesto no válido.");
        requireRegularOrMissing(path);
        return path;
    }
    private static void requireRegularOrMissing(Path path) throws IOException {
        if (Files.isSymbolicLink(path) ||
                Files.exists(path, LinkOption.NOFOLLOW_LINKS) && !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Archivo del presupuesto no válido.");
    }
    private static Path pending(Path path) { return path.resolveSibling(path.getFileName().toString()+".pending"); }

    public PersonalBudget load() throws IOException {
        Path path = ledger();
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) return new PersonalBudget();
        if (Files.size(path) > MAX_BYTES) throw new IOException("Presupuesto ilegible.");
        byte[] data;
        try (java.io.InputStream input=Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS);
             java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()) {
            byte[] buffer=new byte[4096];int n;
            while((n=input.read(buffer))!=-1){if(out.size()+n>MAX_BYTES)throw new IOException("Presupuesto demasiado grande.");out.write(buffer,0,n);}
            data=out.toByteArray();
        }
        try { return PersonalBudget.fromJson(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data)).toString()); }
        catch(IllegalArgumentException invalid){throw new IOException("No se pudo leer el presupuesto guardado.",invalid);}
    }
    public void save(PersonalBudget budget) throws IOException {
        byte[] bytes=budget.toJson().getBytes(StandardCharsets.UTF_8);
        if(bytes.length>MAX_BYTES)throw new IOException("Presupuesto demasiado grande.");
        Path path = ledger(), parent = path.getParent(), temporary = pending(path);
        Files.createDirectories(parent);
        path = ledger();
        requireRegularOrMissing(temporary);
        // An old regular pending file was never committed; clear it before claiming a fresh file.
        Files.deleteIfExists(temporary);
        boolean created = false;
        try {
            // Exclusive creation and NOFOLLOW: a stale or racing symlink cannot truncate another file.
            try(FileChannel out=FileChannel.open(temporary, StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
                created = true;
                ByteBuffer buffer = ByteBuffer.wrap(bytes);
                while (buffer.hasRemaining()) out.write(buffer);
                out.force(true);
            }
            requireRegularOrMissing(temporary);
            requireRegularOrMissing(path);
            // A failed atomic replacement keeps the previous budget; do not overwrite in place.
            Files.move(temporary,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally {if(created)Files.deleteIfExists(temporary);}
    }
    public void clear() throws IOException {
        Path path=ledger(), temporary=pending(path);
        requireRegularOrMissing(temporary);
        // A pending cleanup failure must leave the primary ledger untouched.
        Files.deleteIfExists(temporary);
        Files.deleteIfExists(path);
    }
}
