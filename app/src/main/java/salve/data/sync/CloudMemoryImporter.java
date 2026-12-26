package salve.data.sync;

import com.google.gson.*;
import java.util.*;
import salve.core.memory.EpisodeOrigin;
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
            List<Integer> ids = new ArrayList<>();
            List<Integer> current = memories.idsPorEtiqueta("profile:" + category);
            long time = number(event, "time_ms", 0);
            List<Integer> historical = time > 0 ? memories.historicalProfileIdsUntil("perfil_historico:" + category, time) : Collections.emptyList();
            if (current != null) ids.addAll(current);
            if (historical != null) ids.addAll(historical);
            return ids;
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
        // Explicit new journal metadata survives restore. Raw tags cannot forge it;
        // older records remain unknown, and modality cannot authenticate an author.
        EpisodeOrigin origin = user ? EpisodeOrigin.fromRawEvent(event) : EpisodeOrigin.fromMemoryEvent(event);
        tags = origin == null ? EpisodeOrigin.strip(tags) : origin.tags(tags);
        // Raw chat is queued before the conversation worker identifies the speaker.
        // Never reconstruct a profile from its wording, even if it includes forged tags.
        // Only a canonical writer record can carry owner provenance. Legacy profile
        // text is preserved as historical evidence without changing the current profile.
        boolean canonicalOwner = (type.equals("memory") || type.equals("profile"))
                && (origin == null || origin.isCanonicalMemory())
                && tags.contains("hecho_usuario") && tags.contains("autor_propietario_verificado")
                && !tags.contains("autor_desconocido") && !tags.contains("autor_invitado")
                && !tags.contains("ficcion") && !tags.contains("sintesis_agente")
                && !tags.contains("consolidacion_semantica") && !tags.contains("investigacion_publica")
                && !tags.contains("fuentes_externas") && !tags.contains("manifiesto")
                && !tags.contains("identidad_creativa");
        if (type.equals("profile")) requireCategory(category);
        if (!user) {
            for (String tag : tags) if (tag.startsWith("profile:")) {
                String taggedCategory = tag.substring(8);
                requireCategory(taggedCategory);
                if (!category.isEmpty() && !category.equals(taggedCategory))
                    throw new IllegalArgumentException("Categorías de perfil contradictorias");
                category = taggedCategory;
            }
        } else category = "";
        tags.removeIf(tag -> tag.startsWith("profile:"));
        if ("name".equals(category) && (salve.core.memory.MemoryWritePolicy.nonFactualNarrative(text)
                || salve.core.mind.Interlocutor.directNameDeclaration(text) == null)) canonicalOwner = false;
        if (!canonicalOwner) {
            tags.remove("autor_propietario_verificado");
            if (!category.isEmpty()) {
                requireCategory(category);
                MemorySyncStateEntity revision = states.get("profile:" + category);
                if (revision != null && revision.deleted && time <= revision.updatedAt) return false;
                tags.add("perfil_historico:" + category);
            }
            category = "";
        }
        if (user) {
            tags.remove("hecho_usuario");
            tags.add("autor_desconocido");
        }
        RecuerdoEntity record = new RecuerdoEntity();
        record.frase = text; record.timestamp = time; record.binario = "";
        record.emocion = string(event, "emotion", "neutral");
        record.intensidad = (int) Math.max(0, Math.min(10, number(event, "intensity", 5)));
        // Validate every data field before cleanup, so malformed legacy input cannot
        // partially mutate a journal-repair transaction that skips invalid entries.
        if (!category.isEmpty()) requireCategory(category);
        if (legacy && memories.canonicalNear(time, text) > 0) return false;
        if (type.equals("memory")) memories.deleteLegacyCopies(time, text);
        tags.add(fromCloud ? "pcloud" : "diario_local"); tags.add(type);
        if (!category.isEmpty()) {
            requireCategory(category);
            tags.add("profile:" + category); tags.add("hecho_usuario");
            record.etiquetas = new Gson().toJson(new LinkedHashSet<>(tags));
            return profile(category, time, record);
        }
        record.etiquetas = new Gson().toJson(new LinkedHashSet<>(tags));
        int duplicates = origin == null ? memories.countExact(time, text)
                : memories.countExactEpisode(time, text, origin.idTag(), origin.modalityTag(), origin.sourceTag());
        if (duplicates > 0) return false;
        memories.insertRecuerdo(record);
        return true;
    }

    private boolean profile(String category, long time, RecuerdoEntity record) {
        String key = "profile:" + category;
        MemorySyncStateEntity state = states.get(key);
        RecuerdoEntity current = memories.ultimoPorEtiqueta(key);
        long latest = Math.max(state == null ? 0 : state.updatedAt, current == null ? 0 : current.timestamp);
        // A deletion wins a timestamp tie; old cloud snapshots cannot resurrect a forgotten fact.
        if (time < latest || (time == latest && (record != null || (state != null && state.deleted)))) return false;
        if (record == null) {
            memories.eliminarPorEtiqueta(key);
            memories.deleteHistoricalProfileUntil("perfil_historico:" + category, time);
        } else memories.reemplazarPorEtiqueta(key, record);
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
    private static List<String> tags(JsonObject event) {
        List<String> result = new ArrayList<>();
        if (!event.has("tags") || event.get("tags").isJsonNull()) return result;
        JsonElement raw = event.get("tags");
        if (raw.isJsonPrimitive()) raw = JsonParser.parseString(raw.getAsString());
        if (!raw.isJsonArray()) throw new IllegalArgumentException("Etiquetas inválidas");
        for (JsonElement item : raw.getAsJsonArray()) {
            if (!item.isJsonPrimitive() || !item.getAsJsonPrimitive().isString())
                throw new IllegalArgumentException("Etiqueta inválida");
            String tag = item.getAsString();
            if (tag.length() <= 120 && result.size() < 50) result.add(tag);
        }
        return result;
    }
    private static String string(JsonObject event, String key, String fallback) {
        if (!event.has(key) || event.get(key).isJsonNull()) return fallback;
        if (!event.get(key).isJsonPrimitive()) throw new IllegalArgumentException("Campo de texto inválido");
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
