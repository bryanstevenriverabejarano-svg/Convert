package salve.core.conversation;

import com.google.gson.JsonObject;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Experimental grounding of an already authorized SELF_MODEL excerpt, never a new identity. */
public final class IdentityContextFocus {
    private IdentityContextFocus() {}
    private static final Pattern DECLARATION=Pattern.compile("Mi nombre \\[recuerdos?:[0-9]+, declaraci[oó]n\\]: ([\\p{L}\\p{M}\\p{N} ._'-]{1,60})");
    private static final Pattern PUBLIC=Pattern.compile("Aplicaci[oó]n: ([\\p{L}\\p{M}\\p{N} ._'-]{1,60})\\. Nombre personal sin confirmar en este turno\\.");
    public static JsonObject evidence(String selfModel) {
        JsonObject result=new JsonObject();
        String first=selfModel==null?"":selfModel.split("\\R",2)[0];
        Matcher declaration=DECLARATION.matcher(first), publicLabel=PUBLIC.matcher(first);
        if(declaration.matches()&&IdentityReplyGuard.problem("quien eres", "Me llamo "+declaration.group(1))==null) {
            result.addProperty("source","declaracion_propia_disponible");
            result.addProperty("declared_name",declaration.group(1));
        } else if(publicLabel.matches()) {
            result.addProperty("source","referencia_publica_de_aplicacion");
            result.addProperty("application_label",publicLabel.group(1));
        } else result.addProperty("source","sin_declaracion_confirmada");
        result.addProperty("question","Quién eres tú, no quién desarrolló la tecnología.");
        result.addProperty("instruction","Distingue la evidencia de nombre del motor. Responde con tus palabras; no añadas biografía sin evidencia.");
        return result;
    }
    /** Preserve the original dialogue; add a provenance marker to the exact known conflation. */
    public static void annotateHistory(String input,ChatMessage message,JsonObject frame){
        if(message.getRole()==ChatMessage.Role.ASSISTANT && IdentityReplyGuard.problem(input,message.getContent())!=null)
            frame.addProperty("identity_evidence_status","dialogo_previo_no_prueba_de_identidad");
    }
}
