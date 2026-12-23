package salve.core.text;

import com.google.gson.*;
import com.google.gson.stream.*;
import java.io.StringReader;

/** Bounded JSON parser: reject duplicate keys, trailing content and lenient syntax. */
public final class StrictJson {
    private StrictJson() {}
    public static JsonElement parse(String json, int max) throws Exception {
        if (json == null || json.length() > max || json.trim().isEmpty()) throw new IllegalArgumentException("JSON vacío o demasiado grande.");
        try (JsonReader reader = new JsonReader(new StringReader(json))) {
            reader.setStrictness(Strictness.STRICT);
            JsonElement result = readElement(reader, 0);
            if (reader.peek() != JsonToken.END_DOCUMENT) throw new IllegalArgumentException("Contenido adicional.");
            return result;
        }
    }

    private static JsonElement readElement(JsonReader reader, int depth) throws Exception {
        if (depth > 10) throw new IllegalArgumentException("JSON demasiado profundo.");
        switch (reader.peek()) {
            case BEGIN_OBJECT:
                JsonObject object = new JsonObject();
                reader.beginObject();
                while (reader.hasNext()) {
                    String name = reader.nextName();
                    if (object.has(name)) throw new IllegalArgumentException("Clave duplicada.");
                    object.add(name, readElement(reader, depth + 1));
                }
                reader.endObject();
                return object;
            case BEGIN_ARRAY:
                JsonArray array = new JsonArray();
                reader.beginArray();
                while (reader.hasNext()) {
                    if (array.size() >= 200) throw new IllegalArgumentException("Lista demasiado grande.");
                    array.add(readElement(reader, depth + 1));
                }
                reader.endArray();
                return array;
            case STRING: return new JsonPrimitive(reader.nextString());
            case BOOLEAN: return new JsonPrimitive(reader.nextBoolean());
            case NUMBER: return new JsonPrimitive(new java.math.BigDecimal(reader.nextString()));
            case NULL: reader.nextNull(); return com.google.gson.JsonNull.INSTANCE;
            default: throw new IllegalArgumentException("JSON inválido.");
        }
    }

}
