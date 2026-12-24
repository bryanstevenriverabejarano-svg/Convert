package salve.data.sync;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
public class CloudOutboxPolicyTest {
    private static final String P="{\"type\":\"memory\",\"content\":\"synthetic\",\"time_ms\":101,\"tags\":[\"hecho_usuario\"]}";
    private CloudOutboxPolicy.Grant grant(String account) { return CloudOutboxPolicy.issue("api.pcloud.com:"+account,100); }
    @Test public void differentAccountDenied() {
        assertEquals(CloudOutboxPolicy.Outcome.HELD, CloudOutboxPolicy.send(grant("1"),grant("2"),()->true,0,P,()->{throw new AssertionError();},success->true));
    }
    @Test public void newGrantCannotRebind() {
        CloudOutboxPolicy.Grant a=grant("1"), b=grant("1");
        assertNotEquals(a.prefix(),b.prefix());
        assertEquals(CloudOutboxPolicy.Outcome.HELD,CloudOutboxPolicy.send(a,b,()->true,0,P,()->{throw new AssertionError();},success->true));
    }
    @Test public void revokeDuringDeliveryNeverAcknowledge() {
        AtomicBoolean valid=new AtomicBoolean(true);
        AtomicInteger commits=new AtomicInteger();
        CloudOutboxPolicy.Grant a=grant("1");
        assertEquals(CloudOutboxPolicy.Outcome.REVOKED,CloudOutboxPolicy.send(a,a,valid::get,0,P,()->{valid.set(false);return true;},ok->{commits.incrementAndGet();return true;}));
        assertEquals(0,commits.get());
    }
    @Test public void boundedFailureAndConditionalReceipt() {
        CloudOutboxPolicy.Grant a=grant("1");
        assertEquals(CloudOutboxPolicy.Outcome.FAILED,CloudOutboxPolicy.send(a,a,()->true,4,P,()->false,ok->{assertFalse(ok);return true;}));
        assertEquals(CloudOutboxPolicy.Outcome.HELD,CloudOutboxPolicy.send(a,a,()->true,5,P,()->{throw new AssertionError();},ok->true));
        assertEquals(CloudOutboxPolicy.Outcome.REVOKED,CloudOutboxPolicy.send(a,a,()->true,0,P,()->true,ok->false));
    }
    @Test public void onlyExplicitProvenance() {
        assertTrue(CloudOutboxPolicy.allowedPayload(P));
        assertFalse(CloudOutboxPolicy.allowedPayload(P.replace("hecho_usuario","investigacion_publica")));
        assertFalse(CloudOutboxPolicy.allowedPayload(P.replace("memory","visual_memory")));
        assertFalse(CloudOutboxPolicy.allowedPayload(P.replace("101","0")));
    }
    @Test public void legacyMetadataNeverGoesOutbound() {
        String legacy=P.substring(0,P.length()-1)+",\"emotion\":3}";
        assertTrue(CloudOutboxPolicy.allowedPayload(legacy));
        assertFalse(CloudOutboxPolicy.allowedOutboundPayload(legacy));
        assertTrue(CloudOutboxPolicy.allowedOutboundPayload(P));
        CloudOutboxPolicy.Grant a=grant("1");
        assertEquals(CloudOutboxPolicy.Outcome.HELD, CloudOutboxPolicy.send(a,a,()->true,0,legacy,()->{throw new AssertionError();},ok->true));
    }
    @Test public void boundedTimeAndBatch() {
        CloudOutboxPolicy.Grant a=grant("1");
        assertFalse(a.permitsNew(100)); assertFalse(a.permitsNew(99)); assertTrue(a.permitsNew(101));
        assertNull(CloudOutboxPolicy.issue("example.com:1",10));
        assertEquals(32,CloudOutboxPolicy.batchSize(Integer.MAX_VALUE));
        assertEquals(0,CloudOutboxPolicy.batchSize(-1));
    }
    @Test public void captureCannotBecomeOwnerAfterGuestRequest() {
        CloudOutboxPolicy.Grant a=grant("1");
        assertNull(CloudOutboxPolicy.capture(a,1,false,CloudOutboxPolicy.Purpose.PERSONAL_MEMORY));
        assertNull(CloudOutboxPolicy.capture(null,1,true,CloudOutboxPolicy.Purpose.PERSONAL_MEMORY));
    }
    @Test public void oldGenerationAndWrongPurposeAreNotPersisted() {
        CloudOutboxPolicy.Grant a=grant("1");
        CloudOutboxPolicy.Capture c=CloudOutboxPolicy.capture(a,7,true,CloudOutboxPolicy.Purpose.PERSONAL_MEMORY);
        assertTrue(CloudOutboxPolicy.permittedForCapture(c,a,7,true,CloudOutboxPolicy.Purpose.PERSONAL_MEMORY,P,101));
        assertFalse(CloudOutboxPolicy.permittedForCapture(c,a,8,true,CloudOutboxPolicy.Purpose.PERSONAL_MEMORY,P,101));
        assertFalse(CloudOutboxPolicy.permittedForCapture(c,a,7,false,CloudOutboxPolicy.Purpose.PERSONAL_MEMORY,P,101));
        assertFalse(CloudOutboxPolicy.permittedForCapture(c,grant("1"),7,true,CloudOutboxPolicy.Purpose.PERSONAL_MEMORY,P,101));
        assertFalse(CloudOutboxPolicy.permittedForCapture(c,a,7,true,CloudOutboxPolicy.Purpose.PROFILE_DELETION,P,101));
        assertFalse(CloudOutboxPolicy.permittedForCapture(c,a,7,true,CloudOutboxPolicy.Purpose.PERSONAL_MEMORY,P.replace("memory","user_message"),101));
        assertFalse(CloudOutboxPolicy.permittedForCapture(c,a,7,true,CloudOutboxPolicy.Purpose.PERSONAL_MEMORY,P,102));
    }
}
