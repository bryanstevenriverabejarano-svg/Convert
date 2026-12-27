package salve.presentation.ui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import salve.core.mind.SelfModel;
import salve.core.mind.SelfModelJournal;

/** A stable read-only snapshot of recorded reflections. Never generates or persists them. */
final class ReflectionBrowser {
    private static final class Entry {
        final String text, detail;
        final long at;

        Entry(String text, String detail, long at) {
            this.text = text; this.detail = detail; this.at = at;
        }
    }

    private List<Entry> snapshot = Collections.emptyList();
    private int index;
    private boolean journalReadable = true;
    private int legacyOmitted;

    /** Legacy RAM has no stable ID or registration time; retain its existing navigation. */
    void open(List<String> oldestFirst) {
        List<Entry> copy = new ArrayList<>();
        if (oldestFirst != null) {
            for (int i = oldestFirst.size() - 1; i >= 0; i--) {
                String text = oldestFirst.get(i);
                if (text != null && !text.trim().isEmpty())
                    copy.add(new Entry(text, text + "\n\nOrigen: búfer RAM antiguo (fecha y persistencia no comprobadas).", 0));
            }
        }
        snapshot = Collections.unmodifiableList(copy);
        index = 0;
        journalReadable = true;
        legacyOmitted = 0;
    }

    /** Uses only the committed journal snapshot; construction reads its Store, never applies a patch. */
    void openPersistent(SelfModelJournal.Store store, List<String> oldestFirst) {
        SelfModelJournal journal = new SelfModelJournal(store, () -> 0L);
        boolean readable = journal.loadFailure() == null;
        openJournal(readable ? journal.thoughts() : Collections.emptyList(), readable, oldestFirst);
    }

    private void openJournal(List<SelfModel.Thought> thoughts, boolean readable, List<String> oldestFirst) {
        List<Entry> copy = new ArrayList<>();
        // Iterate newest registration first, then stable chronological sort for equal timestamps.
        if (thoughts != null) for (int i = thoughts.size() - 1; i >= 0; i--) {
            SelfModel.Thought thought = thoughts.get(i);
            if (thought == null || !"reflexión".equals(thought.origin) || thought.text == null
                    || thought.text.trim().isEmpty()) continue;
            String detail = thought.text + "\n\nOrigen registrado: reflexión\nFecha (UTC): "
                    + (thought.createdAt > 0 ? java.time.Instant.ofEpochMilli(thought.createdAt).toString() : "no registrada");
            List<String> refs = new ArrayList<>();
            if (thought.sources != null) for (String ref : thought.sources)
                if (ref != null && !ref.trim().isEmpty()) refs.add(ref);
            detail += refs.isEmpty() ? "\nSin referencias registradas."
                    : "\nReferencias registradas (no verificadas en esta vista): " + String.join(", ", refs);
            copy.add(new Entry(thought.text, detail, thought.createdAt));
        }
        copy.sort(Comparator.comparingLong((Entry entry) -> entry.at).reversed());

        // The old RAM buffer has only formatted strings and no IDs/dates. We cannot safely
        // interleave it chronologically, or decide if two equal-looking entries are one event.
        // Keep it as a clearly labelled fallback rather than silently merging or duplicating.
        if (copy.isEmpty()) open(oldestFirst);
        else {
            snapshot = Collections.unmodifiableList(copy);
            index = 0;
            legacyOmitted = 0;
            if (oldestFirst != null) for (String old : oldestFirst)
                if (old != null && !old.trim().isEmpty()) legacyOmitted++;
        }
        journalReadable = readable;
    }

    void next() { if (snapshot.size() > 1) index = (index + 1) % snapshot.size(); }
    String current() { return snapshot.isEmpty() ? null : snapshot.get(index).text; }

    String currentDetail() {
        if (snapshot.isEmpty()) return null;
        String note = journalReadable ? "" : "\n\nEl diario persistente no está disponible; sólo se muestra el búfer RAM.";
        if (legacyOmitted > 0) note += "\n\nBúfer RAM: " + legacyOmitted
                + " entradas no combinadas con el diario, porque no conservan fecha ni ID común.";
        return snapshot.get(index).detail + note;
    }

    String emptyMessage() {
        return journalReadable
                ? "No hay textos de reflexión registrados disponibles. El contador de ciclos no equivale a textos conservados. Esta vista no genera nuevas reflexiones."
                : "No se pudo leer el diario persistente y no hay reflexiones en el búfer RAM actual. Esta vista no genera nuevas reflexiones.";
    }

    int position() { return snapshot.isEmpty() ? 0 : index + 1; }
    int size() { return snapshot.size(); }
}
