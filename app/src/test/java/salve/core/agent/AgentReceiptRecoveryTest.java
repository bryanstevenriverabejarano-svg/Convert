package salve.core.agent;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.*;

public class AgentReceiptRecoveryTest {
    @Test public void timeoutAfterCommitReplaysIdenticalRequestWithoutDuplicate() throws Exception {
        Map<String,String> durable = new HashMap<>();
        for (int i=0; i<12; i++) {
            String key = "unique-request-" + i;
            AtomicInteger commits = new AtomicInteger(), calls = new AtomicInteger();
            String answer = AgentReceiptRecovery.once(() -> {
                calls.incrementAndGet();
                if (!durable.containsKey(key)) {
                    commits.incrementAndGet(); durable.put(key,"verified-receipt:"+key);
                    throw new SocketTimeoutException(); // lost reply AFTER commit
                }
                return durable.get(key);
            }, () -> false);
            assertEquals("verified-receipt:"+key, answer);
            assertEquals(2,calls.get()); assertEquals(1,commits.get());
        }
    }
    @Test public void transientTransportFailureBeforeExecutionCanRecover() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        assertEquals("receipt", AgentReceiptRecovery.once(() -> {
            if (calls.incrementAndGet()==1) throw new IOException();
            return "receipt";
        }, ()->false));
        assertEquals(2,calls.get());
    }
    @Test public void validToolErrorIsNotTransportFailureNorRetried() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        assertEquals("ERROR",AgentReceiptRecovery.once(()->{ calls.incrementAndGet(); return "ERROR"; },()->false));
        assertEquals(1,calls.get());
    }
    @Test public void rejectedHttpOrMalformedReceiptNeverRetriggers() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        try { AgentReceiptRecovery.once(()->{ calls.incrementAndGet(); throw new AgentReceiptRecovery.NonReceipt(); },()->false); fail(); }
        catch(AgentReceiptRecovery.NonReceipt expected){ assertEquals(1,calls.get()); }
    }
    @Test public void exhaustedRecoveryIsUnknownAndNeverAnnouncesSuccess() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        try { AgentReceiptRecovery.once(()->{calls.incrementAndGet();throw new IOException("sensitive");},()->false);fail(); }
        catch(AgentReceiptRecovery.Unconfirmed expected){ assertEquals(2,calls.get()); assertFalse(expected.getMessage().contains("sensitive")); }
    }
    @Test public void stoppedBeforeOrBetweenAttemptsNeverReplays() throws Exception {
        AtomicBoolean stopped = new AtomicBoolean(true); AtomicInteger calls = new AtomicInteger();
        try { AgentReceiptRecovery.once(()->{calls.incrementAndGet();return "receipt";},stopped::get);fail(); }
        catch(CancellationException expected){assertEquals(0,calls.get());}
        stopped.set(false);
        try { AgentReceiptRecovery.once(()->{calls.incrementAndGet();stopped.set(true);throw new IOException();},stopped::get);fail(); }
        catch(CancellationException expected){assertEquals(1,calls.get());}
    }
    @Test public void completedResponseAfterPauseDoesNotBecomeAUsableReceipt() throws Exception {
        AtomicBoolean stopped=new AtomicBoolean();
        try { AgentReceiptRecovery.once(()->{stopped.set(true);return "receipt";},stopped::get);fail(); }
        catch(CancellationException expected){assertTrue(stopped.get());}
    }
}
