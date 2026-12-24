package salve.core;

/** Validacion aritmetica de espacio sin dependencias de Android. */
public final class StorageSpacePolicy {
    private static final long MIN_MARGIN = 50L * 1024 * 1024;
    private static final long IMPORT_MARGIN = 256L * 1024 * 1024;

    private StorageSpacePolicy() {}

    public static long estimateExtractBytes(long zipSize) {
        if (zipSize < 0 || zipSize > Long.MAX_VALUE / 2) throw new IllegalArgumentException("Tamaño ZIP inválido");
        return zipSize * 2;
    }

    public static long margin(long bytes) {
        if (bytes < 0) throw new IllegalArgumentException("Tamaño inválido");
        return Math.max(MIN_MARGIN, bytes / 20 + (bytes % 20 == 0 ? 0 : 1));
    }

    public static long required(long bytes, long margin) {
        if (bytes < 0 || margin < 0 || bytes > Long.MAX_VALUE - margin)
            throw new IllegalArgumentException("Tamaño requerido inválido");
        return bytes + margin;
    }

    /** -1 indica disponibilidad desconocida y nunca autoriza la extracción. */
    public static long available(long blocks, long blockSize) {
        return blocks < 0 || blockSize <= 0 || blocks > Long.MAX_VALUE / blockSize ? -1 : blocks * blockSize;
    }

    public static boolean enough(long available, long required) {
        return available >= 0 && required >= 0 && available >= required;
    }

    public static long importRequired(long uncompressedBytes) {
        return required(uncompressedBytes, IMPORT_MARGIN);
    }
}
