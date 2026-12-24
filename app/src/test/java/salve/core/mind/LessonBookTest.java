package salve.core.mind;

import static org.junit.Assert.*;
import org.junit.Test;

public class LessonBookTest {
    static final class Memory implements SelfModelJournal.Store {
        String json;
        @Override public String read() { return json; }
        @Override public void write(String j) { json = j; }
    }

    @Test public void learnsFromCorrectionsAndRemembersThem() {
        assertTrue(LessonBook.isCorrection("Pues no me estas mostrando el dibujo joder"));
        assertTrue(LessonBook.isCorrection("No. Muéstrame el dibujo"));
        assertTrue(LessonBook.isCorrection("otra vez lo mismo"));
        assertFalse(LessonBook.isCorrection("noche estrellada"));
        assertFalse(LessonBook.isCorrection("¿Qué tal estás?"));

        Memory m = new Memory();
        long[] now = {1000};
        LessonBook book = new LessonBook(m, () -> now[0]);
        book.learn("bryan", "dibuja un vestido", "Estoy terminando de refinar el detalle del vestido.",
                "Bryan me corrigió: «no me estás mostrando el dibujo»");
        now[0] = 2000;
        LessonBook.Lesson again = book.learn("bryan", "dibuja un vestido de verano", "Claro que sí.",
                "Bryan me corrigió: «no me estás mostrando el dibujo del vestido»");
        assertEquals("se refuerza en vez de duplicarse", 1, book.size());
        assertEquals(2, again.times);
        String block = new LessonBook(m, () -> 3000).render("dibuja un vestido", 3);
        assertTrue("persiste y se aplica", block.contains("no me estás mostrando el dibujo"));
        assertTrue(block.contains("×2"));
    }

    @Test public void unrelatedLessonsNoLongerLeakIntoEveryTurn() {
        LessonBook book = new LessonBook(new Memory(), () -> 1000);
        for (int i = 0; i < 3; i++)
            book.learn("bryan", "dibuja un vestido", "Claro.", "Bryan me corrigió: «enséñame el dibujo»");
        assertEquals("", book.render("qué tiempo hace mañana en Vitoria", 3));
        assertTrue(book.render("dibuja un vestido rojo", 3).contains("enséñame el dibujo"));
    }

    @Test public void learnsWhichLessonsActuallyHelp() {
        Memory m = new Memory();
        LessonBook book = new LessonBook(m, () -> 1000);
        LessonBook.Lesson l = book.learn("bryan", "pon musica", "Te la pongo.", "Bryan me corrigió: «no la pusiste, ponla de verdad»");
        assertEquals(0.5, l.utility(), 1e-9);
        book.render("pon musica de rock", 2);
        book.observeOutcome(false);            // no volvió a corregirla: la lección sirvió
        assertEquals(1, l.shown);
        assertEquals(1, l.held);
        assertTrue(l.utility() > 0.5);
        book.observeOutcome(true);             // sin lecciones pendientes no cuenta nada
        assertEquals(0, l.failedAfter);
        LessonBook reloaded = new LessonBook(m, () -> 2000);
        assertEquals("la utilidad persiste", 1, reloaded.all().get(0).held);
    }

    @Test public void aLessonThatKeepsFailingAsksForAnotherStrategy() {
        LessonBook book = new LessonBook(new Memory(), () -> 1000);
        book.learn("bryan", "pon musica", "Te la pongo.", "Bryan me corrigió: «no la pusiste»");
        for (int i = 0; i < 2; i++) { book.render("pon musica", 2); book.observeOutcome(true); }
        String block = book.render("pon musica", 2);
        assertTrue(block.contains("cambia de estrategia"));
        assertTrue(book.all().get(0).notWorking());
    }

    @Test public void usefulLessonsOutrankEquallyRelevantUselessOnes() {
        LessonBook book = new LessonBook(new Memory(), () -> 1000);
        LessonBook.Lesson good = book.learn("bryan", "resumen del correo", "Largo.", "Bryan me corrigió: «resume el correo en tres frases»");
        LessonBook.Lesson bad = book.learn("bryan", "traduce el texto", "Mal.", "Bryan me corrigió: «traduce literal, sin adornos»");
        good.held = 6; bad.failedAfter = 6; good.shown = bad.shown = 6;
        java.util.List<LessonBook.Lesson> top = book.relevant("resume y traduce el correo y el texto", 1);
        assertEquals(1, top.size());
        assertTrue(top.get(0) == good);
    }
}
