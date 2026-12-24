package salve.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** A graph is a regenerable view of live memory metadata, never a copy of the historical outbox. */
final class MemoryGraphProjection {
    static final class Source {
        final int id;
        final long time;
        final String kind;
        Source(int id, long time, String kind) { this.id = id; this.time = time; this.kind = kind; }
    }
    private MemoryGraphProjection() { }
    static List<Source> newest(List<Source> live, int max) {
        List<Source> copy = new ArrayList<>();
        if (live == null || max <= 0) return copy;
        for (Source source : live) if (source != null && source.id > 0) copy.add(source);
        copy.sort(Comparator.comparingLong((Source s) -> s.time).thenComparingInt(s -> s.id).reversed());
        return Collections.unmodifiableList(new ArrayList<>(copy.subList(0, Math.min(max, copy.size()))));
    }
}
