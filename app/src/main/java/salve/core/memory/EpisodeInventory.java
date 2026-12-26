package salve.core.memory;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.regex.Pattern;

/** Read-only projection of an existing local journal. No content, cloud paths or media are copied. */
public final class EpisodeInventory {
    static final int MAX_EVENTS = 200;
    private static final Pattern PHOTO_ID = Pattern.compile("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}");
    private EpisodeInventory() {}

    public static final class Entry {
        public final long id;
        public final long at;
        public final String payload;
        public Entry(long id, long at, String payload) {
            this.id = id; this.at = at; this.payload = payload;
        }
    }

    /** The caller supplies the latest bounded window; journal IDs are installation-local. */
    public static JsonObject project(List<Entry> entries) {
        List<Entry> ordered = new ArrayList<>(entries);
        ordered.sort(Comparator.comparingLong((Entry e) -> e.at).reversed()
                .thenComparing(Comparator.comparingLong((Entry e) -> e.id).reversed()));
        JsonArray events = new JsonArray();
        JsonArray links = new JsonArray();
        Map<String, List<EpisodeReference>> episodeRefs = new LinkedHashMap<>();
        int unresolvedVisual = 0;
        for (Entry entry : ordered.subList(0, Math.min(MAX_EVENTS, ordered.size()))) {
            JsonObject item = new JsonObject();
            String source = "evt:" + entry.id;
            item.addProperty("id", source);
            item.addProperty("time_ms", entry.at);
            item.addProperty("kind", "unknown");
            item.addProperty("origin_modality", "unknown");
            try {
                JsonObject event = JsonParser.parseString(entry.payload).getAsJsonObject();
                String type = string(event, "type");
                if ("memory".equals(type)) {
                    item.addProperty("kind", "text_record");
                    addEpisodeReference(item, source, EpisodeOrigin.fromMemoryEvent(event), false, episodeRefs);
                } else if ("user_message".equals(type) || "voice_message".equals(type)) {
                    EpisodeOrigin origin = EpisodeOrigin.fromRawEvent(event);
                    if (origin != null) {
                        item.addProperty("kind", "text_record");
                        addEpisodeReference(item, source, origin, true, episodeRefs);
                    }
                } else if ("visual_memory".equals(type)) {
                    item.addProperty("kind", "visual_record_event");
                    JsonObject photo = event.getAsJsonObject("visual_record");
                    String photoId = string(photo, "id");
                    long revision = positiveLong(photo, "revision");
                    long created = positiveLong(photo, "createdAt");
                    JsonElement localOnly = photo.get("localOnly");
                    if (PHOTO_ID.matcher(photoId).matches() && revision > 0
                            && entry.at > 0 && created == entry.at && positiveLong(event, "time_ms") == entry.at
                            && localOnly != null && localOnly.isJsonPrimitive() && localOnly.getAsJsonPrimitive().isBoolean()) {
                        item.addProperty("origin_modality", "image_record");
                        // This verifies the structural reference, not available pixels or identity.
                        JsonObject link = new JsonObject();
                        link.addProperty("source", source);
                        link.addProperty("target", "visual:" + photoId);
                        link.addProperty("relation", "exact_record_reference");
                        link.addProperty("revision", revision);
                        link.addProperty("local_only_declared", localOnly.getAsBoolean());
                        links.add(link);
                    } else {
                        unresolvedVisual++;
                    }
                } else if ("profile_delete".equals(type)) {
                    item.addProperty("kind", "profile_deletion");
                }
            } catch (RuntimeException malformed) {
                if ("visual_record_event".equals(string(item, "kind"))) unresolvedVisual++;
            }
            events.add(item);
        }
        JsonObject manifest = new JsonObject();
        manifest.addProperty("schema_version", 1);
        manifest.addProperty("kind", "local_journal_inventory");
        manifest.addProperty("event_window_limit", MAX_EVENTS);
        manifest.addProperty("id_scope", "installation_local");
        manifest.addProperty("complete_archive", false);
        manifest.addProperty("verified_links_scope", "structural_reference_only");
        manifest.addProperty("audio_linkage_available", false);
        manifest.addProperty("unresolved_visual_events", unresolvedVisual);
        manifest.add("events", events);
        manifest.add("verified_links", links);
        manifest.add("episode_links", episodeLinks(episodeRefs));
        // Legacy times alone do not identify a shared episode or support a semantic association.
        manifest.add("approximate_associations", new JsonArray());
        return manifest;
    }

    private static final class EpisodeReference {
        final String source, modality;
        final boolean raw;
        EpisodeReference(String source, String modality, boolean raw) {
            this.source = source; this.modality = modality; this.raw = raw;
        }
    }

    private static void addEpisodeReference(JsonObject item, String source, EpisodeOrigin origin, boolean raw,
                                            Map<String,List<EpisodeReference>> refs) {
        if (origin == null) return;
        String episode = "episode:" + origin.id();
        item.addProperty("origin_modality", origin.modality());
        item.addProperty("episode_ref", episode);
        item.addProperty("text_source", raw ? "raw_conversation"
                : origin.isCanonicalMemory() ? "canonical_memory" : "raw_transcript_copy");
        // A restored raw transcript may itself be re-serialized as a text memory.
        // It is still a copy of the input, not a canonical declaration written by the motor.
        if (!raw && !origin.isCanonicalMemory()) return;
        refs.computeIfAbsent(episode, ignored -> new ArrayList<>())
                .add(new EpisodeReference(source, origin.modality(), raw));
    }

    /** Only links a unique raw event to canonical memories bearing the same explicit ID
     * and modality. No timestamp, text, identity claims or media are compared. */
    private static JsonArray episodeLinks(Map<String,List<EpisodeReference>> groups) {
        JsonArray links = new JsonArray();
        for (Map.Entry<String,List<EpisodeReference>> group : groups.entrySet()) {
            EpisodeReference raw = null;
            boolean ambiguous = false;
            String modality = group.getValue().get(0).modality;
            for (EpisodeReference ref : group.getValue()) {
                if (!modality.equals(ref.modality) || (ref.raw && raw != null)) { ambiguous = true; break; }
                if (ref.raw) raw = ref;
            }
            if (ambiguous || raw == null) continue;
            for (EpisodeReference ref : group.getValue()) if (!ref.raw && !raw.source.equals(ref.source)) {
                JsonObject link = new JsonObject();
                link.addProperty("source", raw.source);
                link.addProperty("target", ref.source);
                link.addProperty("episode_ref", group.getKey());
                link.addProperty("relation", "explicit_shared_episode_reference");
                links.add(link);
            }
        }
        return links;
    }

    private static String string(JsonObject object, String field) {
        JsonElement element = object.get(field);
        return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()
                ? element.getAsString() : "";
    }

    private static long positiveLong(JsonObject object, String field) {
        JsonElement element = object.get(field);
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) return -1;
        try {
            long value = element.getAsBigDecimal().longValueExact();
            return value > 0 ? value : -1;
        } catch (ArithmeticException | NumberFormatException invalid) { return -1; }
    }
}
