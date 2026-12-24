package salve.car;
import static org.junit.Assert.*;
import org.junit.After;
import org.junit.Test;
import java.util.concurrent.atomic.AtomicInteger;
public class CarVoiceStatusTest {
    @After public void reset() { CarVoiceStatus.set(null); }
    @Test public void privateReplyNeverBecomesMetadata() {
        CarVoiceStatus.set("a","Te escucho…");
        CarVoiceStatus.reply("PRIVATE_MARKER");
        assertNull(CarVoiceStatus.lastReply());
        assertFalse(CarVoiceStatus.line().contains("PRIVATE_MARKER"));
        CarVoiceStatus.clear("a");
        CarVoiceStatus.set("b","PRIVATE_STATE");
        assertEquals("Conversación por voz activa", CarVoiceStatus.line());
        assertNull(CarVoiceStatus.lastReply());
    }
    @Test public void unicodeNeverSplitsSurrogates() {
        String source = "a".repeat(118) + "😀" + "b".repeat(5);
        String shown = CarVoiceStatus.shorten(source);
        assertEquals(120, shown.codePointCount(0, shown.length()));
        assertTrue(shown.endsWith("😀…"));
    }
    @Test public void staleCloseCannotResetCurrentSession() {
        CarVoiceStatus.set("a","Te escucho…");
        CarVoiceStatus.set("b","Pensando…");
        CarVoiceStatus.clear("a");
        assertTrue(CarVoiceStatus.active());
        assertEquals("Procesando", CarVoiceStatus.line());
        CarVoiceStatus.clear("b");
        assertFalse(CarVoiceStatus.active());
        assertNull(CarVoiceStatus.sessionId());
    }
    @Test public void repeatedStatesDoNotNotifyAndReplyNotRetained() {
        AtomicInteger calls = new AtomicInteger();
        CarVoiceStatus.Listener l = calls::incrementAndGet;
        CarVoiceStatus.addListener(l);
        try {
            CarVoiceStatus.set("same","Pensando…");
            CarVoiceStatus.set("same","Pensando…");
            CarVoiceStatus.reply("PRIVATE");
            CarVoiceStatus.set("same","Hablando…");
            assertEquals(2,calls.get());
        } finally { CarVoiceStatus.removeListener(l); }
    }
}
