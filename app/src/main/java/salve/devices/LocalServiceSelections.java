package salve.devices;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/** One explicit search's observation identities and one-shot confirmation. No network I/O. */
final class LocalServiceSelections<T> {
    private static final long MAX_AGE_MS = 30_000L;
    private static final int MAX_SERVICES = 30;
    private final Map<String, Entry<T>> observations = new LinkedHashMap<>();
    private final LongSupplier clock;
    private T resolved;
    private String resolvedKey, resolvedUrl;

    private static final class Entry<T> {
        final T value;
        final long seenAt;
        Entry(T value, long seenAt) { this.value = value; this.seenAt = seenAt; }
    }

    LocalServiceSelections(LongSupplier clock) { this.clock = clock; }

    void observe(String key, T service) {
        if (!observations.containsKey(key) && observations.size() >= MAX_SERVICES) return;
        // A newly received announcement replaces the previous observation even if
        // its name and type are identical. A confirmation never follows a name alone.
        observations.put(key, new Entry<>(service, clock.getAsLong()));
        if (key.equals(resolvedKey)) clearResolution();
    }

    void lost(String key) {
        observations.remove(key);
        if (key.equals(resolvedKey)) clearResolution();
    }

    boolean contains(String key, T service) {
        Entry<T> entry = observations.get(key);
        return service != null && entry != null && entry.value == service
                && clock.getAsLong() - entry.seenAt <= MAX_AGE_MS;
    }

    List<T> list() {
        List<T> result = new ArrayList<>();
        for (Map.Entry<String, Entry<T>> item : observations.entrySet()) {
            if (contains(item.getKey(), item.getValue().value)) result.add(item.getValue().value);
        }
        return result;
    }

    boolean remember(String key, T selected, String url) {
        clearResolution();
        if (url == null || !contains(key, selected)) return false;
        resolvedKey = key; resolved = selected; resolvedUrl = url;
        return true;
    }

    boolean consume(String key, T selected, String url) {
        boolean valid = selected == resolved && key.equals(resolvedKey) && url != null && url.equals(resolvedUrl)
                && contains(key, selected);
        clearResolution();
        return valid;
    }

    void clearResolution() { resolvedKey = null; resolved = null; resolvedUrl = null; }
    void close() { clearResolution(); observations.clear(); }
}
