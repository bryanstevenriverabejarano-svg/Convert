package salve.core.conversation;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import salve.core.identity.SessionIdentity;
import org.junit.Test;
import static org.junit.Assert.*;

public class HtmlGuestPreviewTest {
    private static final String REQUEST="Ensaya una página HTML sin guardar: tema público: fases de la Luna";
    private static final String STATIC="<!doctype html><html><head><meta charset=\"utf-8\"><title>Luna</title></head><body><h1>Luna</h1><p>Fases.</p></body></html>";

    @Test public void onlyExplicitSyntheticNonSavingCommandsCanBePracticed() {
        assertTrue(HtmlGuestPreview.requested(REQUEST));
        assertTrue(HtmlGuestPreview.requested("Ensaya una página HTML sin guardar: mis recuerdos"));
        assertEquals("",HtmlGuestPreview.brief("Ensaya una página HTML sin guardar: mis recuerdos"));
        assertEquals("fases de la Luna",HtmlGuestPreview.brief(REQUEST));
        assertEquals("biblioteca ficticia",HtmlGuestPreview.brief("Practica HTML sin guardar: ejemplo ficticio: biblioteca ficticia"));
        for(String input:new String[]{
                "Crea una página HTML: fases de la Luna",
                "¿Cómo se ensaya una página HTML sin guardar?",
                "«Ensaya una página HTML sin guardar: tema público: Luna»",
                "Ensaya una página HTML sin guardar: exporta esto",
                "Ensaya una página HTML sin guardar: tema público: mis recuerdos",
                "Ensaya una página HTML sin guardar: ejemplo ficticio: lee mi familia",
                "Ensaya una página HTML sin guardar: tema público: https://example.com",
                "Ensaya una página HTML sin guardar: tema público: credenciales de una cuenta"})
            assertEquals(input,"",HtmlGuestPreview.brief(input));
    }

    @Test public void guestStampIsNotAuthorizationAndRevokesEvenSameAliasAfterNewDeclaration() {
        SessionIdentity identity=new SessionIdentity();
        assertEquals(0,identity.guestPreviewStamp());
        identity.onDeclaredName("Invitado","Bryan",java.util.Collections.emptyList(),1000);
        long stamp=identity.guestPreviewStamp();
        assertTrue(stamp>0); assertTrue(identity.matchesGuestPreview(stamp));
        assertFalse(identity.privateAccess(true,1000)); assertFalse(identity.privateAccess(false,1000));
        assertEquals(0,identity.memoryVerificationStamp(1000));
        identity.onDeclaredName("Otro","Bryan",java.util.Collections.emptyList(),1001);
        assertFalse(identity.matchesGuestPreview(stamp));
        identity.onDeclaredName("Invitado","Bryan",java.util.Collections.emptyList(),1002);
        assertFalse(identity.matchesGuestPreview(stamp));
        long latest=identity.guestPreviewStamp();
        identity.onBiometricSuccess(1003);
        assertFalse(identity.matchesGuestPreview(latest)); assertEquals(0,identity.guestPreviewStamp());
        assertTrue(identity.privateAccess(true,1003));
    }

    @Test public void onlyCurrentGuestReceivesValidatedLiteralSourceAndNoExportObject() {
        AtomicInteger calls=new AtomicInteger();
        HtmlGuestPreview.Preview absent=HtmlGuestPreview.propose(REQUEST,()->false,prompt->{calls.incrementAndGet();return STATIC;});
        assertNull(absent); assertEquals(0,calls.get());
        AtomicBoolean valid=new AtomicBoolean(true);
        assertNull(HtmlGuestPreview.propose(REQUEST,valid::get,prompt->{valid.set(false);return STATIC;}));
        HtmlGuestPreview.Preview preview=HtmlGuestPreview.propose(REQUEST,()->true,prompt->{
            assertTrue(prompt.contains("fases de la Luna"));
            assertFalse(prompt.contains("Bryan"));
            return STATIC;
        });
        assertNotNull(preview); assertEquals(STATIC,preview.source);
        assertEquals(1,HtmlGuestPreview.Preview.class.getFields().length);
        assertEquals("source",HtmlGuestPreview.Preview.class.getFields()[0].getName());
        assertNull(HtmlGuestPreview.propose(REQUEST,()->true,prompt->STATIC.replace("<h1>Luna</h1>","<script>alert(1)</script>")));
    }
}
