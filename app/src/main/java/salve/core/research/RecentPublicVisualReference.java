package salve.core.research;

import java.util.function.LongSupplier;

/** One transient, already acquired public image. Never writes to disk or memory archives. */
public final class RecentPublicVisualReference {
    public static final long TTL_MS = 10 * 60 * 1000L;
    private final LongSupplier clock;
    private Item item;
    private long sequence;
    public RecentPublicVisualReference(LongSupplier clock) { this.clock = clock; }
    public static final class Item {
        public final String pageUrl, imageUrl, label;
        private final byte[] original;
        private final long observedAt;
        private Item(PublicWebImage.Raster raster, String label, long observedAt) {
            pageUrl = raster.pageUrl;
            imageUrl = raster.imageUrl;
            this.label = label == null ? "" : label.substring(0, Math.min(120, label.length()));
            original = raster.bytes.clone();
            this.observedAt = observedAt;
        }
        public byte[] pixelsEncoded() { return original.clone(); }
    }
    public synchronized long remember(PublicWebImage.Raster raster, String label) {
        clear();
        if (raster != null && raster.bytes.length <= PublicWebImage.MAX_BYTES)
            item = new Item(raster, label, clock.getAsLong());
        return sequence;
    }
    public synchronized Item latest() {
        if (item != null) {
            long age = clock.getAsLong() - item.observedAt;
            if (age < 0 || age > TTL_MS) clear();
        }
        return item;
    }
    public synchronized void expire(long token) { if (sequence == token) clear(); }
    public synchronized void clear() { item = null; sequence++; }
}
