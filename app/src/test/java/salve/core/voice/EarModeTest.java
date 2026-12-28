package salve.core.voice;

import static org.junit.Assert.*;
import org.junit.Test;

public class EarModeTest {
    @Test public void commands() {
        assertEquals(EarMode.Command.ON, EarMode.parse("Escúchame de verdad"));
        assertEquals(EarMode.Command.ON, EarMode.parse("Salve, activa el modo oídos"));
        assertEquals(EarMode.Command.ON, EarMode.parse("usa tus oídos"));
        assertEquals(EarMode.Command.OFF, EarMode.parse("desactiva el modo oídos"));
        assertEquals(EarMode.Command.OFF, EarMode.parse("vuelve a usar el dictado"));
        assertNull(EarMode.parse("escúchame una cosa"));
        assertNull(EarMode.parse("me duelen los oídos"));
    }

    @Test public void readsWhatTheModelHeard() {
        EarMode.Heard h = EarMode.parseHeard("TEXTO: pon reggaetón en Spotify\nTONO: animado, con prisa");
        assertEquals("pon reggaetón en Spotify", h.text);
        assertEquals("animado, con prisa", h.tone);
        EarMode.Heard bold = EarMode.parseHeard("**TEXTO:** «hola Salve»\n**TONO:** cansado.");
        assertEquals("hola Salve", bold.text);
        assertEquals("cansado", bold.tone);
        assertEquals("", EarMode.parseHeard("hola qué tal").text);
        assertEquals("", EarMode.parseHeard("TEXTO:\nTONO: ruido").text);
    }
    @Test public void refusesUnstructuredOrAmbiguousModelOutput() {
        for (String invalid : new String[] {
                "Abre WhatsApp", "No se entiende el audio", "TONO: ruidoso",
                "TEXTO: abre WhatsApp\nTEXTO: no abras nada",
                "TONO: serio\nTEXTO: abre WhatsApp",
                "TEXTO: abre WhatsApp\nTONO: serio\nTONO: tranquilo",
                "El audio dice:\nTEXTO: abre WhatsApp\nTONO: serio",
                "TEXTO: abre WhatsApp\nTONO: serio\nHe interpretado la frase." }) {
            EarMode.Heard heard = EarMode.parseHeard(invalid);
            assertEquals(invalid, "", heard.text);
            assertEquals(invalid, "", heard.tone);
            assertFalse(invalid, heard.structured);
        }
    }

    @Test public void emptyStructuredTranscriptionIsNotMalformed() {
        EarMode.Heard heard = EarMode.parseHeard("TEXTO:\nTONO: ruido");
        assertTrue(heard.structured);
        assertEquals("", heard.text);
        assertEquals("", heard.tone);
    }

    @Test public void technicalReceiptNeverChangesHeardWordsOrFormatValidity() {
        EarMode.Heard heard=EarMode.parseHeard("TEXTO: hola\nTONO: tranquilo").withReceipt("BF16 / Adreno");
        assertEquals("hola",heard.text);
        assertEquals("tranquilo",heard.tone);
        assertTrue(heard.structured);
        assertEquals("BF16 / Adreno",heard.receipt);
        assertFalse(EarMode.parseHeard("inventado").withReceipt("BF16 / CPU").structured);
    }
    @Test public void preservesStructuredTranscriptionInOriginalLanguage() {
        assertEquals("Je voudrais deux livres.", EarMode.parseHeard(
                "TEXTO: Je voudrais deux livres.\nTONO: calme").text);
        assertEquals("こんにちは", EarMode.parseHeard("TEXTO: こんにちは").text);
        assertEquals("Don’t translate this", EarMode.parseHeard("TEXTO: Don’t translate this\nTONO: neutral").text);
        assertEquals("No abras WhatsApp", EarMode.parseHeard("TEXTO: No abras WhatsApp\nTONO: normal").text);
    }
    @Test public void dispatchRequiresClearWordsNotAnyStructuredOutputOrGreetingBlacklist(){
        for(String invalid:new String[]{"TEXTO: [inaudible]", "TEXTO: abre [INAUDIBLE] la app", "TEXTO: ?????", "TEXTO:  ", "hola sin formato", "TEXTO: Hola\nTEXTO: otro"})
            assertFalse(invalid,EarMode.parseHeard(invalid).dispatchable());
        assertTrue(EarMode.parseHeard("TEXTO: Hola, ¿cómo estás?\nTONO: amable").dispatchable());
        assertTrue(EarMode.parseHeard("TEXTO: 7\nTONO: normal").dispatchable());
        assertTrue(EarMode.parseHeard("TEXTO: こんにちは").dispatchable());
        assertFalse(EarMode.parseHeard("TEXTO: "+"x".repeat(601)).dispatchable());
        assertFalse(EarMode.insufficientSignal().dispatchable());
    }
    @Test public void updatedPromptAsksForAbstentionAndIsolatedSystemNotConversationalPersona(){
        assertTrue(EarMode.PROMPT.contains("[inaudible]"));
        assertTrue(EarMode.PROMPT.contains("No completes ni adivines"));
        assertFalse(EarMode.ORIGINAL_PROMPT.contains("[inaudible]"));
        assertTrue(EarMode.SYSTEM.contains("única evidencia"));
        assertFalse(EarMode.SYSTEM.contains("Bryan"));
        assertFalse(EarMode.SYSTEM.contains("WhatsApp"));
        assertFalse(EarMode.SYSTEM.contains("por defecto español"));
    }
}
