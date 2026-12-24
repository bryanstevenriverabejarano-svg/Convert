package salve.services;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.concurrent.atomic.AtomicInteger;
public class VoiceSessionLeaseTest {
    @Test public void oldStopOrUpdateCannotAffectNewSession() {
        VoiceSessionLease lease = new VoiceSessionLease();
        AtomicInteger oldEnds = new AtomicInteger(), newEnds = new AtomicInteger();
        String a = lease.begin(oldEnds::incrementAndGet);
        assertFalse(lease.running(a));
        assertNull(lease.begin(newEnds::incrementAndGet));
        assertTrue(lease.markRunning(a));
        assertTrue(lease.revoke(a));
        String b = lease.begin(newEnds::incrementAndGet);
        assertNotEquals(a,b);
        assertTrue(lease.markRunning(b));
        lease.endIfCurrent(a);
        assertFalse(lease.markRunning(a));
        assertFalse(lease.revoke(a));
        assertTrue(lease.running(b));
        assertEquals(0,oldEnds.get());
        assertEquals(0,newEnds.get());
        lease.endIfCurrent(b); lease.endIfCurrent(b);
        assertEquals(1,newEnds.get());
    }
}
