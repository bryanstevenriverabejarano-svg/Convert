package salve.core.privatefamily;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Map;

/**
 * Aplica la respuesta de /v1/family/status a la copia local de ubicaciones. El móvil manda la
 * versión que ya tiene; si el nodo responde «sin cambios», no viajan coordenadas ni se escribe nada.
 * Sin Android, para poder probarlo.
 */
public final class LocationSync {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[a-f0-9]{16}|none");

    private LocationSync() { }

    /** Versión que el móvil conoce de ese nodo (o null si nunca ha recibido nada). */
    public static String known(Map<String, String> versions, String nodeId) { return versions.get(nodeId); }

    /** Local receipt binds the authenticated node response to the exact cache snapshot sent
     * with that request. It is not a bearer token and does not grant network access. */
    public static final class RequestReceipt {
        public final String nodeId, knownVersion;
        private final String location;
        private final Long receivedAt;
        private RequestReceipt(String nodeId, String version, String location, Long receivedAt) {
            this.nodeId = nodeId; this.knownVersion = version; this.location = location; this.receivedAt = receivedAt;
        }
    }

    public static RequestReceipt request(Map<String, String> locations, Map<String, String> versions,
                                         Map<String, Long> receivedAt, String nodeId) {
        if (nodeId == null || nodeId.isEmpty()) throw new IllegalArgumentException("Nodo inválido");
        return new RequestReceipt(nodeId, versions.get(nodeId), locations.get(nodeId), receivedAt.get(nodeId));
    }

    /** Compatibility entry for a synchronous caller with no intervening cache updates. */
    public static boolean apply(Map<String, String> locations, Map<String, String> versions, Map<String, Long> receivedAt,
                                String nodeId, JsonObject response, long nowSeconds) {
        return apply(locations, versions, receivedAt, request(locations, versions, receivedAt, nodeId), response, nowSeconds);
    }

    /** Validates the entire response and request snapshot before updating any cache.
     * Hash versions are opaque, not counters: compare the request snapshot and capture time,
     * never lexicographic order. A withdrawal is explicitly null location + version "none". */
    public static boolean apply(Map<String, String> locations, Map<String, String> versions, Map<String, Long> receivedAt,
                                RequestReceipt receipt, JsonObject response, long nowSeconds) {
        if (receipt == null || !java.util.Objects.equals(receipt.knownVersion, versions.get(receipt.nodeId))
                || !java.util.Objects.equals(receipt.location, locations.get(receipt.nodeId))
                || !java.util.Objects.equals(receipt.receivedAt, receivedAt.get(receipt.nodeId)))
            throw new IllegalArgumentException("Respuesta de una solicitud obsoleta");
        String nodeId = receipt.nodeId;
        if (nowSeconds <= 0 || (receipt.receivedAt != null && nowSeconds < receipt.receivedAt))
            throw new IllegalArgumentException("Reloj de ubicación inválido");
        if (response == null || !number(response.get("protocol")) || !"1".equals(response.get("protocol").getAsString())
                || !bool(response.get("available"), true))
            throw new IllegalArgumentException("Estado de nodo inválido");
        JsonElement v = response.get("location_version");
        if (v == null || !v.isJsonPrimitive() || !v.getAsJsonPrimitive().isString())
            throw new IllegalArgumentException("Versión obligatoria");
        String version = v.getAsString();
        if (!REGEX_1.matcher(version).matches()) throw new IllegalArgumentException("Versión inválida");
        JsonElement unchanged = response.get("unchanged");
        if (unchanged != null && !bool(unchanged, true) && !bool(unchanged, false))
            throw new IllegalArgumentException("Indicador sin cambios inválido");
        if (bool(unchanged, true)) {
            if (!version.equals(receipt.knownVersion) || response.has("location"))
                throw new IllegalArgumentException("«Sin cambios» sin versión conocida o con datos");
            return false;
        }
        JsonElement raw = response.get("location");
        if (raw == null) throw new IllegalArgumentException("Falta ubicación o retirada explícita");
        if (raw.isJsonNull()) {
            if (!"none".equals(version)) throw new IllegalArgumentException("Retirada sin versión none");
            boolean changed = receipt.location != null || receipt.receivedAt == null || !"none".equals(receipt.knownVersion);
            if (!changed) return false;
            locations.remove(nodeId); receivedAt.put(nodeId, nowSeconds); versions.put(nodeId, version);
            return true;
        }
        if ("none".equals(version) || !raw.isJsonObject()) throw new IllegalArgumentException("Ubicación inválida");
        PrivateLocation location = PrivateLocation.parse(raw.getAsJsonObject(), nowSeconds);
        if (!location.fresh(nowSeconds))
            throw new IllegalArgumentException("Ubicación recibida caducada o futura");
        // Preserve only the withdrawal timestamp (no coordinates), so an old fix cannot revive.
        if ("none".equals(receipt.knownVersion) && (receipt.receivedAt == null
                || location.capturedAt <= receipt.receivedAt))
            throw new IllegalArgumentException("Ubicación anterior a la retirada");
        String json = location.json().toString();
        if (receipt.location != null) {
            PrivateLocation prior = null;
            try { prior = PrivateLocation.parse(JsonParser.parseString(receipt.location).getAsJsonObject(), nowSeconds); }
            catch (RuntimeException invalid) { /* A valid response can repair corrupted legacy cache. */ }
            if (prior != null && location.capturedAt < prior.capturedAt)
                throw new IllegalArgumentException("Ubicación recibida anterior a la conocida");
            if (version.equals(receipt.knownVersion) && !json.equals(receipt.location))
                throw new IllegalArgumentException("Contenido distinto con la misma versión");
        }
        if (json.equals(receipt.location) && version.equals(receipt.knownVersion)) return false;
        locations.put(nodeId, json); versions.put(nodeId, version); receivedAt.put(nodeId, nowSeconds);
        return true;
    }

    private static boolean bool(JsonElement value, boolean expected) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()
                && value.getAsBoolean() == expected;
    }
    private static boolean number(JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber();
    }

    /** Ubicación guardada si sigue vigente (un GPS caduca a los 15 min); null si no hay. */
    public static PrivateLocation current(Map<String, String> locations, String nodeId, long nowSeconds) {
        String json = locations.get(nodeId);
        if (json == null) return null;
        try {
            PrivateLocation location = PrivateLocation.parse(JsonParser.parseString(json).getAsJsonObject(), nowSeconds);
            return location.fresh(nowSeconds) ? location : null;
        } catch (RuntimeException unreadable) { return null; }
    }

    /** «Vitoria-Gasteiz · Casa» para la constelación; vacío si no hay datos. */
    public static String place(PrivateLocation location) {
        if (location == null) return "";
        String city = location.city.trim(), zone = location.zone.trim();
        if (city.isEmpty() && zone.isEmpty()) return "Ubicación compartida";
        return city.isEmpty() ? zone : zone.isEmpty() ? city : city + " · " + zone;
    }
}
