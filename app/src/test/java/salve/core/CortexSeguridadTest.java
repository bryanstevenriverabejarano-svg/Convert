package salve.core;

import org.junit.Test;
import static org.junit.Assert.*;

public final class CortexSeguridadTest {
    @Test public void onlyExactRequestAndNeverBroadDeletion() {
        assertTrue(CortexSeguridad.resetRequested("Salve, reinicia tu mente."));
        assertFalse(CortexSeguridad.resetRequested("no reinicia tu mente"));
        assertFalse(CortexSeguridad.resetRequested("dijo reinicia tu mente"));
        assertFalse(CortexSeguridad.resetRequested("olvida todo"));
        assertTrue(CortexSeguridad.broadForgetRequested("olvida todo"));
    }
    @Test public void requiresFreshNativeAuthenticationAndCanOnlyConsumeOnce() {
        CortexSeguridad gate = new CortexSeguridad();
        long t = gate.begin(100, 4);
        assertFalse(gate.consume(t, 101, 4));
        assertFalse(gate.authenticated(t, 101, 4));
        assertTrue(gate.authenticated(t, 102, 5));
        assertFalse(gate.consume(t, 103, 5));
        assertFalse(gate.confirm(t, 103, 6, true));
        assertTrue(gate.confirm(t, 103, 5, true));
        assertFalse(gate.consume(t, 103, 6));
        assertTrue(gate.consume(t, 103, 5));
        assertFalse(gate.consume(t, 104, 5));
    }
    @Test public void cancellationAndReplacementRevokeLateCallbacks() {
        CortexSeguridad gate = new CortexSeguridad();
        long old = gate.begin(100, 4);
        assertTrue(gate.cancel());
        assertFalse(gate.authenticated(old, 101, 5));
        long next = gate.begin(102, 5);
        assertTrue(gate.authenticated(next, 103, 6));
        gate.cancel(old);
        assertTrue(gate.pending(next, 104));
        assertFalse(gate.confirm(next, 105, 6, false));
        assertFalse(gate.consume(next, 105, 6));
    }
    @Test public void expiryAndClockRegressionFailClosed() {
        CortexSeguridad gate = new CortexSeguridad();
        long t = gate.begin(100, 4);
        assertFalse(gate.authenticated(t, 99, 5));
        assertTrue(gate.authenticated(t, 101, 5));
        assertTrue(gate.confirm(t, 102, 5, true));
        assertFalse(gate.consume(t, 100 + CortexSeguridad.TTL_MS, 5));
    }
}
