package salve.core.conversation;

import com.google.gson.JsonObject;
import java.util.regex.Pattern;
import salve.core.autonomy.AutonomousToolCommand;
import salve.core.mind.Interlocutor;
import salve.core.text.FastText;

/** Review of a personal-identity answer, not a stored name, persona, or permission override. */
public final class IdentityReplyGuard {
    private IdentityReplyGuard(){}
    private static final Pattern ENGINE_ALIAS=Pattern.compile("\\b(?:soy|me llamo|mi nombre es|mi identidad es|eres|te llamas) (?:el modelo |una? )?(?:gemma|dolphin|qwen|llama|gemini|gpt|mistral)\\b");
    private static final Pattern ROLE_SWAP=Pattern.compile("^eres (?:un|una) modelo de lenguaje\\b");
    private static final Pattern SAFE_LABEL=Pattern.compile("[\\p{L}\\p{M}\\p{N} ._'-]{1,60}");
    private static final Pattern SAFE_AUDIT=Pattern.compile("Contexto de identidad: referencia publica=(?:true|false), declaracion disponible=(?:true|false), guia autobiografica=(?:true|false)\\. Solo indicadores; sin contenido privado\\.");
    /** A conversational answer may truthfully mention its engine; do not make that its personal name. */
    public static String problem(String input,String answer){
        if(!Interlocutor.asksAutobiographicalIdentity(input)||answer==null)return null;
        String s=FastText.foldWords(answer);
        if(!ENGINE_ALIAS.matcher(s).find()&&!ROLE_SWAP.matcher(s).find())return null;
        return "La pregunta es por quien eres, no por el nombre del motor ni por la identidad de USER. Revisa SELF_MODEL: usa una declaracion disponible si existe, o la referencia publica si es lo unico disponible; si falta evidencia reconoce la duda. Habla en primera persona sin inventar recuerdos ni un nombre personal. Puedes mencionar la tecnologia como contexto, no como tu identidad personal.";
    }
    /** Strictly metadata: no identity strings, memories, source IDs, prompt text or user text escape. */
    public static String audit(String prompt){
        if(prompt==null)return "Contexto de identidad: no disponible.";
        try{
            int split=prompt.lastIndexOf('\n');
            JsonObject data=AutonomousToolCommand.parseObject(prompt.substring(split+1));
            String self=data.has("SELF_MODEL")?data.get("SELF_MODEL").getAsString():"";
            String folded=FastText.foldWords(self);
            boolean publicRef=folded.contains("aplicacion:");
            boolean declaration=folded.contains("mi nombre [")&&folded.contains("declaracion");
            return "Contexto de identidad: referencia publica="+publicRef+", declaracion disponible="+declaration
                    +", guia autobiografica="+prompt.contains("IDENTIDAD Y PROCEDENCIA:")+". Solo indicadores; sin contenido privado.";
        }catch(RuntimeException invalid){return "Contexto de identidad: no disponible.";}
    }
    public static boolean safeAudit(String value){
        return value!=null&&(value.equals("Contexto de identidad: no disponible.")||SAFE_AUDIT.matcher(value).matches());
    }
    /** A failed bounded review is reported as such, never invented as a personal identity. */
    public static String fallback(String publicAppLabel,boolean ownerVerified,String ownDeclaration){
        String label=publicAppLabel==null?"":publicAppLabel.trim();
        String name=ownerVerified?Interlocutor.givenName(ownDeclaration):null;
        if(name!=null&&SAFE_LABEL.matcher(name).matches()&&!ENGINE_ALIAS.matcher("soy "+FastText.foldWords(name)).find())
            return "No he logrado explicarme con naturalidad. Según mi declaración guardada, me llamo "+name+".";
        return "No he logrado responder con una identidad personal fiable. "
                +(SAFE_LABEL.matcher(label).matches()?"La aplicación se llama "+label+". ":"")
                +"No tengo una declaración personal confirmada para este turno.";
    }
}
