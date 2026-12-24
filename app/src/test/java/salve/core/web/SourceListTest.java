package salve.core.web;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class SourceListTest {
    @Test public void listsTitleHostAndUrlOncePerPage() {
        List<String[]> sources = Arrays.asList(
                new String[]{"Vitoria-Gasteiz - Wikipedia", "https://es.wikipedia.org/wiki/Vitoria"},
                new String[]{"Repetida", "https://es.wikipedia.org/wiki/Vitoria"},
                new String[]{"", "https://www.elcorreo.com/alava/noticia"});
        String note = SourceList.note(sources);
        assertTrue(note.contains("lectura no comprobada"));
        assertTrue(SourceList.observedNote(Arrays.asList(SourceList.ReadReceipt.observed("Leída",
                "https://es.wikipedia.org/wiki/Vitoria", "contenido", 123L))).contains("Fuentes que he leído"));
        assertNull(SourceList.ReadReceipt.observed("No leída", "https://es.wikipedia.org/wiki/Vitoria", "", 123L));
        assertTrue(note.contains("• Vitoria-Gasteiz - Wikipedia (es.wikipedia.org)\n  https://es.wikipedia.org/wiki/Vitoria"));
        assertTrue(note.contains("• elcorreo.com\n  https://www.elcorreo.com/alava/noticia"));
        assertFalse(note.contains("Repetida"));
    }

    @Test public void nothingReadMeansNoNote() {
        assertEquals("", SourceList.note(new ArrayList<>()));
        assertEquals("", SourceList.note(Arrays.asList(new String[][]{{"x", "javascript:alert(1)"}})));
    }

    @Test public void atMostFiveSources() {
        List<String[]> many = new ArrayList<>();
        for (int i = 0; i < 9; i++) many.add(new String[]{"P" + i, "https://ejemplo.org/" + i});
        String note = SourceList.note(many);
        assertTrue(note.contains("/4"));
        assertFalse(note.contains("/5"));
    }
    @Test public void invisibleTextCannotProveReadingAndTitleCannotReverseUi() {
        assertNull(SourceList.ReadReceipt.observed("x","https://example.org/a","\u200b",1));
        assertNull(SourceList.ReadReceipt.observed("x","https://example.org/a","texto",Long.MAX_VALUE));
        String title=SourceList.note(java.util.Collections.singletonList(new String[]{"ABC\u202eDEF","https://example.org/a"}));
        assertFalse(title.contains("\u202e"));
        assertTrue(title.contains("ABC DEF"));
    }
}
