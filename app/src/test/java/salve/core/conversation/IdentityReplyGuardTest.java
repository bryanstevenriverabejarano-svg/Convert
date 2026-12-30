package salve.core.conversation;

import com.google.gson.JsonObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class IdentityReplyGuardTest {
    @Test public void actualFailuresRequestEvidenceBasedRewrite(){
        for(String a:new String[]{"Soy Gemma 4. Eres el usuario que escribe.","Eres un modelo de lenguaje grande, entrenado para procesar texto.","Soy Gemma 4. Soy un Modelo de Lenguaje Grande desarrollado por Google DeepMind."}){
            String p=IdentityReplyGuard.problem("¿Quién eres?",a);
            assertNotNull(p);assertTrue(p.contains("SELF_MODEL"));assertTrue(p.contains("reconoce la duda"));
            assertFalse(p.contains("Mi nombre es Salve"));
            assertTrue(TurnChecks.problem("¿Quién eres?",a,false).contains("nombre del motor"));
        }
    }
    @Test public void honestEngineContextAndUncertaintyRemainAllowed(){
        assertNull(IdentityReplyGuard.problem("¿Quién eres?","Me llamo Aurora; uso un motor Gemma 4."));
        assertNull(IdentityReplyGuard.problem("¿Quién eres?","No tengo una declaracion personal confirmada en este turno."));
        assertNull(IdentityReplyGuard.problem("¿Qué modelo eres?","Soy Gemma 4."));
        assertNull(IdentityReplyGuard.problem("¿Qué significa el nombre Gemma?","Gemma es un nombre."));
    }
    @Test public void auditRevealsOnlyPresenceBooleansNotIdentityData(){
        JsonObject data=new JsonObject();data.addProperty("SELF_MODEL","Mi nombre [recuerdo:321, declaración]: NombreSecreto. Historia: detalle confidencial");
        String result=IdentityReplyGuard.audit("IDENTIDAD Y PROCEDENCIA: prueba\n"+data);
        assertTrue(result.contains("declaracion disponible=true"));assertTrue(result.contains("guia autobiografica=true"));
        assertFalse(result.contains("NombreSecreto"));assertFalse(result.contains("321"));assertFalse(result.contains("detalle confidencial"));
        data.addProperty("SELF_MODEL","Aplicación: Biblioteca. Nombre personal sin confirmar en este turno.");
        result=IdentityReplyGuard.audit("guia\n"+data);
        assertTrue(result.contains("referencia publica=true"));assertTrue(result.contains("declaracion disponible=false"));
        assertFalse(result.contains("Biblioteca"));
        assertEquals("Contexto de identidad: no disponible.",IdentityReplyGuard.audit("malformed"));
    }
    @Test public void fallbackUsesOnlyCurrentAuthorizedDeclarationOrPublicLabel(){
        String guest=IdentityReplyGuard.fallback("Biblioteca",false,"Tu nombre es Aurora");
        assertTrue(guest.contains("La aplicación se llama Biblioteca"));assertFalse(guest.contains("Aurora"));
        assertTrue(guest.contains("No he logrado"));
        String owner=IdentityReplyGuard.fallback("Biblioteca",true,"Tu nombre es Aurora");
        assertTrue(owner.contains("mi declaración guardada"));assertTrue(owner.contains("Aurora"));
        assertFalse(IdentityReplyGuard.fallback("Biblioteca",true,"Tu nombre es Gemma").contains("me llamo Gemma"));
        assertFalse(IdentityReplyGuard.fallback("<secret><data>",false,null).contains("secret"));
    }
    @Test public void auditAllowlistRejectsAnyAdditionalText(){
        String good=IdentityReplyGuard.audit("{}" );
        assertTrue(IdentityReplyGuard.safeAudit(good));
        assertFalse(IdentityReplyGuard.safeAudit(good+" private prompt"));
        assertFalse(IdentityReplyGuard.safeAudit("ALCANCE: private memory"));
    }
}
