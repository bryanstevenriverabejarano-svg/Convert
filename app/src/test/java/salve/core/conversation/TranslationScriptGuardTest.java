package salve.core.conversation;

import java.lang.Character.UnicodeScript;
import org.junit.Test;
import static org.junit.Assert.*;

public class TranslationScriptGuardTest {
    private TranslationRequest request(String target, String source) {
        TranslationRequest r=TranslationRequest.parse("Traduce al "+target+": "+source+" Solo la traducción.");
        assertNotNull(r);
        return r;
    }

    @Test public void actualMixedArabicDeviationRequestsReviewWithoutVerifyingMeaning() {
        TranslationRequest r=request("árabe","El lunes compraremos cuatro manzanas verdes y dos peras.");
        String mixed="سنشتري يوم الاثنين أربع تفاحات خضراء و दो كمثرى।";
        TranslationScriptGuard.Observation observation=TranslationScriptGuard.observe(r,mixed);
        assertEquals(TranslationScriptGuard.Status.UNEXPECTED_SCRIPT_DETECTED,observation.status);
        assertTrue(observation.unexpected.contains(UnicodeScript.DEVANAGARI));
        assertNotNull(TranslationScriptGuard.reviewInstruction(r,mixed));
        assertTrue(TranslationScriptGuard.resolvesScriptIssue(r,mixed,"سنشتري يوم الاثنين أربع تفاحات خضراء وكمثرتين."));
        assertFalse(TranslationScriptGuard.resolvesScriptIssue(r,mixed,"We will buy apples."));
        assertFalse(TranslationScriptGuard.resolvesScriptIssue(r,mixed,mixed));
        assertEquals(TranslationScriptGuard.Status.NO_UNEXPECTED_SCRIPT_DETECTED,
                TranslationScriptGuard.observe(r,"سنشتري يوم الاثنين أربع تفاحات خضراء وكمثرتين.").status);
        // Script agreement cannot verify omitted content or semantic accuracy.
        assertEquals(TranslationScriptGuard.Status.NO_UNEXPECTED_SCRIPT_DETECTED,
                TranslationScriptGuard.observe(r,"سنشتري تفاحات.").status);
    }

    @Test public void properNamesDigitsAndLiteralSourceLoansAreNotRejected() {
        TranslationRequest r=request("árabe","La marca es Sony, el nombre es अमित y la cifra es 2.");
        for(String good:new String[]{"العلامة Sony والاسم अमित والعدد ٢.","العلامة Sony والاسم अमित والعدد 2.","العلامة NIKOS والاسم अमित والعدد २."})
            assertFalse(good,TranslationScriptGuard.observe(r,good).needsReview());
        assertTrue(TranslationScriptGuard.observe(r,"العلامة Sony والاسم दो.").needsReview());
        // A substring of a different source word is not an explicit literal loan.
        assertTrue(TranslationScriptGuard.observe(request("árabe","La palabra es दोहा."),"الكلمة दो.").needsReview());
    }

    @Test public void legitimateMultiScriptTargetsRemainSupported() {
        TranslationRequest japanese=request("japonés","Hoy tengo dos mochilas azules.");
        assertFalse(TranslationScriptGuard.observe(japanese,"今日は青いリュックを2つ持っています。").needsReview());
        assertFalse(TranslationScriptGuard.observe(japanese,"青いリュックを2つ持っています。").needsReview()); // omitted Hoy: unverified, not a script error
        assertFalse(TranslationScriptGuard.observe(japanese,"今日はUSBを2つ持っています。").needsReview());
        assertTrue(TranslationScriptGuard.observe(japanese,"今日は青いリュックを два 持っています。").needsReview());
        assertFalse(TranslationScriptGuard.observe(request("coreano","Hola."),"안녕하세요.").needsReview());
        assertTrue(TranslationScriptGuard.observe(request("hindi","Dos libros."),"दो كتاب").needsReview());
        assertTrue(TranslationScriptGuard.observe(request("ar-SA","Dos."),"दो").needsReview());
    }

    @Test public void unsupportedAndOrdinaryConversationAreNotMisrepresentedAsVerified() {
        for(String target:new String[]{"alemán","francés","euskera","inglés","pt-BR","klingon"})
            assertEquals(TranslationScriptGuard.Status.NOT_ASSESSED,
                    TranslationScriptGuard.observe(request(target,"La mochila es azul."),"Der Rucksack ist blau.").status);
        assertEquals(TranslationScriptGuard.Status.NOT_ASSESSED,TranslationScriptGuard.observe(request("ar-Latn","Hola."),"مرحبا दो.").status);
        assertEquals(TranslationScriptGuard.Status.NOT_ASSESSED,TranslationScriptGuard.observe(null,"Hola दो.").status);
        assertEquals(TranslationScriptGuard.Status.NOT_ASSESSED,
                TranslationScriptGuard.observe(request("árabe","Hola."),"").status);
    }
}
