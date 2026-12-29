package salve.core.voice;

import org.junit.Test;
import static org.junit.Assert.*;
import static salve.core.voice.TypedSpeechDeadline.State.*;

public class TypedSpeechDeadlineTest {
    @Test public void twoIdleObservationsAfterDeadlineAndOnlyOneTerminal(){
        TypedSpeechDeadline d=new TypedSpeechDeadline(52,0);
        assertEquals(150_000L,d.delay(0));
        assertFalse(d.observe(149_999L,IDLE));
        assertFalse(d.observe(150_000L,IDLE));
        assertFalse(d.observe(154_999L,IDLE));
        assertTrue(d.observe(155_000L,IDLE));
        assertFalse(d.observe(160_000L,IDLE));
    }

    @Test public void speechOrUnknownBreaksIdleEvidenceAndLongTextWaits(){
        TypedSpeechDeadline d=new TypedSpeechDeadline(1200,0);
        assertEquals(360_000L,d.delay(0));
        assertFalse(d.observe(359_999L,IDLE));
        assertFalse(d.observe(360_000L,IDLE));
        assertFalse(d.observe(365_000L,SPEAKING));
        assertFalse(d.observe(370_000L,IDLE));
        assertFalse(d.observe(375_000L,UNKNOWN));
        assertFalse(d.observe(380_000L,IDLE));
        assertTrue(d.observe(385_000L,IDLE));
    }
}
