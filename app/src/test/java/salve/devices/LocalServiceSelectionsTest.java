package salve.devices;

import java.util.concurrent.atomic.AtomicLong;
import org.junit.Test;
import static org.junit.Assert.*;

public class LocalServiceSelectionsTest {
    @Test public void replacementLossAndCloseInvalidateExactObservation() {
        AtomicLong clock = new AtomicLong();
        LocalServiceSelections<Object> state = new LocalServiceSelections<>(clock::get);
        Object previous = new Object(), replacement = new Object();
        state.observe("same-name|http", previous);
        assertTrue(state.remember("same-name|http", previous, "http://192.0.2.1/"));
        state.observe("same-name|http", replacement);
        assertFalse(state.consume("same-name|http", previous, "http://192.0.2.1/"));
        assertTrue(state.remember("same-name|http", replacement, "http://192.0.2.2/"));
        state.lost("same-name|http");
        assertFalse(state.consume("same-name|http", replacement, "http://192.0.2.2/"));
        state.observe("same-name|http", replacement);
        assertTrue(state.remember("same-name|http", replacement, "http://192.0.2.2/"));
        state.close();
        assertFalse(state.consume("same-name|http", replacement, "http://192.0.2.2/"));
        assertTrue(state.list().isEmpty());
    }

    @Test public void confirmationIsSingleUseAndExpiresWithoutNetworkAction() {
        AtomicLong clock = new AtomicLong();
        LocalServiceSelections<Object> state = new LocalServiceSelections<>(clock::get);
        Object selected = new Object();
        state.observe("a", selected);
        assertTrue(state.remember("a", selected, "http://192.0.2.1/"));
        assertTrue(state.consume("a", selected, "http://192.0.2.1/"));
        assertFalse(state.consume("a", selected, "http://192.0.2.1/"));
        assertTrue(state.remember("a", selected, "http://192.0.2.1/"));
        clock.set(31_000);
        assertFalse(state.consume("a", selected, "http://192.0.2.1/"));
    }
}
