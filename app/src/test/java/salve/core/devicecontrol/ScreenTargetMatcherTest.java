package salve.core.devicecontrol;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/** El puntero solo toca lo que Bryan nombró; ante la duda, pregunta. */
public class ScreenTargetMatcherTest {
    /** Pantalla de inicio de Spotify como la de su captura (etiquetas reales, límites aproximados). */
    private static List<ScreenTargetMatcher.Candidate> spotifyHome() {
        List<ScreenTargetMatcher.Candidate> c = new ArrayList<>();
        c.add(button("Todos", 170, 120, 358, 210));
        c.add(button("Música", 380, 120, 585, 210));
        c.add(button("Pódcasts", 610, 120, 846, 210));
        c.add(button("Canciones que te gustan", 45, 257, 527, 391));
        c.add(button("Clasicos", 551, 257, 1034, 391));
        c.add(button("lluvia Relajante Para Dormir", 45, 415, 527, 549));
        c.add(button("TEMAZOS FIESTA DISCOTECA", 551, 415, 1034, 549));
        c.add(button("Viejitas", 45, 573, 527, 707));
        c.add(button("Tus canciones más escuchadas de 2026", 45, 731, 527, 865));
        c.add(button("Reproducir", 955, 1418, 1046, 1508));
        c.add(button("Inicio", 90, 2080, 180, 2200));
        c.add(button("Buscar", 360, 2080, 450, 2200));
        c.add(button("Tu biblioteca", 590, 2080, 760, 2200));
        c.add(new ScreenTargetMatcher.Candidate("Soft Rain", false, false, 190, 1920, 500, 1970));
        return c;
    }

    private static ScreenTargetMatcher.Candidate button(String label, int l, int t, int r, int b) {
        return new ScreenTargetMatcher.Candidate(label, false, true, l, t, r, b);
    }

    private static String pick(String wanted) {
        List<ScreenTargetMatcher.Candidate> c = spotifyHome();
        ScreenTargetMatcher.Result r = ScreenTargetMatcher.match(wanted, c, false);
        return r.found() ? c.get(r.index).label : r.status.name();
    }

    @Test public void findsWhatHeNamesWithAccentsCaseAndFillerWords() {
        assertEquals("Clasicos", pick("Clásicos"));
        assertEquals("Clasicos", pick("donde pone clásicos"));
        assertEquals("Buscar", pick("el botón de buscar"));
        assertEquals("Viejitas", pick("viejitas"));
        assertEquals("TEMAZOS FIESTA DISCOTECA", pick("temazos fiesta"));
        assertEquals("Tu biblioteca", pick("tu biblioteca"));
        assertEquals("Música", pick("musica"));
    }

    @Test public void toleratesDictationSlips() {
        assertEquals("Viejitas", pick("biejitas"));
        assertEquals("Clasicos", pick("clasico"));
    }

    @Test public void iconsAreFoundByTheirDescription() {
        assertEquals("Reproducir", pick("reproducir"));
    }

    @Test public void ambiguousRequestsAreNotGuessed() {
        // «canciones» encaja con dos listas: Salve pregunta en vez de elegir una.
        assertEquals("AMBIGUOUS", pick("canciones"));
        ScreenTargetMatcher.Result r = ScreenTargetMatcher.match("canciones", spotifyHome(), false);
        assertEquals(2, r.alternatives.size());
        assertTrue(ScreenTargetMatcher.explainMiss("canciones", r.status, r.alternatives, false).contains("«"));
    }

    @Test public void unknownOrPlainTextIsNeverTouched() {
        assertEquals("NOT_FOUND", pick("ajustes de bluetooth"));
        assertEquals("NOT_FOUND", pick(""));
        // «Soft Rain» es texto sin acción: no es un objetivo para tocar.
        assertEquals("NOT_FOUND", pick("soft rain"));
    }

    @Test public void writingPicksTheNamedFieldOrTheOnlyOne() {
        List<ScreenTargetMatcher.Candidate> c = new ArrayList<>();
        c.add(button("Buscar", 0, 0, 100, 100));
        c.add(new ScreenTargetMatcher.Candidate("¿Qué te apetece escuchar?", true, true, 0, 200, 1000, 300));
        ScreenTargetMatcher.Result named = ScreenTargetMatcher.match("el buscador", c, true);
        assertTrue(named.found());
        assertEquals(1, named.index);
        assertTrue(ScreenTargetMatcher.match("", c, true).found());
        c.add(new ScreenTargetMatcher.Candidate("Mensaje", true, true, 0, 400, 1000, 500));
        assertEquals(ScreenTargetMatcher.Result.Status.AMBIGUOUS, ScreenTargetMatcher.match("", c, true).status);
        assertEquals(2, ScreenTargetMatcher.match("mensaje", c, true).index);
    }

    @Test public void writingWithoutAnyFieldExplainsTheNextStep() {
        List<ScreenTargetMatcher.Candidate> c = spotifyHome();
        ScreenTargetMatcher.Result r = ScreenTargetMatcher.match("buscador", c, true);
        assertFalse(r.found());
        assertTrue(ScreenTargetMatcher.explainMiss("buscador", r.status, r.alternatives, true).contains("Buscar"));
    }

    @Test public void zeroSizedElementsAreIgnored() {
        List<ScreenTargetMatcher.Candidate> c = new ArrayList<>();
        c.add(button("Buscar", 10, 10, 10, 10));
        assertFalse(ScreenTargetMatcher.match("buscar", c, false).found());
    }
    @Test public void incompleteOrDuplicateTraversalDoesNotChooseOne() {
        List<ScreenTargetMatcher.Candidate> c = new ArrayList<>();
        c.add(button("Ficticio", 0, 0, 100, 100));
        assertEquals(ScreenTargetMatcher.Result.Status.INCOMPLETE, ScreenTargetMatcher.match("Ficticio", c, false, false).status);
        c.add(button("Ficticio", 0, 0, 100, 100));
        assertEquals(ScreenTargetMatcher.Result.Status.AMBIGUOUS, ScreenTargetMatcher.match("Ficticio", c, false).status);
    }
    @Test public void namedFieldRequiresExactMatchOrKnownAlias() {
        List<ScreenTargetMatcher.Candidate> c = new ArrayList<>();
        c.add(new ScreenTargetMatcher.Candidate("Ficticio", true, true, 0, 0, 100, 100));
        assertFalse(ScreenTargetMatcher.match("Otro campo", c, true).found());
    }
}
