package salve.core.scene;
import java.util.regex.*;
/** Narrow isolated lexical normalization; does not execute or relax exact geometry validation. */
public final class NaturalObjectRequestNormalizerLab {
    private static final Pattern COURTESY=Pattern.compile("^(?:(?:salve|por favor)(?:[, ]+))+");
    private static final Pattern INTENT=Pattern.compile("^(?:(?:me )?(?:puedes|podrias) (?:crear|generar|hacer|montar|construir|preparar|disenar)|(?:quiero que|necesito que) (?:crees|generes|hagas|montes|construyas|prepares|disenes)|(?:crea|genera|haz|monta|construye|prepara|disena)|quiero|necesito) (?:una |la )?escena(?: de objetos| geometrica| interactiva)? (?:con|de)\\s+");
    private static final Pattern EXPLICIT=Pattern.compile("^(?:en el )?laboratorio de objetos(?:[:, ]+)(?:(?:crea|genera|haz|monta|construye|prepara|coloca|pon) )?");
    private NaturalObjectRequestNormalizerLab(){}
    static NaturalObjectRequest.Spec parse(String raw){
        if(raw==null||raw.length()>220)return null;
        NaturalObjectRequest.Spec exact=NaturalObjectRequest.parse(raw);
        if(exact!=null)return exact;
        String t=NaturalObjectRequest.fold(raw.trim()).replaceFirst("^[¿¡]+","");
        t=COURTESY.matcher(t).replaceFirst("").replaceFirst("(?:,? +por favor)$","").trim();
        Matcher m=INTENT.matcher(t);
        if(!m.find()){m=EXPLICIT.matcher(t);if(!m.find())return null;}
        String body=t.substring(m.end()).trim();
        body=body.replaceAll(",\\s+(?:y|e)\\s+",", ").replaceAll("\\bde color\\s+","");
        return NaturalObjectRequest.parse("Crea una escena con "+body);
    }
}
