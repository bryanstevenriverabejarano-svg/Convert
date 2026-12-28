package salve.core.reports;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.*;

public class IsolatedReportFlowTest {
    private static final String INPUT="Crea un informe PDF. Usa solo estos datos: A: 4; B: 8.";
    private static IsolatedReportDraft.Request request(){return IsolatedReportDraft.parse(INPUT);}
    @Test public void noOwnerOrStaleDispatchDoesNotPrepareOrWrite() {
        AtomicLong proof=new AtomicLong(0);AtomicLong now=new AtomicLong(0);
        IsolatedReportFlow<String> flow=new IsolatedReportFlow<>(proof::get,now::get);
        assertNull(flow.prepare(request(),0));
        proof.set(4);assertNull(flow.prepare(request(),3));
        assertEquals(IsolatedReportFlow.Result.NO_DRAFT,flow.confirm("other",(d,c)->{fail();return null;},r->fail()));
    }
    @Test public void confirmationWritesExactlyShownBodyJustOnce() {
        AtomicLong proof=new AtomicLong(4);AtomicLong now=new AtomicLong(1);
        IsolatedReportFlow<String> flow=new IsolatedReportFlow<>(proof::get,now::get);
        IsolatedReportDraft.Draft draft=flow.prepare(request(),4);
        AtomicInteger writes=new AtomicInteger(),pubs=new AtomicInteger();
        assertNotNull(draft); assertEquals(0,writes.get());
        assertEquals(IsolatedReportFlow.Result.NO_DRAFT,flow.confirm("wrong",(d,c)->{fail();return null;},r->fail()));
        assertEquals(IsolatedReportFlow.Result.SAVED,flow.confirm(draft.id,(d,current)->{
            assertSame(draft,d);assertTrue(current.getAsBoolean());writes.incrementAndGet();
            assertTrue(d.body.endsWith("A: 4; B: 8."));return "receipt";
        },r->{assertEquals("receipt",r);pubs.incrementAndGet();}));
        assertEquals(1,writes.get()); assertEquals(1,pubs.get());
        assertEquals(IsolatedReportFlow.Result.NO_DRAFT,flow.confirm(draft.id,(d,c)->{fail();return null;},r->fail()));
    }
    @Test public void expiresRevokedAndDifferentOwnerOrDiscardsNeverWrite() {
        AtomicLong proof=new AtomicLong(4);AtomicLong now=new AtomicLong(0);
        IsolatedReportFlow<String> flow=new IsolatedReportFlow<>(proof::get,now::get);
        for(int mode=0;mode<3;mode++) {
            proof.set(4); now.set(0);
            IsolatedReportDraft.Draft d=flow.prepare(request(),4);
            if(mode==0) now.set(180001);
            if(mode==1) proof.set(0);
            if(mode==2) proof.set(5);
            assertEquals(IsolatedReportFlow.Result.CANCELLED,flow.confirm(d.id,(x,c)->{fail();return null;},r->fail()));
        }
        proof.set(4);now.set(0);IsolatedReportDraft.Draft d=flow.prepare(request(),4);
        flow.discard(d.id);
        assertEquals(IsolatedReportFlow.Result.NO_DRAFT,flow.confirm(d.id,(x,c)->{fail();return null;},r->fail()));
    }
    @Test public void revocationDuringWriterPreventsPublishWithoutRetry() {
        AtomicLong proof=new AtomicLong(4);AtomicLong now=new AtomicLong(0);
        IsolatedReportFlow<String> flow=new IsolatedReportFlow<>(proof::get,now::get);
        IsolatedReportDraft.Draft d=flow.prepare(request(),4);
        assertEquals(IsolatedReportFlow.Result.CANCELLED,flow.confirm(d.id,(x,current)->{
            proof.set(0);assertFalse(current.getAsBoolean());return null;
        },r->fail()));
        proof.set(4);
        assertEquals(IsolatedReportFlow.Result.NO_DRAFT,flow.confirm(d.id,(x,c)->{fail();return null;},r->fail()));
    }
    @Test public void missingReceiptNeverPretendsToPublish() {
        IsolatedReportFlow<String> flow=new IsolatedReportFlow<>(()->4L,()->0L);
        IsolatedReportDraft.Draft d=flow.prepare(request(),4);
        assertEquals(IsolatedReportFlow.Result.WRITE_FAILED,flow.confirm(d.id,(x,c)->null,r->fail()));
        d=flow.prepare(request(),4);
        assertEquals(IsolatedReportFlow.Result.SAVED_NOT_PUBLISHED,flow.confirm(d.id,(x,c)->"receipt",r->{throw new IllegalStateException();}));
    }

    @Test public void actualIdentitySessionCannotReusePresumedGuestOrReauthProof() {
        salve.core.identity.SessionIdentity session=new salve.core.identity.SessionIdentity();
        AtomicLong wall=new AtomicLong(1000L), elapsed=new AtomicLong(0L);
        IsolatedReportFlow<String> flow=new IsolatedReportFlow<>(
                ()->session.memoryVerificationStamp(wall.get()),elapsed::get);
        assertTrue(session.privateAccess(false,wall.get()));
        assertNull(flow.prepare(request(),0));
        session.onBiometricSuccess(wall.get());
        long old=session.memoryVerificationStamp(wall.get());
        IsolatedReportDraft.Draft draft=flow.prepare(request(),old);
        assertNotNull(draft);
        wall.incrementAndGet(); session.onBiometricSuccess(wall.get());
        assertEquals(IsolatedReportFlow.Result.CANCELLED,flow.confirm(draft.id,(d,c)->{fail();return null;},r->fail()));
        session.onNotCreator();
        assertNull(flow.prepare(request(),old));
    }
}
