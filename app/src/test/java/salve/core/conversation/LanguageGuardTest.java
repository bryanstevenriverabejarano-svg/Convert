package salve.core.conversation;

import static org.junit.Assert.*;

import org.junit.Test;

/** 15/10/2026, 11:34: respondió en inglés a «Estoy con mucho sueño. ¿Y tú?». */
public class LanguageGuardTest {
    @Test public void detectsTheEnglishReplyFromTheScreenshot() {
        assertTrue(LanguageGuard.isMostlyEnglish("Oh, I'm feeling quite relaxed myself. Being able to just be here, ready to chat, is lovely. "
                + "Sleep sounds so restorative, doesn't it? Are you feeling particularly sleepy right now?"));
        assertFalse(LanguageGuard.isMostlyEnglish("Hola. ¿Cómo estás hoy? Me alegra mucho que me escribas."));
        assertFalse(LanguageGuard.isMostlyEnglish("Me encanta la palabra feeling, pero prefiero hablar en español contigo."));
    }

    @Test public void explicitOtherLanguageNeverTriggersSpanishReplay() {
        for (String request : new String[]{
                "Tradúcelo al francés por favor",
                "Tradúcemelo en alemán",
                "Tradúcelo del inglés al portugués",
                "Tradúcelo al euskera",
                "Tradúcelo al klingon", // absence of known support does not authorize Spanish instead
                "Lo que dijiste antes en inglés, dímelo en italiano",
                "Dímelo en francés, no en español",
                "Traduce lo que acabas de decir al japonés"
        }) assertFalse(request, LanguageGuard.asksForSpanish(request));
    }

    @Test public void newTranslationSourceOrOtherTaskNeverReplaysTheOldEnglishReply() {
        for (String request : new String[]{
                "Tradúceme hola al alemán",
                "Traduceme la frase Tengo dos libros al aleman. Solo la traduccion.",
                "Tradúceme こんにちは",
                "Tradúceme مرحبا",
                "Tradúceme 123",
                "Tradúceme 😊",
                "Traduce al ingles: El vaso esta sobre la mesa. Solo la traduccion.",
                "Traduce al frances: La llave esta debajo de la silla. Solo la traduccion.",
                "Tradúceme «good morning» al español",
                "Traduce: hello",
                "Traduce lo siguiente al español",
                "Tradúcelo, este texto es nuevo",
                "Cuéntame en español la historia de Roma",
                "Traduce \"lo que dijiste en inglés\" al español",
                "Tradúceme el nombre Salve al español",
                "Traduce lo que dijo mi amigo en inglés"
        }) assertFalse(request, LanguageGuard.asksForSpanish(request));
    }

    @Test public void conservativeSpanishReplayAllowsAnExplicitReferenceOrBareFollowUp() {
        for (String request : new String[]{
                "Tradúcelo",
                "Salve, tradúcelo al castellano por favor",
                "Tradúcelo del inglés al español",
                "Traduce lo que acabas de decir al español",
                "Umm lo que dijistes antes en ingles dimelo en español",
                "Repítelo en castellano",
                "En español por favor",
                "No me hables en inglés"
        }) assertTrue(request, LanguageGuard.asksForSpanish(request));
        assertFalse(LanguageGuard.asksForSpanish(null));
    }

    @Test public void recognisesRequestsToSayItInSpanish() {
        assertTrue(LanguageGuard.asksForSpanish("Ummm dímelo en español por favor"));
        assertTrue(LanguageGuard.asksForSpanish("Umm lo que dijistes antes en ingles dimelo en español"));
        assertFalse(LanguageGuard.asksForSpanish("¿Cómo se dice gato en inglés?"));
    }
}
