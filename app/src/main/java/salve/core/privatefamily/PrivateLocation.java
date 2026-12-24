package salve.core.privatefamily;

import com.google.gson.JsonObject;

/** A single owner-approved fix, never a location history. Time is UTC epoch seconds. */
public final class PrivateLocation {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("(?s).*[\\p{Cntrl}].*");

    public static final long GPS_TTL = 900;
    public final double latitude, longitude, accuracy;
    public final String city, zone, source;
    public final long capturedAt;
    public PrivateLocation(double latitude, double longitude, String city, String zone, String source, long capturedAt, double accuracy, long now) {
        if (!Double.isFinite(latitude) || latitude < -90 || latitude > 90 || !Double.isFinite(longitude) || longitude < -180 || longitude > 180
                || !Double.isFinite(accuracy) || accuracy < 0 || accuracy > 100000 || capturedAt <= 0 || now <= 0 || (capturedAt > now && capturedAt - now > 60)
                || !("static".equals(source) || "gps".equals(source)) || !label(city) || !label(zone))
            throw new IllegalArgumentException("Coordenadas o fecha inválidas");
        this.latitude = latitude; this.longitude = longitude; this.city = city; this.zone = zone;
        this.source = source; this.capturedAt = capturedAt; this.accuracy = accuracy;
    }
    private static boolean label(String value) { return value != null && value.length() <= 100 && !REGEX_1.matcher(value).matches()
            && value.codePoints().noneMatch(c -> Character.isISOControl(c)
                || Character.getType(c) == Character.FORMAT
                || Character.getType(c) == Character.LINE_SEPARATOR
                || Character.getType(c) == Character.PARAGRAPH_SEPARATOR); }
    public boolean fresh(long now) { return now >= capturedAt && (!source.equals("gps") || now - capturedAt <= GPS_TTL); }
    public JsonObject json() {
        JsonObject result = new JsonObject(); result.addProperty("latitude", latitude); result.addProperty("longitude", longitude);
        result.addProperty("city", city); result.addProperty("zone", zone); result.addProperty("source", source);
        result.addProperty("captured_at", capturedAt); result.addProperty("accuracy_m", accuracy); return result;
    }
    private static String string(JsonObject json, String name) {
        com.google.gson.JsonElement value = json.get(name);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString())
            throw new IllegalArgumentException("Campo de ubicación inválido");
        return value.getAsString();
    }
    private static java.math.BigDecimal number(JsonObject json, String name) {
        com.google.gson.JsonElement value = json.get(name);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())
            throw new IllegalArgumentException("Campo de ubicación inválido");
        if (value.getAsString().length() > 40) throw new IllegalArgumentException("Número de ubicación inválido");
        return value.getAsBigDecimal();
    }
    public static PrivateLocation parse(JsonObject json, long now) {
        if (json == null) throw new IllegalArgumentException("Ubicación inválida");
        try {
            return new PrivateLocation(number(json, "latitude").doubleValue(), number(json, "longitude").doubleValue(),
                    string(json, "city"), string(json, "zone"), string(json, "source"),
                    number(json, "captured_at").longValueExact(), number(json, "accuracy_m").doubleValue(), now);
        } catch (ArithmeticException malformed) { throw new IllegalArgumentException("Fecha de ubicación inválida", malformed); }
    }
}
