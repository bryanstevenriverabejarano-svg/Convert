package salve.devices;

import static org.junit.Assert.*;

import org.junit.Test;

public class WhatsAppDraftInternationalTest {
    @Test public void keepsInternationalAndRejectsLocalNumbers() {
        assertEquals("+34612345678", WhatsAppDraft.internationalOrNull("+34 612 34 56 78"));
        assertEquals("+34612345678", WhatsAppDraft.internationalOrNull("0034 612-345-678"));
        assertNull(WhatsAppDraft.internationalOrNull("612 345 678"));
        assertNull(WhatsAppDraft.internationalOrNull(null));
    }

    @Test public void alternativesExtensionsAndMalformedGroupsAreNeverConcatenated() {
        for (String invalid : new String[]{"+34 612/345678", "+34 612.345.678", "+34 (612 345678",
                "0034 612345678;1", "+34 612345678,2", "+34 612345678 ext 1",
                "+34 612345678#1", "+34 612345678 o 623456789", "+34 612345678 +34 623456789",
                "612/345678", "612.345.678", "612345678;123"}) {
            assertNull(invalid, WhatsAppDraft.internationalOrNull(invalid));
            assertNull(invalid, WhatsAppDraft.localNumberOrNull(invalid));
            assertNull(invalid, WhatsAppDraft.singleNumberOrNull(invalid));
        }
        assertEquals("612345678", WhatsAppDraft.localNumberOrNull("(612) 345-678"));
        assertNull(WhatsAppDraft.localNumberOrNull("0034 612345678"));
        assertNull(WhatsAppDraft.localNumberOrNull("+34612345678"));
    }
}
