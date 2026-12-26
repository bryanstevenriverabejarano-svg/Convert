package salve.presentation.ui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A read-only view over the current in-memory reflection buffer, newest registration first. */
final class ReflectionBrowser {
    private List<String> snapshot = Collections.emptyList();
    private int index;

    /** Refresh only on opening: incoming reflections cannot reshuffle an existing reading session. */
    void open(List<String> oldestFirst) {
        List<String> copy = new ArrayList<>();
        if (oldestFirst != null) {
            for (int i = oldestFirst.size() - 1; i >= 0; i--) {
                String text = oldestFirst.get(i);
                if (text != null && !text.trim().isEmpty()) copy.add(text);
            }
        }
        snapshot = Collections.unmodifiableList(copy);
        index = 0;
    }

    void next() {
        if (snapshot.size() > 1) index = (index + 1) % snapshot.size();
    }

    String current() { return snapshot.isEmpty() ? null : snapshot.get(index); }
    int position() { return snapshot.isEmpty() ? 0 : index + 1; }
    int size() { return snapshot.size(); }
}
