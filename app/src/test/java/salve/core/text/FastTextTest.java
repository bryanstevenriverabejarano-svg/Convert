package salve.core.text;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.text.Normalizer;
import org.junit.Test;

/** FastText debe dar exactamente lo mismo que el replaceAll al que sustituye. */
public class FastTextTest {
    private static final String[] SAMPLES = {
            "", " ", "hola", "  hola   mundo  ", "a\tb\nc\r\nd\u000Be\fF", "canción  ñandú\n\nÁRBOL",
            "Ğüç   şöylé", "emoji 😀  junto", " nbsp ", "pingüino  é ñ",
    };

    @Test public void collapseSpacesMatchesReplaceAll() {
        for (String s : SAMPLES) {
            assertEquals(s, s.replaceAll("\\s+", " "), FastText.collapseSpaces(s));
        }
    }

    @Test public void stripMarksMatchesBothReplaceAllForms() {
        for (String raw : SAMPLES) {
            String s = Normalizer.normalize(raw, Normalizer.Form.NFD);
            assertEquals(raw, s.replaceAll("\\p{M}+", ""), FastText.stripMarks(s));
            assertEquals(raw, s.replaceAll("\\p{M}", ""), FastText.stripMarks(s));
        }
    }

    @Test public void nullStillFailsLikeString() {
        assertThrows(NullPointerException.class, () -> FastText.collapseSpaces(null));
        assertThrows(NullPointerException.class, () -> FastText.stripMarks(null));
    }

    @Test public void foldMatchesTheFormsItReplaced() {
        java.util.regex.Pattern drop = java.util.regex.Pattern.compile("[^a-z0-9]+");
        for (String s : SAMPLES) {
            String folded = Normalizer.normalize(s.toLowerCase(java.util.Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
            assertEquals(s, folded, FastText.fold(s));
            assertEquals(s, folded.replaceAll("\\s+", " ").trim(), FastText.foldWords(s));
            assertEquals(s, drop.matcher(folded).replaceAll(" ").replaceAll("\\s+", " ").trim(), FastText.foldWords(s, drop));
        }
        assertEquals("", FastText.fold(null));
        assertEquals("", FastText.foldWords(null));
        assertEquals("", FastText.foldWords(null, drop));
    }
}
