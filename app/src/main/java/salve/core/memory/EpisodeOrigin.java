package salve.core.memory;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/** Explicit provenance for a single dispatched user text or voice transcription.
 * The UUID is generated at dispatch, not from content, dates, identity or media.
 * A voice transcript never implies an audio file. */
public final class EpisodeOrigin {
    private static final String ID_TAG = "episode_id:";
    private static final String MODALITY_TAG = "origin_modality:";
    private static final String SOURCE_TAG = "episode_source:";
    private static final String CANONICAL = "canonical_memory";
    private static final String RAW = "raw_conversation";
    private static final Pattern ID = Pattern.compile("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}");
    public static final String WRITTEN = "written";
    public static final String VOICE_TRANSCRIPT = "voice_transcript";

    private final String id;
    private final String modality;
    private final String sourceKind;
    private EpisodeOrigin(String id, String modality, String sourceKind) {
        this.id = id;
        this.modality = modality;
        this.sourceKind = sourceKind;
    }

    public static EpisodeOrigin dispatch(boolean voice) {
        return new EpisodeOrigin(UUID.randomUUID().toString(), voice ? VOICE_TRANSCRIPT : WRITTEN, CANONICAL);
    }

    public String id() { return id; }
    public String modality() { return modality; }
    public boolean isCanonicalMemory() { return CANONICAL.equals(sourceKind); }
    public String idTag() { return ID_TAG + id; }
    public String modalityTag() { return MODALITY_TAG + modality; }
    public String sourceTag() { return SOURCE_TAG + sourceKind; }
    public boolean matchesInput(boolean voice) {
        return (voice ? VOICE_TRANSCRIPT : WRITTEN).equals(modality);
    }

    public List<String> tags(Collection<String> existing) {
        List<String> result = strip(existing);
        result.add(idTag());
        result.add(modalityTag());
        result.add(sourceTag());
        return result;
    }

    public static List<String> strip(Collection<String> existing) {
        List<String> result = new ArrayList<>();
        if (existing != null) for (String tag : existing)
            if (tag != null && !tag.startsWith(ID_TAG) && !tag.startsWith(MODALITY_TAG) && !tag.startsWith(SOURCE_TAG)) result.add(tag);
        return result;
    }

    /** Legacy/raw events with no explicit fields are intentionally unknown. */
    public static EpisodeOrigin fromRawEvent(JsonObject event) {
        String type = string(event, "type");
        String modality = string(event, "origin_modality");
        if (!(("user_message".equals(type) && WRITTEN.equals(modality))
                || ("voice_message".equals(type) && VOICE_TRANSCRIPT.equals(modality)))) return null;
        return validated(string(event, "episode_id"), modality, RAW);
    }

    /** Canonical records carry the same explicit fields in bounded Room tags. */
    public static EpisodeOrigin fromTags(Collection<String> tags) {
        if (tags == null || tags.size() > 50) return null;
        String id = null, modality = null, sourceKind = null;
        for (String tag : tags) {
            if (tag == null) continue;
            if (tag.startsWith(ID_TAG)) {
                if (id != null) return null;
                id = tag.substring(ID_TAG.length());
            } else if (tag.startsWith(MODALITY_TAG)) {
                if (modality != null) return null;
                modality = tag.substring(MODALITY_TAG.length());
            } else if (tag.startsWith(SOURCE_TAG)) {
                if (sourceKind != null) return null;
                sourceKind = tag.substring(SOURCE_TAG.length());
            }
        }
        return validated(id, modality, sourceKind);
    }

    public static EpisodeOrigin fromMemoryEvent(JsonObject event) {
        if (!"memory".equals(string(event, "type"))) return null;
        try {
            JsonElement raw = event.get("tags");
            if (raw == null) return null;
            if (raw.isJsonPrimitive() && raw.getAsJsonPrimitive().isString()) {
                if (raw.getAsString().length() > 8192) return null;
                raw = JsonParser.parseString(raw.getAsString());
            }
            if (!raw.isJsonArray() || raw.getAsJsonArray().size() > 50) return null;
            List<String> tags = new ArrayList<>();
            for (JsonElement element : raw.getAsJsonArray()) {
                if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) return null;
                tags.add(element.getAsString());
            }
            return fromTags(tags);
        } catch (RuntimeException malformed) {
            return null;
        }
    }

    private static EpisodeOrigin validated(String id, String modality, String sourceKind) {
        if (id == null || !ID.matcher(id).matches()
                || !(WRITTEN.equals(modality) || VOICE_TRANSCRIPT.equals(modality))
                || !(CANONICAL.equals(sourceKind) || RAW.equals(sourceKind))) return null;
        return new EpisodeOrigin(id, modality, sourceKind);
    }

    private static String string(JsonObject object, String field) {
        if (object == null) return "";
        JsonElement element = object.get(field);
        return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()
                ? element.getAsString() : "";
    }
}
