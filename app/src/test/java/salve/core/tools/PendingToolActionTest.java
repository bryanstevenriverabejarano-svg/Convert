package salve.core.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PendingToolActionTest {
    @Test
    public void expiresAfterTtl() {
        PendingToolAction action = PendingToolAction.tap(10, 20, 1_000L);
        assertFalse(action.isExpired(1_500L, 1_000L));
        assertTrue(action.isExpired(2_001L, 1_000L));
    }

    @Test
    public void clampsCoordinates() {
        org.junit.Assert.assertThrows(IllegalArgumentException.class, () -> PendingToolAction.tap(-5, 50_000, 1L));
        assertTrue(PendingToolAction.tap(5, 10, 1000).isExpired(999, 1000));
    }

    @Test
    public void limitsSensitivePayloadSize() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 3_000; i++) text.append('a');
        org.junit.Assert.assertThrows(IllegalArgumentException.class, () -> PendingToolAction.writeText(text.toString(), 1L));
    }

    @Test
    public void namedTargetsKeepWhatBryanSaid() {
        PendingToolAction tap = PendingToolAction.tapTarget("  Clásicos ", 0L);
        assertEquals(PendingToolAction.Type.TAP_TARGET, tap.getType());
        assertEquals("Clásicos", tap.getTarget());
        assertEquals("tocar «Clásicos»", tap.describe());
        PendingToolAction write = PendingToolAction.writeInto("buscador", "Ken-Y", 0L);
        assertEquals("Ken-Y", write.getPayload());
        assertTrue(write.describe().contains("«buscador»"));
        assertTrue(PendingToolAction.writeInto(null, "hola", 0L).describe().contains("el campo de texto"));
        assertEquals("", PendingToolAction.writeText("hola", 0L).getTarget());
    }
    @Test public void expiredActionNeverBecomesValidAndBadTimeCannotOverflow() {
        PendingToolAction action=PendingToolAction.tap(2,2,1000);
        assertTrue(action.isExpired(999,1000));
        assertTrue(action.isExpired(1100,1000));
        assertTrue(PendingToolAction.tap(2,2,Long.MIN_VALUE).isExpired(Long.MAX_VALUE,1000));
        org.junit.Assert.assertThrows(IllegalArgumentException.class,
                () -> PendingToolAction.tapTarget("ABC\u202eDEF",100));
    }
}
