package salve.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ModelResultTest {
    @Test
    public void representsSuccessWithoutErrorText() {
        ModelResult result = ModelResult.success("hola", 12L);
        assertTrue(result.isSuccess());
        assertEquals("hola", result.getText());
        assertEquals(12L, result.getLatencyMillis());
    }

    @Test
    public void emptyAndPendingAreNeitherSuccessNorRuntimeFailure() {
        ModelResult empty = ModelResult.success("  ", 12).withProvider("Gemma");
        assertFalse(empty.isSuccess());
        assertEquals(ModelResult.Status.EMPTY, empty.getStatus());
        assertEquals("Gemma", empty.getProvider());
        ModelResult pending = ModelResult.pending(7);
        assertFalse(pending.isSuccess());
        assertEquals(ModelResult.Status.PENDING, pending.getStatus());
        assertEquals(7, pending.getLatencyMillis());
    }

    @Test
    public void representsFailureSeparately() {
        ModelResult result = ModelResult.failure(ModelResult.Status.TIMEOUT, "tardó demasiado", 45L);
        assertFalse(result.isSuccess());
        assertEquals(ModelResult.Status.TIMEOUT, result.getStatus());
        assertEquals("tardó demasiado", result.getError());
    }
    @Test public void invisibleOnlyTextIsNotPublicSuccess() {
        assertFalse(ModelResult.success("\u200b\u2060\u00a0",1).isSuccess());
        assertFalse(ModelResult.success("hola",1).withDisplayText("\u200b").isSuccess());
    }
    @Test public void unknownProviderDoesNotInventDeviceOrigin() {
        assertEquals(null,ModelResult.success("hola",1).withProvider("unsigned route").responseOrigin());
        assertEquals(null,ModelResult.success("hola",1).withProvider("Nodo secret\nprivate").responseOrigin());
    }
}
