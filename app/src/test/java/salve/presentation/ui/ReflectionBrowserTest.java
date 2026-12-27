package salve.presentation.ui;

import org.junit.Test;
import salve.core.mind.SelfModelJournal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class ReflectionBrowserTest {
    @Test public void visitsNewestFirstThenWrapsWithoutChangingOriginalOrder() {
        ReflectionBrowser browser = new ReflectionBrowser();
        List<String> source = new ArrayList<>(Arrays.asList("Primera", "Segunda", "Tercera"));
        browser.open(source);
        assertEquals(3, browser.size());
        assertEquals("Tercera", browser.current());
        assertEquals(1, browser.position());
        browser.next();
        assertEquals("Segunda", browser.current());
        assertEquals(2, browser.position());
        browser.next();
        assertEquals("Primera", browser.current());
        assertEquals(3, browser.position());
        browser.next();
        assertEquals("Tercera", browser.current());
        assertEquals(Arrays.asList("Primera", "Segunda", "Tercera"), source);
    }

    @Test public void snapshotIsStableUntilExplicitReopening() {
        ReflectionBrowser browser = new ReflectionBrowser();
        List<String> source = new ArrayList<>(Arrays.asList("Antigua", "Nueva"));
        browser.open(source);
        source.clear();
        source.add("Otra reflexión");
        browser.next();
        assertEquals("Antigua", browser.current());
        browser.open(source);
        assertEquals("Otra reflexión", browser.current());
        assertEquals(1, browser.position());
        assertEquals(1, browser.size());
    }

    @Test public void noSyntheticReflectionAndNoStaleSelectionOnEmpty() {
        ReflectionBrowser browser = new ReflectionBrowser();
        browser.open(Collections.singletonList("Registro"));
        browser.open(Arrays.asList("", "  ", null));
        browser.next();
        assertNull(browser.current());
        assertEquals(0, browser.size());
        assertEquals(0, browser.position());
        browser.open(null);
        browser.next();
        assertNull(browser.current());
    }

    @Test public void preservesExactRecordTextAndDuplicateEntries() {
        ReflectionBrowser browser = new ReflectionBrowser();
        String exact = " Reflexión literal\nsegunda línea ";
        browser.open(Arrays.asList(exact, exact));
        assertEquals(2, browser.size());
        assertEquals(exact, browser.current());
        browser.next();
        assertEquals(exact, browser.current());
        assertEquals(2, browser.position());
    }
    private static SelfModelJournal.Store readOnly(String raw) {
        return new SelfModelJournal.Store() {
            @Override public String read() { return raw; }
            @Override public void write(String ignored) { fail("browsing must not write the journal"); }
        };
    }

    @Test public void persistedExactOriginAndTimestampAreUsedWithoutReconstructingText() {
        ReflectionBrowser browser = new ReflectionBrowser();
        String json = "{\"schema\":1,\"thoughts\":["
                + "{\"id\":\"t1\",\"text\":\"Primera\",\"origin\":\"reflexión\",\"createdAt\":1000},"
                + "{\"id\":\"t2\",\"text\":\"No es reflexión\",\"origin\":\"curiosidad\",\"createdAt\":4000},"
                + "{\"id\":\"t3\",\"text\":\" Literal \\nlinea \",\"origin\":\"reflexión\",\"createdAt\":3000,\"sources\":[\"recuerdos:1\",\"acciones:a2\"]},"
                + "{\"id\":\"t4\",\"text\":\"Misma fecha\",\"origin\":\"reflexión\",\"createdAt\":3000},"
                + "{\"id\":\"t5\",\"text\":\"Otra cosa\",\"origin\":\"autodescubrimiento\",\"createdAt\":5000}],\"metrics\":{\"reflections\":7}}";
        browser.openPersistent(readOnly(json), Arrays.asList("Primera", "Sólo RAM"));
        assertEquals(3, browser.size()); // Seven cycle counts do not fabricate seven records.
        assertEquals("Misma fecha", browser.current());
        assertTrue(browser.currentDetail().contains("1970-01-01T00:00:03Z"));
        assertTrue(browser.currentDetail().contains("2 entradas no combinadas"));
        browser.next();
        assertEquals(" Literal \nlinea ", browser.current());
        assertTrue(browser.currentDetail().contains("recuerdos:1, acciones:a2"));
        assertFalse(browser.current().contains("Referencias registradas")); // chat draft is raw stored text only
        browser.next();
        assertEquals("Primera", browser.current());
        browser.next();
        assertEquals("Misma fecha", browser.current());
    }

    @Test public void cycleCountWithoutRecordedThoughtsStaysEmptyAndCorruptStoreIsDistinguished() {
        ReflectionBrowser browser = new ReflectionBrowser();
        browser.openPersistent(readOnly("{\"schema\":1,\"metrics\":{\"reflections\":7},\"thoughts\":[]}"), Collections.emptyList());
        assertEquals(0, browser.size());
        assertNull(browser.current());
        assertTrue(browser.emptyMessage().contains("contador de ciclos no equivale"));
        browser.openPersistent(readOnly("not json"), Collections.emptyList());
        assertEquals(0, browser.size());
        assertTrue(browser.emptyMessage().contains("No se pudo leer el diario"));
        browser.openPersistent(readOnly("not json"), Collections.singletonList("Registro RAM"));
        assertEquals("Registro RAM", browser.current());
        assertTrue(browser.currentDetail().contains("diario persistente no está disponible"));
    }

}
