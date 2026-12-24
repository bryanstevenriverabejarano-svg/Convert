package salve.data.salvente;

import androidx.room.TypeConverter;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import salve.core.salvente.SalventeTrait;
import salve.core.salvente.SalventeCapability;

/** Validate persisted metadata before exposing it as a valid profile. */
public final class SalventeConverters {
    private static final Gson GSON = new Gson();
    private static final int MAX_JSON = 4096;

    private static JsonElement parse(String json) {
        if (json == null || json.length() > MAX_JSON) throw invalid();
        try { return JsonParser.parseString(json); }
        catch (RuntimeException malformed) { throw invalid(); }
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Metadatos locales no válidos.");
    }

    @TypeConverter public static String traitsToJson(Map<String, Double> traits) {
        String json = GSON.toJson(traits);
        traitsFromJson(json);
        return json;
    }

    @TypeConverter public static Map<String, Double> traitsFromJson(String json) {
        JsonElement element = parse(json);
        if (!element.isJsonObject()) throw invalid();
        Map<String, Double> value = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
            JsonElement number = entry.getValue();
            if (SalventeTrait.fromKey(entry.getKey()) == null || !number.isJsonPrimitive()
                    || !number.getAsJsonPrimitive().isNumber()) throw invalid();
            double trait = number.getAsDouble();
            if (!Double.isFinite(trait) || trait < 0 || trait > 1) throw invalid();
            value.put(entry.getKey(), trait);
        }
        if (value.size() > SalventeTrait.values().length) throw invalid();
        return value;
    }

    @TypeConverter public static String listToJson(List<String> list) {
        String json = GSON.toJson(list);
        listFromJson(json);
        return json;
    }

    @TypeConverter public static List<String> listFromJson(String json) {
        JsonElement element = parse(json);
        if (!element.isJsonArray() || element.getAsJsonArray().size() > SalventeCapability.MAX) throw invalid();
        List<String> value = new ArrayList<>();
        for (JsonElement entry : element.getAsJsonArray()) {
            if (!entry.isJsonPrimitive() || !entry.getAsJsonPrimitive().isString()) throw invalid();
            String cap = entry.getAsString();
            if (SalventeCapability.fromKey(cap) == null || value.contains(cap)) throw invalid();
            value.add(cap);
        }
        return value;
    }
}
