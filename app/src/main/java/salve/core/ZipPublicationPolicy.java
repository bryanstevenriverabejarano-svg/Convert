package salve.core;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** File-level manifest for safe atomic publication of a user-imported archive. */
public final class ZipPublicationPolicy {
    private static final long MAX_BYTES = 32L * 1024 * 1024 * 1024;
    private ZipPublicationPolicy() {}
    public static final class Entry {
        final String path; final long bytes, crc; final boolean directory;
        public Entry(String path, long bytes, boolean directory) { this(path,bytes,directory,-1); }
        public Entry(String path, long bytes, boolean directory, long crc) { this.path=path; this.bytes=bytes; this.directory=directory; this.crc=crc; }
    }
    public static long validate(List<Entry> entries) {
        if (entries.isEmpty() || entries.size() > 20_000) throw new IllegalArgumentException("ZIP sin entradas o demasiado grande");
        long total=0; Set<String> seen=new HashSet<>();
        for (Entry entry : entries) {
            String name=entry.path;
            if (name==null || name.isEmpty() || name.length()>512 || name.startsWith("/") || name.contains("\\") || name.contains(":")
                    || name.chars().anyMatch(Character::isISOControl) || entry.bytes<0)
                throw new IllegalArgumentException("Ruta o tamaño ZIP inválido");
            String normalized=entry.directory && name.endsWith("/") ? name.substring(0,name.length()-1) : name;
            for(String part:normalized.split("/",-1)) if(part.isEmpty() || part.equals(".") || part.equals(".."))
                throw new IllegalArgumentException("Ruta ZIP inválida");
            if (!seen.add(normalized) || entry.bytes > MAX_BYTES-total) throw new IllegalArgumentException("ZIP repetido o demasiado grande");
            total+=entry.bytes;
        }
        return total;
    }
    public static boolean complete(File root,List<Entry> entries) throws IOException {
        validate(entries);
        java.nio.file.Path base=root.toPath().toAbsolutePath().normalize();
        if (!Files.isDirectory(base, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return false;
        for(Entry entry:entries) {
            java.nio.file.Path candidate=base.resolve(entry.path).normalize();
            if (!candidate.startsWith(base)) return false;
            java.nio.file.Path current=base;
            for(java.nio.file.Path part:base.relativize(candidate)) { current=current.resolve(part); if(Files.isSymbolicLink(current)) return false; }
            if (entry.directory) { if(!Files.isDirectory(candidate)) return false; }
            else {
                if (!Files.isRegularFile(candidate) || Files.size(candidate)!=entry.bytes) return false;
                if (entry.crc >= 0) {
                    java.util.zip.CRC32 crc=new java.util.zip.CRC32();
                    try(java.io.InputStream in=Files.newInputStream(candidate)) {
                        byte[] buffer=new byte[128*1024]; int n;
                        while((n=in.read(buffer))!=-1) {
                            if(Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException();
                            crc.update(buffer,0,n);
                        }
                    }
                    if(crc.getValue()!=entry.crc) return false;
                }
            }
        }
        return true;
    }
}
