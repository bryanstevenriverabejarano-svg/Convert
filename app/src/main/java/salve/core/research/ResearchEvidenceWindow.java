package salve.core.research;

import com.google.gson.*;
import java.text.BreakIterator;
import java.util.*;

/** A bounded, immutable view of literal page excerpts. Selection does not establish truth. */
final class ResearchEvidenceWindow {
    private static final int MAX_SPANS = 48;
    // Three offered excerpts must always fit the independent 500-character citation limit.
    private static final int MAX_LENGTH = 160;
    private final Map<String,String> offered;
    private final String prompt;

    private ResearchEvidenceWindow(Map<String,String> offered, String prompt) {
        this.offered = Collections.unmodifiableMap(new LinkedHashMap<>(offered));
        this.prompt = prompt;
    }

    static ResearchEvidenceWindow build(String text, String topic, String prefix, JsonObject metadata, int budget) {
        String normalized = normalize(text);
        List<String> spans = spans(normalized);
        Set<String> anchors = ResearchQueryGrounding.terms(topic);
        // Stable ordering retains the original sequence for ties.
        spans.sort(Comparator.comparingInt((String span) -> score(span, anchors)).reversed());
        JsonObject data = metadata.deepCopy();
        JsonObject excerpts = new JsonObject();
        data.add("excerpts", excerpts);
        Map<String,String> offered = new LinkedHashMap<>();
        for (String span : spans) {
            if (offered.size() >= MAX_SPANS) break;
            String id = "E" + (offered.size() + 1);
            excerpts.addProperty(id, span);
            if (prefix.length() + data.toString().length() > budget) {
                excerpts.remove(id);
                continue;
            }
            offered.put(id, span);
        }
        return new ResearchEvidenceWindow(offered, prefix + data);
    }

    String prompt() { return prompt; }
    boolean isEmpty() { return offered.isEmpty(); }

    JsonObject validate(String reply) {
        JsonObject selected = ResearchJson.object(reply);
        if (selected.size() != 2) throw new IllegalArgumentException("FIELDS");
        boolean relevant = ResearchJson.bool(selected, "relevant");
        JsonElement ids = selected.get("ids");
        if (ids == null || !ids.isJsonArray() || ids.getAsJsonArray().size() > 3) throw new IllegalArgumentException("IDS");
        JsonArray quotes = new JsonArray();
        Set<String> seen = new HashSet<>();
        int count = 0;
        for (JsonElement element : ids.getAsJsonArray()) {
            if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) throw new IllegalArgumentException("ID_TYPE");
            String id = element.getAsString();
            String quote = offered.get(id);
            if (quote == null) throw new IllegalArgumentException("UNKNOWN_ID");
            if (!seen.add(id)) throw new IllegalArgumentException("DUPLICATE_ID");
            count += quote.length();
            quotes.add(quote);
        }
        if (count > 500) throw new IllegalArgumentException("QUOTE_BUDGET");
        if (relevant != !quotes.isEmpty()) throw new IllegalArgumentException("INCONSISTENT_SELECTION");
        JsonObject note = new JsonObject();
        note.addProperty("relevant", relevant);
        note.addProperty("identity", "not_applicable");
        note.addProperty("identity_quote", "");
        note.add("quotes", quotes);
        return note;
    }

    // Only fixed codes are logged; never log malformed model text or page contents.
    static String failureCategory(IllegalArgumentException failure) {
        String code = failure.getMessage();
        if (code != null && Arrays.asList("FIELDS", "IDS", "ID_TYPE", "UNKNOWN_ID",
                "DUPLICATE_ID", "QUOTE_BUDGET", "INCONSISTENT_SELECTION").contains(code)) return code;
        return "INVALID_JSON_OR_SCHEMA";
    }

    private static int score(String span, Set<String> anchors) {
        Set<String> terms = ResearchQueryGrounding.terms(span);
        terms.retainAll(anchors);
        return terms.size();
    }

    private static List<String> spans(String text) {
        Set<String> unique = new LinkedHashSet<>();
        BreakIterator sentences = BreakIterator.getSentenceInstance(Locale.ROOT);
        sentences.setText(text);
        for (int start = sentences.first(), end = sentences.next(); end != BreakIterator.DONE;
             start = end, end = sentences.next()) {
            String sentence = text.substring(start, end).trim();
            while (!sentence.isEmpty()) {
                int stop = Math.min(sentence.length(), MAX_LENGTH);
                if (stop < sentence.length()) {
                    int space = sentence.lastIndexOf(' ', stop);
                    if (space > 12) stop = space;
                    // Do not bisect a UTF-16 surrogate pair.
                    if (stop > 0 && Character.isHighSurrogate(sentence.charAt(stop - 1))) stop--;
                }
                String piece = sentence.substring(0, stop).trim();
                if (piece.length() >= 12) unique.add(piece);
                sentence = sentence.substring(stop).trim();
            }
        }
        return new ArrayList<>(unique);
    }

    private static String normalize(String value) {
        return value == null ? "" : value.replaceAll("\\s+", " ").trim();
    }
}
