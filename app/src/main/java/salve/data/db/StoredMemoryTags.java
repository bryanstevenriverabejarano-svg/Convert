package salve.data.db;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.util.LinkedHashSet;
import java.util.Set;

/** Parse metadata as data. A substring in an arbitrary tag does not authorize identity access. */
public final class StoredMemoryTags {
    private StoredMemoryTags() { }

    public static Set<String> parse(String json) {
        Set<String> out = new LinkedHashSet<>();
        if (json == null) return out;
        if (json.length() > 8192) return null;
        try {
            com.google.gson.stream.JsonReader reader=new com.google.gson.stream.JsonReader(new java.io.StringReader(json));
            reader.setStrictness(com.google.gson.Strictness.STRICT);
            JsonElement root=JsonParser.parseReader(reader);
            if(reader.peek()!=com.google.gson.stream.JsonToken.END_DOCUMENT)return null;
            if (!root.isJsonArray()) return null;
            for (JsonElement value : root.getAsJsonArray()) {
                if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) return null;
                String tag = value.getAsString();
                if (tag.length() > 120 || out.size() >= 128 && !out.contains(tag)) return null;
                out.add(tag);
            }
            return out;
        } catch (java.io.IOException | RuntimeException invalid) { return null; }
    }

    public static boolean contains(String raw, String tag) {
        Set<String> tags = parse(raw);
        return tags != null && tags.contains(tag);
    }

    public static boolean profile(String raw) {
        Set<String> tags = parse(raw);
        if (tags == null) return false;
        for (String tag : tags) if (tag.matches("profile:[a-z][a-z0-9_]{0,63}")) return true;
        return false;
    }

    /** Malformed metadata never qualifies as personal/shared chronology. */
    public static boolean sharedCandidate(String raw) {
        Set<String> tags=parse(raw);
        if(tags==null)return false;
        for(String tag:new String[]{"manifiesto","identidad_creativa","investigacion_publica","fuentes_externas","sintesis_agente","consolidacion_semantica"})
            if(tags.contains(tag))return false;
        return true;
    }

    /** Coarse SQL candidate matching still verifies each complete JSON item before using it. */
    public static String encoded(String tag) {
        if (tag == null || tag.isEmpty() || tag.length() > 120) throw new IllegalArgumentException("Etiqueta inválida");
        return new Gson().toJson(tag);
    }

    public static boolean sameProvenance(RecuerdoEntity a, RecuerdoEntity b) {
        if (a == null || b == null || a.timestamp != b.timestamp || !java.util.Objects.equals(a.frase,b.frase)
                || !java.util.Objects.equals(a.emocion,b.emocion) || a.intensidad != b.intensidad) return false;
        Set<String> left=parse(a.etiquetas),right=parse(b.etiquetas);
        if(left==null || right==null) return false;
        // Transport copies of a canonical event are not different authors. Typed source
        // markers (user_message, voice_message, source IDs, external claims) stay intact.
        for(String tag:new String[]{"pcloud","diario_local","memory"}) {left.remove(tag);right.remove(tag);}
        return left.equals(right);
    }

    public static boolean untypedLegacy(String raw) {
        Set<String> tags=parse(raw);
        if(tags==null || !(tags.contains("pcloud") || tags.contains("diario_local")))return false;
        boolean legacy=tags.contains("memoria_manual")||tags.contains("memoria_auto");
        tags.remove("pcloud");tags.remove("diario_local");tags.remove("memoria_manual");tags.remove("memoria_auto");
        return legacy && tags.isEmpty();
    }
}
