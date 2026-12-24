package salve.data.sync;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** A grant is a single explicit user decision for a verified destination; no migration/replay of old grants. */
public final class CloudOutboxPolicy {
    public static final int MAX_TRIES = 5, MAX_BATCH = 32, MAX_PENDING = 512, MAX_PAYLOAD_BYTES = 64_000;
    private static final String RECEIPT_PREFIX = "outbox_grant_v1:";
    private CloudOutboxPolicy() {}

    public static final class Grant {
        public final String scope, id;
        public final long issuedAt;
        private Grant(String scope,String id,long issuedAt) {
            this.scope=scope; this.id=id; this.issuedAt=issuedAt;
        }
        public String prefix() { return RECEIPT_PREFIX+scope+":"+id+":"; }
        public String receipt(long eventId) { return prefix()+eventId; }
        public boolean same(Grant other) { return other!=null && scope.equals(other.scope) && id.equals(other.id) && issuedAt==other.issuedAt; }
        /** Clock regression or a deferred operation predating consent must fail closed. */
        public boolean permitsNew(long originalTime) { return originalTime > issuedAt; }
    }

    public static Grant issue(String scope,long now) { return read(scope,UUID.randomUUID().toString(),now); }
    public static Grant read(String scope,String id,long issuedAt) {
        if (scope==null || !scope.matches("(?:api|eapi)\\.pcloud\\.com:[1-9][0-9]{0,20}") || id==null || issuedAt<=0) return null;
        try { if(!UUID.fromString(id).toString().equals(id)) return null; }
        catch(IllegalArgumentException invalid) { return null; }
        return new Grant(scope,id,issuedAt);
    }

    /** Local purpose and owner generation captured before an asynchronous persistence operation. */
    public enum Purpose { PERSONAL_MEMORY, PROFILE_DELETION }
    public static final class Capture {
        private final Grant grant;
        private final long generation;
        private final Purpose purpose;
        private Capture(Grant grant, long generation, Purpose purpose) {
            this.grant=grant; this.generation=generation; this.purpose=purpose;
        }
        public Grant grant() { return grant; }
        public boolean valid(Grant current, long currentGeneration, boolean owner, Purpose expected) {
            return owner && currentGeneration == generation && purpose == expected && grant.same(current);
        }
    }
    public static Capture capture(Grant grant,long generation,boolean owner,Purpose purpose) {
        return grant == null || generation < 0 || !owner || purpose == null ? null : new Capture(grant,generation,purpose);
    }
    public static boolean permittedForCapture(Capture capture,Grant current,long generation,boolean owner,
                                              Purpose expected,String payload,long originalTime) {
        if (capture == null || !capture.valid(current,generation,owner,expected)
                || !capture.grant.permitsNew(originalTime) || !allowedOutboundPayload(payload)) return false;
        JsonObject obj = JsonParser.parseString(payload).getAsJsonObject();
        String type = obj.get("type").getAsString();
        return obj.get("time_ms").getAsLong() == originalTime
                && (expected == Purpose.PROFILE_DELETION ? "profile_delete".equals(type) : "memory".equals(type));
    }

    /** Only explicit user-provenance personal records, not logs, prompts, agent archives, photos or inferred states. */
    public static boolean allowedPayload(String payload) {
        if(payload==null || payload.length()>MAX_PAYLOAD_BYTES
                || payload.getBytes(StandardCharsets.UTF_8).length>MAX_PAYLOAD_BYTES) return false;
        try {
            JsonObject o=JsonParser.parseString(payload).getAsJsonObject();
            String type=o.get("type").getAsString();
            if (!o.has("time_ms") || !o.get("time_ms").isJsonPrimitive()
                    || !o.get("time_ms").getAsJsonPrimitive().isNumber() || o.get("time_ms").getAsLong() <= 0) return false;
            if("profile_delete".equals(type)) {
                return o.keySet().size()==3 && o.has("time_ms") && o.has("category")
                        && o.get("category").isJsonPrimitive() && o.get("category").getAsString().matches("[a-z][a-z0-9_]{0,63}");
            }
            if(!"memory".equals(type) || !o.has("content") || !o.get("content").isJsonPrimitive()
                    || !o.has("time_ms") || !o.has("tags")) return false;
            JsonElement raw=o.get("tags");
            if(raw.isJsonPrimitive()) raw=JsonParser.parseString(raw.getAsString());
            if(!raw.isJsonArray()) return false;
            boolean author=false;
            for(JsonElement e:raw.getAsJsonArray()) {
                if(!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) return false;
                String t=e.getAsString();
                if("hecho_usuario".equals(t) || "declaracion_directa".equals(t)) author=true;
                if(t.equals("pcloud") || t.equals("diario_local") || t.equals("sintesis_agente")
                        || t.equals("investigacion_publica") || t.equals("fuentes_externas") || t.equals("consolidacion_semantica")
                        || t.equals("manifiesto") || t.equals("identidad_creativa") || t.equals("mision")
                        || t.equals("foto") || t.equals("imagen") || t.startsWith("visual:") || t.startsWith("research-")
                        || t.equals("lectura") || t.equals("cuento")) return false;
            }
            return author;
        } catch(RuntimeException invalid) { return false; }
    }

    /** Strict outgoing schema; read compatibility is separate and never authorizes legacy retransmission. */
    public static boolean allowedOutboundPayload(String payload) {
        if (!allowedPayload(payload)) return false;
        JsonObject o = JsonParser.parseString(payload).getAsJsonObject();
        if ("profile_delete".equals(o.get("type").getAsString())) return true;
        return o.keySet().size() == 4 && o.has("type") && o.has("content")
                && o.has("tags") && o.has("time_ms") && o.getAsJsonPrimitive("content").isString();
    }

    public static int batchSize(int requested) { return Math.max(0,Math.min(MAX_BATCH,requested)); }
    public enum Outcome { ACKNOWLEDGED, FAILED, REVOKED, HELD }
    public interface Delivery { boolean deliver() throws Exception; }
    public interface Receipt { boolean commit(boolean success); }

    /** The receipt callback also checks the active authorization and expected row state atomically. */
    public static Outcome send(Grant bound,Grant active,BooleanSupplier stillCurrent,int tries,
                               String payload,Delivery delivery,Receipt receipt) {
        if(bound==null || !bound.same(active) || tries<0 || tries>=MAX_TRIES || !allowedOutboundPayload(payload)) return Outcome.HELD;
        if(!stillCurrent.getAsBoolean()) return Outcome.REVOKED;
        boolean sent;
        try { sent=delivery.deliver(); }
        catch(Exception rejected) { sent=false; }
        if(!stillCurrent.getAsBoolean()) return Outcome.REVOKED;
        if(!receipt.commit(sent)) return Outcome.REVOKED;
        return sent ? Outcome.ACKNOWLEDGED : Outcome.FAILED;
    }
}
