package salve.core.cognition;

import static org.junit.Assert.*;
import org.junit.Test;

/** Aprender de las correcciones de Bryan, solo para acciones sencillas y con límites. */
public class LearnedPhrasesTest {
    static final class Memory implements LearnedPhrases.Store {
        String data;
        @Override public String load() { return data; }
        @Override public void save(String d) { data = d; }
    }

    @Test public void aQuickCorrectionIsLearnedAndSurvivesRestart() {
        Memory store = new Memory();
        LearnedPhrases p = new LearnedPhrases(store);
        p.unresolved("entra en me gusta", 1000);
        assertEquals("entra en me gusta", p.resolved("pon mis me gusta", "pon mis me gusta", 20_000));
        LearnedPhrases again = new LearnedPhrases(store);
        assertEquals("pon mis me gusta", again.lookup("Salve, entra en me gusta"));
    }

    @Test public void screenCorrectionNeedsASharedWord() {
        LearnedPhrases p = new LearnedPhrases(new Memory());
        p.unresolved("cuéntame lo de mi pantallita", 0);
        assertNotNull(p.resolved("léeme la pantalla", "léeme la pantalla", 5_000));
        p.unresolved("¿cómo estás?", 0);
        assertNull("sin palabra en común no es una corrección", p.resolved("léeme la pantalla", "léeme la pantalla", 5_000));
        assertNull(p.lookup("cómo estás"));
    }

    @Test public void tooLateOrRiskyActionsAreNotLearned() {
        LearnedPhrases p = new LearnedPhrases(new Memory());
        p.unresolved("ponme la pantalla", 0);
        assertNull(p.resolved("léeme la pantalla", "léeme la pantalla", LearnedPhrases.WINDOW_MS + 1));
        p.unresolved("telefonea a mamá ya", 0);
        assertNull("las llamadas nunca se aprenden", p.resolved("llama a mamá", "llama a mamá", 1_000));
    }

    @Test public void forgetEverything() {
        Memory store = new Memory();
        LearnedPhrases p = new LearnedPhrases(store);
        p.unresolved("quita la canción esta", 0);
        assertNotNull(p.resolved("pausa la canción", "pausa", 1_000));
        assertTrue(LearnedPhrases.isForgetCommand("Salve, olvida las frases que aprendiste"));
        assertEquals(1, p.forgetAll());
        assertNull(new LearnedPhrases(store).lookup("quita la canción esta"));
    }
}
