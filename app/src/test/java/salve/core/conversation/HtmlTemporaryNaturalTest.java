package salve.core.conversation;

import org.junit.Test;
import static org.junit.Assert.*;
import salve.core.identity.SessionIdentity;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class HtmlTemporaryNaturalTest {
    private static final String NATURAL="Crea una vista previa HTML temporal de una pagina educativa. Titulo Semillas. Dos parrafos sobre germinacion y agua. Sin guardar archivo ni ejecutar scripts.";
    private static final String EXACT="Practica HTML sin guardar: tema ficticio: Semillas, un titulo y dos parrafos breves sobre germinacion y agua.";
    private static final String FRAGMENT="<h1>Semillas</h1><p>El agua inicia la germinación.</p><p>Las semillas necesitan condiciones adecuadas.</p>";

    @Test public void actualNaturalAndExactUserRequestsAreIntercepted(){
        assertTrue(HtmlGuestPreview.requested(NATURAL));
        assertTrue(HtmlGuestPreview.brief(NATURAL).contains("Semillas"));
        assertTrue(HtmlGuestPreview.requested(EXACT));
        assertTrue(HtmlGuestPreview.brief(EXACT).startsWith("Semillas"));
        assertTrue(HtmlGuestPreview.requested("Haz una vista previa temporal en HTML sobre planetas."));
        assertTrue(HtmlGuestPreview.requested("Muéstrame una vista previa HTML de una página educativa, sin guardar."));
    }
    @Test public void conceptualQuestionAndNormalSaveStayOutside(){
        for(String q:new String[]{
                "¿Cómo se crea una vista previa HTML temporal?",
                "¿Qué es una vista previa HTML temporal?",
                "La frase es Crea una vista previa HTML temporal de una página educativa",
                "Crea una página HTML: Semillas",
                "Crea una vista previa HTML y guarda el archivo",
                "No crees una vista previa HTML temporal"})
            assertFalse(q,HtmlGuestPreview.requested(q));
    }
    @Test public void invalidExplicitTemporaryRequestNeverFallsThrough(){
        for(String q:new String[]{
                "Crea una vista previa HTML temporal de mis recuerdos",
                "Crea una vista previa HTML temporal, busca en Internet",
                "Crea una vista previa HTML temporal y guarda el archivo",
                "Crea una vista previa HTML temporal https://example.com",
                "Crea una vista previa HTML temporal",
                "Practica HTML sin guardar: mis archivos"})
        {
            assertTrue(q,HtmlGuestPreview.requested(q));
            assertEquals(q,"",HtmlGuestPreview.brief(q));
        }
    }
    @Test public void validFragmentIsWrappedWithoutChangingUserVisibleContent(){
        HtmlGuestPreview.Preview p=HtmlGuestPreview.propose(NATURAL,()->true,prompt->{
            assertTrue(prompt.contains("Semillas"));
            assertFalse(prompt.contains("Bryan"));
            return FRAGMENT;
        });
        assertNotNull(p);assertEquals(FRAGMENT,p.bodyMarkup());
        assertTrue(p.source.startsWith("<!doctype html>"));
        assertTrue(p.source.endsWith("</body></html>"));
        assertEquals(1,HtmlGuestPreview.Preview.class.getFields().length);
        assertEquals("source",HtmlGuestPreview.Preview.class.getFields()[0].getName());
    }
    @Test public void rejectsActiveFragmentsOrMalformedFullDocumentAndDoesNotDropText(){
        for(String raw:new String[]{
                "<h1>Semillas</h1><p onclick=\"alert(1)\">Texto</p>",
                "<h1>Semillas</h1><script>alert(1)</script>",
                "<img src=\"https://example.com/p.png\">",
                "<h1>Semillas</h1><a href=\"https://example.com\">link</a>",
                "<h1>Semillas</h1><p>sin cierre",
                "<html><body>"+FRAGMENT+"</body></html>",
                "Aquí tienes: "+FRAGMENT,
                FRAGMENT+" Guárdalo"})
            assertNull(raw,HtmlGuestPreview.propose(NATURAL,()->true,prompt->raw));
    }
    @Test public void verifiedOwnerAndDeclaredGuestUseDistinctContinuityProofs(){
        SessionIdentity identity=new SessionIdentity();
        assertNull(HtmlGuestPreview.Scope.capture(identity,1000)); // no presumed owner shortcut
        identity.onBiometricSuccess(1000);
        HtmlGuestPreview.Scope owner=HtmlGuestPreview.Scope.capture(identity,1001);
        assertEquals(HtmlGuestPreview.Scope.Kind.VERIFIED_OWNER,owner.kind);
        assertTrue(owner.current(identity,1002));
        assertFalse(owner.current(identity,1000+SessionIdentity.VERIFICATION_TTL));
        identity.onDeclaredName("Invitado","Bryan",Collections.emptyList(),1003);
        assertFalse(owner.current(identity,1004));
        HtmlGuestPreview.Scope guest=HtmlGuestPreview.Scope.capture(identity,1004);
        assertEquals(HtmlGuestPreview.Scope.Kind.DECLARED_GUEST,guest.kind);
        assertTrue(guest.current(identity,1005));
        assertEquals(0,identity.memoryVerificationStamp(1005));
        assertFalse(identity.privateAccess(true,1005));
        identity.onBiometricSuccess(1006);
        assertFalse(guest.current(identity,1007));
        assertFalse(owner.current(identity,1007)); // re-verification cannot resurrect old preview
    }
    @Test public void noCallWhenUnauthorizedAndRevocationDropsPendingPreview(){
        AtomicInteger calls=new AtomicInteger();
        assertNull(HtmlGuestPreview.propose(NATURAL,()->false,prompt->{calls.incrementAndGet();return FRAGMENT;}));
        assertEquals(0,calls.get());
        AtomicBoolean valid=new AtomicBoolean(true);
        assertNull(HtmlGuestPreview.propose(NATURAL,valid::get,prompt->{valid.set(false);return FRAGMENT;}));
    }
}
