package salve.presentation.ui;

import org.junit.Test;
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
}
