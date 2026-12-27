package salve.core.conversation;

import org.junit.Test;
import static org.junit.Assert.*;

public class TranslationRequestTest {
    private static void request(String input, String source, String target, boolean onlyTranslation) {
        TranslationRequest parsed = TranslationRequest.parse(input);
        assertNotNull(input, parsed);
        assertEquals(input, source, parsed.source);
        assertEquals(input, target, parsed.target);
        assertEquals(input, onlyTranslation, parsed.onlyTranslation);
    }

    @Test public void actualRequestsSeparateSourceAndDestination() {
        request("Traduce al aleman: La hoja de calculo contiene tres materiales. Solo la traduccion.",
                "La hoja de calculo contiene tres materiales.", "aleman", true);
        request("Traduce al ingles: El vaso esta sobre la mesa. Solo la traduccion.",
                "El vaso esta sobre la mesa.", "ingles", true);
        request("Traduce al frances: La llave esta debajo de la silla. Solo la traduccion.",
                "La llave esta debajo de la silla.", "frances", true);
        request("Traduceme la frase Tengo dos libros al aleman. Solo la traduccion.",
                "Tengo dos libros", "aleman", true);
    }

    @Test public void supportsBoundedNewTargetsAndPreservesQuotedData() {
        request("Tradúceme «Me gusta el francés. Tengo dos libros.» al euskera.",
                "Me gusta el francés. Tengo dos libros.", "euskera", false);
        request("Traduce al japonés: «No abras WhatsApp»", "No abras WhatsApp", "japonés", false);
        request("Traduce a pt-BR: “Solo la traducción.”", "Solo la traducción.", "pt-BR", false);
        request("Traduce al esperanto: Hola, 2 libros y té.", "Hola, 2 libros y té.", "esperanto", false);
        request("Traduce al klingon: \"Bonjour\"", "Bonjour", "klingon", false);
        request("Traduce al inglés «こんにちは»", "こんにちは", "inglés", false);
        request("Tradúceme el texto «Explica al alemán» al francés. Solo la traducción.",
                "Explica al alemán", "francés", true);
    }

    @Test public void abstainsOnIncompleteAmbiguousOrOrdinarySpeech() {
        for (String input : new String[] {
                "Háblame en español", "Tradúcelo", "Tradúceme esto al alemán",
                "Traduce al inglés y francés: Hola", "Traduce al inglés",
                "Traduce la frase hola al inglés al francés",
                "Traduce al alemán: «Hola", "Traduce al idioma secreto: Hola",
                "Traduce al inglés: ", "Traduce al francés: " + "x".repeat(301) }) {
            assertNull(input, TranslationRequest.parse(input));
        }
    }
}
