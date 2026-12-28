package salve.sketch;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/** Session-scoped drawable cache; no files, learned motifs, or memory archive. */
public final class TransientSketchPreview {
    public static final long TTL_MS = 10 * 60 * 1000L;
    static final int CAPACITY = 3;
    private static final Pattern KEY = Pattern.compile("observedpreview[0-9a-f]{32}");
    private static final TransientSketchPreview INSTANCE = new TransientSketchPreview(() -> System.nanoTime() / 1_000_000L);
    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private final LongSupplier clock;
    private static final class Entry {
        final SketchScene scene; final long at;
        String verifiedPaintFingerprint;
        Entry(SketchScene scene, long at) { this.scene = scene; this.at = at; }
    }
    TransientSketchPreview(LongSupplier clock) { this.clock = clock; }
    public static boolean isKey(String key) { return key != null && KEY.matcher(key).matches(); }
    static String newKey() { return "observedpreview" + UUID.randomUUID().toString().replace("-", ""); }
    static void remember(SketchScene scene) { INSTANCE.put(scene); }
    public static SketchScene resolve(String key) { return INSTANCE.get(key); }
    /** Only the exact local contour-paint controller may register this evidence. */
    static void verifiedColor(SketchScene scene) { INSTANCE.markColor(scene); }
    static boolean hasVerifiedColor(SketchScene scene) { return INSTANCE.colorMatches(scene); }
    synchronized void markColor(SketchScene scene) {
        prune(); Entry entry=scene==null?null:entries.get(scene.key);
        if(entry!=null&&entry.scene==scene&&!scene.paintRegions.isEmpty())
            entry.verifiedPaintFingerprint=SavedSketchScenes.paintedFingerprint(scene);
    }
    synchronized boolean colorMatches(SketchScene scene) {
        prune(); Entry entry=scene==null?null:entries.get(scene.key);
        return entry!=null&&entry.scene==scene&&entry.verifiedPaintFingerprint!=null
                &&entry.verifiedPaintFingerprint.equals(SavedSketchScenes.paintedFingerprint(scene));
    }
    public static void expire(String key) { INSTANCE.remove(key); }
    public static void clearAll() { INSTANCE.clear(); }
    synchronized void put(SketchScene scene) {
        if (scene == null || !isKey(scene.key)) throw new IllegalArgumentException("Invalid temporary preview");
        prune();
        entries.put(scene.key, new Entry(scene, clock.getAsLong()));
        while (entries.size() > CAPACITY) entries.remove(entries.keySet().iterator().next());
    }
    synchronized SketchScene get(String key) {
        prune(); Entry entry = entries.get(key); return entry == null ? null : entry.scene;
    }
    synchronized void remove(String key) { entries.remove(key); }
    synchronized void clear() { entries.clear(); }
    private void prune() {
        long now = clock.getAsLong();
        entries.values().removeIf(entry -> now < entry.at || now - entry.at >= TTL_MS);
    }
}
