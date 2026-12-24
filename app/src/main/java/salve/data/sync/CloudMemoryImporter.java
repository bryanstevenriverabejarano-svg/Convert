package salve.data.sync;

import com.google.gson.*;
import java.util.*;
import salve.core.memory.MemoryProfileFact;
import salve.data.db.*;

/** Projects journal data into the same evidence store used by every conversation model.
 * Call inside a database transaction. No model calls, re-enqueueing or generated facts. */
public final class CloudMemoryImporter {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[a-z][a-z0-9_]{0,63}");

    private final RecuerdoDao memories;
    private final MemorySyncStateDao states;
    public CloudMemoryImporter(RecuerdoDao memories, MemorySyncStateDao states) {
        this.memories = memories; this.states = states;
    }

    /**
     * IDs of already-local profile rows about to be removed by a cloud tombstone.
     * The caller must only revoke them AFTER a successful Room transaction.
     * Deliberately leaves non-profile and malformed events untouched.
     */
    public static List<Integer> profileDeletionIds(String payload, RecuerdoDao memories) {
        if (payload == null || memories == null) return Collections.emptyList();
        try {
            JsonObject event = JsonParser.parseString(payload).getAsJsonObject();
            if (!event.has("type") || !"profile_delete".equals(event.get("type").getAsString())
                    || !event.has("category")) return Collections.emptyList();
            String category = event.get("category").getAsString();
            requireCategory(category);
            List<Integer> ids = memories.idsPorEtiqueta("profile:" + category);
            return ids == null ? Collections.emptyList() : ids;
        } catch (RuntimeException malformed) {
            return Collections.emptyList();
        }
    }

    /** Newer revisions (including deletions) must not wait behind old pages. */
    static void orderRestorePaths(List<String> paths) {
        paths.removeIf(path -> path == null || !path.endsWith(".json") || timestampFromEventPath(path) <= 0);
        paths.sort(Comparator.comparingLong(CloudMemoryImporter::timestampFromEventPath)
                .reversed().thenComparing(path -> path));
    }

    static long timestampFromEventPath(String path) {
        if (path == null) return 0L;
        try {
            String name = path.substring(path.lastIndexOf('/') + 1);
            int dash = name.indexOf('-');
            if (dash <= 0) return 0L;
            return Long.parseLong(name.substring(0, dash));
        } catch (Exception e) {
            return 0L;
        }
    }

    public boolean ingest(String payload, long fallbackTime) { return ingest(payload, fallbackTime, true); }

    public boolean ingest(String payload, long fallbackTime, boolean fromCloud) {
        JsonElement root = JsonParser.parseString(payload);
        if (!root.isJsonObject()) throw new IllegalArgumentException("Evento inválido");
        JsonObject event = root.getAsJsonObject();
        String type = string(event, "type", "");
        long time = number(event, "time_ms", fallbackTime);
        if (time <= 0 || time > System.currentTimeMillis() + 86400000L)
            throw new IllegalArgumentException("Fecha del recuerdo inválida");
        String text = string(event, "content", "").trim();
        String category = string(event, "category", "");
        if (type.equals("profile_delete")) {
            requireCategory(category);
            return profile(category, time, null);
        }
        boolean user = type.equals("user_message") || type.equals("voice_message");
        boolean memory = type.equals("memory") || type.equals("memoria_manual") || type.equals("memoria_auto");
        if (!user && !memory && !type.equals("profile")) return false;
        if (text.isEmpty() || text.length() > 64000) throw new IllegalArgumentException("Texto del recuerdo inválido");
        boolean legacy = type.equals("memoria_manual") || type.equals("memoria_auto");
        List<String> tags = tags(event);
        boolean derived = tags.contains("consolidacion_semantica") || tags.contains("sintesis_agente") || tags.contains("investigacion_publica")
                || tags.contains("fuentes_externas") || tags.contains("manifiesto") || tags.contains("identidad_creativa");
        // A profile must be an original declaration, not just an arbitrary profile:* tag.
        // The legacy explicit profile event is a typed declaration, but its category must match
        // the actual statement. A derived record or an arbitrary tag alone is never enough.
        boolean explicitProfile = type.equals("profile");
        if (explicitProfile) requireCategory(category);
        boolean declared = !derived && (user || explicitProfile || tags.contains("hecho_usuario"));
        MemoryProfileFact fact = declared ? MemoryProfileFact.parse(text) : null;
        if (explicitProfile && (fact == null || !category.equals(fact.getCategory())
                && !category.equals(MemoryProfileFact.legacyPreferenceCategory(text)))) {
            // Do not fall back to indexing a failed profile event as an ordinary memory: that
            // would bypass the tombstone and put forgotten text back into full-text search.
            return false;
        }
        if (fact != null) {
            category = fact.getCategory();
            String legacyCategory = MemoryProfileFact.legacyPreferenceCategory(text);
            if (!legacyCategory.isEmpty() && !legacyCategory.equals(category)) {
                MemorySyncStateEntity previous = states.get("profile:" + legacyCategory);
                if (previous != null && previous.deleted && previous.updatedAt >= time) return false;
            }
        }
        else if (!declared) category = "";
        else if (!type.equals("profile")) {
            category = "";
            for (String tag : tags) if (tag.startsWith("profile:")) {
                String candidate = tag.substring(8);
                // Structured declarations handled elsewhere (family/name of Salve/etc.) remain valid.
                if (candidate.startsWith("family_") || candidate.equals("self_name") || candidate.equals("relation"))
                    category = candidate;
            }
        }
        // Strip claims to a profile category that the typed source did not establish.
        final String acceptedCategory = category;
        tags.removeIf(tag -> tag.startsWith("profile:") && !tag.equals("profile:" + acceptedCategory));
        RecuerdoEntity record = new RecuerdoEntity();
        record.frase = text; record.timestamp = time; record.binario = "";
        record.emocion = string(event, "emotion", "neutral");
        record.intensidad = (int) Math.max(0, Math.min(10, number(event, "intensity", 5)));
        // Validate every data field before cleanup, so malformed legacy input cannot
        // partially mutate a journal-repair transaction that skips invalid entries.
        if (!category.isEmpty()) requireCategory(category);

        tags.add(fromCloud ? "pcloud" : "diario_local"); tags.add(type);
        if (!category.isEmpty()) {
            requireCategory(category);
            tags.add("profile:" + category); tags.add("hecho_usuario");
            record.etiquetas = serializeTags(tags);
            return profile(category, time, record);
        }
        record.etiquetas = serializeTags(tags);
        // Preserve distinct typed origins even when time and text coincide.
        // Old untyped transport duplicates remain the narrow legacy exception; a
        // typed legacy record with its own provenance is not automatically removed.
        if (legacy && salve.data.db.StoredMemoryTags.untypedLegacy(record.etiquetas)) {
            for (RecuerdoEntity row : candidates(time,text,true)) {
                java.util.Set<String> old = salve.data.db.StoredMemoryTags.parse(row.etiquetas);
                if (old != null && !old.contains("memoria_manual") && !old.contains("memoria_auto")) return false;
            }
        }
        List<RecuerdoEntity> exact=candidates(time,text,false);
        List<RecuerdoEntity> nearRows=type.equals("memory")?candidates(time,text,true):java.util.Collections.emptyList();
        boolean duplicate=false;
        for (RecuerdoEntity row : exact)
            if (salve.data.db.StoredMemoryTags.sameProvenance(row,record)) duplicate=true;
        for (RecuerdoEntity row : nearRows)
            if (salve.data.db.StoredMemoryTags.untypedLegacy(row.etiquetas)) memories.eliminarId(row.id);
        if(duplicate)return false;
        memories.insertRecuerdo(record);
        return true;
    }

    private List<RecuerdoEntity> candidates(long time,String text,boolean near) {
        List<RecuerdoEntity> out=new ArrayList<>();
        long after=0;
        for(;;) {
            List<RecuerdoEntity> page=near?memories.nearCandidates(time,text,after):memories.exactCandidates(time,text,after);
            if(page.isEmpty())return out;
            out.addAll(page);
            if(out.size()>4096)throw new IllegalStateException("Demasiados candidatos; no se deduplica un conjunto incompleto");
            after=page.get(page.size()-1).id;
        }
    }

    private boolean profile(String category, long time, RecuerdoEntity record) {
        String key = "profile:" + category;
        MemorySyncStateEntity state = states.get(key);
        RecuerdoEntity current = memories.ultimoPorEtiqueta(key);
        long latest = Math.max(state == null ? 0 : state.updatedAt, current == null ? 0 : current.timestamp);
        // A deletion wins a timestamp tie; old cloud snapshots cannot resurrect a forgotten fact.
        if (time < latest || (time == latest && (record != null || (state != null && state.deleted)))) return false;
        if (record == null) memories.eliminarPorEtiqueta(key);
        else memories.reemplazarPorEtiqueta(key, record);
        states.put(MemorySyncStateEntity.of(key, time, record == null));
        return true;
    }

    public static String serialize(RecuerdoEntity record) {
        JsonObject event = new JsonObject();
        event.addProperty("type", "memory"); event.addProperty("content", record.frase);
        event.addProperty("emotion", record.emocion); event.addProperty("intensity", record.intensidad);
        event.addProperty("tags", record.etiquetas == null ? "[]" : record.etiquetas);
        event.addProperty("time_ms", record.timestamp);
        return event.toString();
    }
    private static String serializeTags(List<String> tags) {
        Set<String> unique = new LinkedHashSet<>(tags);
        if (unique.size() > 50) throw new IllegalArgumentException("Etiquetas fuera de presupuesto");
        return new Gson().toJson(unique);
    }
    private static List<String> tags(JsonObject event) {
        List<String> result = new ArrayList<>();
        if (!event.has("tags") || event.get("tags").isJsonNull()) return result;
        JsonElement raw = event.get("tags");
        if (raw.isJsonPrimitive()) raw = JsonParser.parseString(raw.getAsString());
        if (!raw.isJsonArray() || raw.getAsJsonArray().size() > 50)
            throw new IllegalArgumentException("Etiquetas inválidas o fuera de presupuesto");
        for (JsonElement item : raw.getAsJsonArray()) {
            if (!item.isJsonPrimitive() || !item.getAsJsonPrimitive().isString())
                throw new IllegalArgumentException("Etiqueta inválida");
            String tag = item.getAsString();
            // Never truncate provenance or deletion-relevant categories. Reject atomically.
            if (tag.length() > 120) throw new IllegalArgumentException("Etiqueta fuera de presupuesto");
            result.add(tag);
        }
        return result;
    }
    private static String string(JsonObject event, String key, String fallback) {
        if (!event.has(key) || event.get(key).isJsonNull()) return fallback;
        if (!event.get(key).isJsonPrimitive() || !event.get(key).getAsJsonPrimitive().isString())
            throw new IllegalArgumentException("Campo de texto inválido");
        return event.get(key).getAsString();
    }
    private static long number(JsonObject event, String key, long fallback) {
        if (!event.has(key)) return fallback;
        try { return event.get(key).getAsBigDecimal().longValueExact(); }
        catch (RuntimeException invalid) { throw new IllegalArgumentException("Campo numérico inválido", invalid); }
    }
    private static void requireCategory(String category) {
        if (!REGEX_1.matcher(category).matches()) throw new IllegalArgumentException("Categoría inválida");
    }
}
