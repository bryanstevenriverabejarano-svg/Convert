package salve.data.tasks;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import salve.core.tasks.ResearchReceipt;

/** Immutable, local-only evidence metadata. It is not a trusted instruction or personal declaration. */
public final class ConversationResearchEvidence {
    public static final String PREFIX="research-receipt-v1:";
    public final String metadata,tag,answer,status;
    private ConversationResearchEvidence(String metadata,String tag,String answer,String status) {
        this.metadata=metadata;this.tag=tag;this.answer=answer;this.status=status;
    }
    public static ConversationResearchEvidence snapshot(String question,ResearchReceipt receipt) {
        if(question==null || question.trim().isEmpty() || question.length()>2048 || receipt==null)
            throw new IllegalArgumentException("Evidencia inválida");
        // encode validates the receipt and bounds the complete UTF-8 envelope.
        String encoded=receipt.encode();
        ResearchReceipt frozen=ResearchReceipt.decode(encoded);
        JsonObject envelope=new JsonObject();
        envelope.addProperty("question",question.trim());
        envelope.add("receipt",JsonParser.parseString(encoded));
        String metadata=PREFIX+new Gson().toJson(envelope);
        if(metadata.getBytes(StandardCharsets.UTF_8).length>72_000)
            throw new IllegalArgumentException("Recibo local demasiado grande");
        return new ConversationResearchEvidence(metadata,"research-receipt:"+sha(metadata),frozen.answer,frozen.status);
    }
    static String sha(String value){
        try {
            byte[] d=MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder s=new StringBuilder();for(byte b:d)s.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
            return s.toString();
        }catch(java.security.NoSuchAlgorithmException missing){throw new IllegalStateException(missing);}
    }
    public static ResearchReceipt read(String metadata,String expectedTag) {
        if(metadata==null||!metadata.startsWith(PREFIX)||metadata.getBytes(StandardCharsets.UTF_8).length>72_000
                || !("research-receipt:"+sha(metadata)).equals(expectedTag))
            throw new IllegalArgumentException("Recibo local no confirmado");
        JsonObject envelope=JsonParser.parseString(metadata.substring(PREFIX.length())).getAsJsonObject();
        ResearchReceipt receipt=ResearchReceipt.decode(envelope.get("receipt").toString());
        String question=envelope.get("question").getAsString();
        if(!snapshot(question,receipt).metadata.equals(metadata))throw new IllegalArgumentException("Recibo local incoherente");
        return receipt;
    }
}
