package salve.core.voice;

import org.junit.Test;
import static org.junit.Assert.*;

public class NeuralPieceDeadlineTest {
    @Test public void delayedTimerCannotExpireReturnedOrLaterPiece(){
        NeuralPieceDeadline gate=new NeuralPieceDeadline();
        NeuralPieceDeadline.Lease first=gate.begin(1_000);
        assertNotNull(first);
        assertNull(gate.begin(2_000));
        assertEquals(120_000L,gate.remaining(first,1_000));
        assertFalse(gate.expire(first,120_999));
        assertEquals(1L,gate.remaining(first,120_999));
        assertTrue(gate.complete(first));
        NeuralPieceDeadline.Lease second=gate.begin(130_000);
        assertNotNull(second);
        assertFalse(gate.expire(first,250_000));
        assertEquals(-1L,gate.remaining(first,250_000));
        assertFalse(gate.poisoned());
        assertTrue(gate.complete(second));
    }

    @Test public void currentBlockedPieceExpiresExactlyOnceAndPreventsReuse(){
        NeuralPieceDeadline gate=new NeuralPieceDeadline();
        NeuralPieceDeadline.Lease blocked=gate.begin(10);
        assertFalse(gate.expire(blocked,120_009));
        assertTrue(gate.expire(blocked,120_010));
        assertTrue(gate.poisoned());
        assertFalse(gate.expire(blocked,120_011));
        assertFalse(gate.complete(blocked));
        assertNull(gate.begin(120_012));
        assertEquals(-1L,gate.remaining(blocked,120_012));
    }

    @Test public void eachPieceOfLongTextHasFreshDeadline(){
        NeuralPieceDeadline gate=new NeuralPieceDeadline();
        for(int i=0;i<100;i++){
            long now=i*40_000L;
            NeuralPieceDeadline.Lease piece=gate.begin(now);
            assertNotNull(piece);
            assertFalse(gate.expire(piece,now+39_999));
            assertTrue(gate.complete(piece));
        }
        assertFalse(gate.poisoned());
    }

    @Test public void exactProcessIdentityIsRequired(){
        assertTrue(NeuralTtsProcess.isNeural("com.salve.app","com.salve.app:neural_tts"));
        assertTrue(NeuralTtsProcess.isNeural("com.salve.debug","com.salve.debug:neural_tts"));
        for(String process:new String[]{"com.salve.app","com.salve.app:other","com.salve.app:neural_tts2","com.other:neural_tts","",null})
            assertFalse(NeuralTtsProcess.isNeural("com.salve.app",process));
        assertFalse(NeuralTtsProcess.isNeural(null,":neural_tts"));
        assertFalse(NeuralTtsProcess.isNeural("",":neural_tts"));
    }
}
