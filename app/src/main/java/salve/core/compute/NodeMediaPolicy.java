package salve.core.compute;

import com.google.gson.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Explicit media offload is bounded, single-item and never sent to an Internet/legacy node. */
public final class NodeMediaPolicy {
    private NodeMediaPolicy() {}
    public static final int MAX_BYTES=196000, MAX_PROMPT=2048, MAX_BODY=300000;
    public static boolean localEndpoint(String endpoint) {
        try {
            URI u=new URI(ComputeNode.endpoint(endpoint));
            String host=u.getHost();
            if (host==null || !host.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}")) return false;
            String[] parts=host.split("\\.");
            int[] octets=new int[4];
            for(int i=0;i<4;i++){octets[i]=Integer.parseInt(parts[i]);if(octets[i]>255||!Integer.toString(octets[i]).equals(parts[i]))return false;}
            return octets[0]==10 || octets[0]==172 && octets[1]>=16 && octets[1]<=31
                    || octets[0]==192 && octets[1]==168;
        }catch(Exception invalid){return false;}
    }
    public static boolean mime(String mime) {
        return "image/png".equals(mime)||"image/jpeg".equals(mime)||"audio/wav".equals(mime);
    }
    public static boolean valid(String prompt,String mime,byte[] bytes) {
        return prompt!=null&&!prompt.trim().isEmpty()&&prompt.length()<=MAX_PROMPT
                && mime(mime)&&bytes!=null&&bytes.length>0&&bytes.length<=MAX_BYTES;
    }
    public static boolean admits(JsonObject health,String mime,int bytes) {
        try {
            if (!mime(mime)||bytes<1||bytes>MAX_BYTES||health.get("protocol").getAsInt()!=1
                    ||!health.get("ready").getAsBoolean()||health.get("free_slots").getAsInt()<1
                    ||health.get("max_media_bytes").getAsInt()<bytes)return false;
            for(JsonElement item:health.getAsJsonArray("media_mimes"))
                if(item.isJsonPrimitive() && mime.equals(item.getAsString()))return true;
        }catch(RuntimeException malformed){return false;}
        return false;
    }
    /** The authenticated endpoint and matching receipt, not model text, define the origin. */
    public static salve.core.ModelResult confirmedResult(ComputeNode node,String id,JsonObject result,long elapsed)
            throws java.io.IOException {
        try {
            if (node == null || id == null || result.get("protocol").getAsInt() != 1
                    || !id.equals(result.get("id").getAsString())
                    || !"SUCCESS".equals(result.get("status").getAsString()))
                throw new java.io.IOException("El nodo no confirmó esta tarea");
            String text = result.get("text").getAsString();
            if (text.trim().isEmpty() || text.length() > 60000)
                throw new java.io.IOException("Respuesta inválida");
            return salve.core.ModelResult.success(text,elapsed).withProvider("Nodo "+node.name+" / multimedia");
        } catch (RuntimeException invalid) { throw new java.io.IOException("Respuesta inválida"); }
    }
    public static JsonObject payload(String id,String prompt,String mime,byte[] bytes) {
        if(!valid(prompt,mime,bytes))throw new IllegalArgumentException("Invalid media");
        if(!java.util.UUID.fromString(id).toString().equals(id))throw new IllegalArgumentException("Invalid id");
        JsonObject o=new JsonObject();o.addProperty("protocol",1);o.addProperty("id",id);
        o.addProperty("role","OBSERVADOR");o.addProperty("prompt",prompt);o.addProperty("max_tokens",180);
        JsonObject media=new JsonObject();media.addProperty("mime",mime);
        media.addProperty("data",Base64.getEncoder().encodeToString(bytes));
        try {
            byte[] hash=java.security.MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder hex=new StringBuilder();for(byte b:hash)hex.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
            media.addProperty("sha256",hex.toString());
        }catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
        o.add("media",media);
        if(o.toString().getBytes(StandardCharsets.UTF_8).length>MAX_BODY)throw new IllegalArgumentException("Body too large");
        return o;
    }
}
