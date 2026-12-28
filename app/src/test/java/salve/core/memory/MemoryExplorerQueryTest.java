package salve.core.memory;

import org.junit.Test;
import java.time.LocalDate;
import java.time.ZoneId;
import static org.junit.Assert.*;

public class MemoryExplorerQueryTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 28);
    private static final ZoneId ZONE = ZoneId.of("Europe/Madrid");

    @Test public void browsesAllWithoutKeywordsOrDate() {
        MemoryExplorerQuery q = new MemoryExplorerQuery("", null, ZONE);
        assertFalse(q.hasText); assertFalse(q.dated);
        assertEquals("\"salvefilterempty\"", q.expression);
    }
    @Test public void tokenizesLiteralWordsWithoutFtsOperators() {
        MemoryExplorerQuery q = new MemoryExplorerQuery("Nouclau OR \"cobre\" -hoja*", null, ZONE);
        assertEquals("\"nouclau\" \"or\" \"cobre\" \"hoja\"", q.expression);
        assertTrue(q.hasText);
    }
    @Test public void usesLocalCalendarDateAndDstBoundaries() {
        MemoryExplorerQuery q = new MemoryExplorerQuery("", LocalDate.of(2026,3,29), ZONE);
        assertEquals(23L*3600000, q.to-q.from);
        q = new MemoryExplorerQuery("", LocalDate.of(2026,10,25), ZONE);
        assertEquals(25L*3600000, q.to-q.from);
    }
    @Test public void dateAndTextCanBeCombined() {
        MemoryExplorerQuery.Command c = MemoryExplorerQuery.command("Salve, muéstrame los recuerdos de hoy sobre Nouclau cobre", TODAY);
        assertNotNull(c); assertEquals(MemoryExplorerQuery.Action.DAY_AND_TEXT, c.action);
        assertEquals(TODAY, c.day); assertEquals("nouclau cobre", c.text);
        c = MemoryExplorerQuery.command("recuerdos de ayer", TODAY);
        assertEquals(TODAY.minusDays(1), c.day); assertEquals(MemoryExplorerQuery.Action.DAY, c.action);
        c = MemoryExplorerQuery.command("recuerdos de 2026-12-01 sobre lluvia", TODAY);
        assertEquals(LocalDate.of(2026,12,1), c.day);
    }
    @Test public void rejectsIncidentalAndInvalidCommands() {
        assertNull(MemoryExplorerQuery.command("la siguiente canción", TODAY));
        assertNull(MemoryExplorerQuery.command("recuerdos de 2026-13-01", TODAY));
        assertNull(MemoryExplorerQuery.command("hola", TODAY));
        assertNull(MemoryExplorerQuery.command("borra los recuerdos", TODAY));
    }
    @Test public void recognizesNavigationAndReadOnlyInspection() {
        assertEquals(MemoryExplorerQuery.Action.NEXT, MemoryExplorerQuery.command("¿Cuál es el siguiente?", TODAY).action);
        assertEquals(MemoryExplorerQuery.Action.PREVIOUS, MemoryExplorerQuery.command("Anterior.", TODAY).action);
        assertEquals(MemoryExplorerQuery.Action.ORIGIN, MemoryExplorerQuery.command("Muéstrame el origen", TODAY).action);
        assertEquals(MemoryExplorerQuery.Action.COUNT, MemoryExplorerQuery.command("¿Cuántos quedan?", TODAY).action);
        assertEquals(MemoryExplorerQuery.Action.ALL, MemoryExplorerQuery.command("Todos los recuerdos", TODAY).action);
        assertEquals(MemoryExplorerQuery.Action.LAST, MemoryExplorerQuery.command("Último", TODAY).action);
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsPunctuationOnlyFilter() {
        new MemoryExplorerQuery("***", TODAY, ZONE);
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsOverlongFilter() {
        new MemoryExplorerQuery(new String(new char[161]).replace('\0','a'), TODAY, ZONE);
    }
}
