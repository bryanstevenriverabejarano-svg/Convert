package salve.core.reports;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

public class IllustratedReportPolicyTest {
    @Test public void proofMustBeCurrentAndVerifiedBeforeSelection(){
        AtomicBoolean foreground=new AtomicBoolean(true);
        AtomicLong proof=new AtomicLong(0),time=new AtomicLong(1000);
        IllustratedReportGate gate=new IllustratedReportGate(foreground::get,proof::get,time::get);
        assertNull(gate.begin(0));assertNull(gate.begin(7));
        proof.set(7);
        IllustratedReportGate.Ticket ticket=gate.begin(7);
        assertNotNull(ticket);assertTrue(ticket.getAsBoolean());
        proof.set(8);
        assertFalse(ticket.getAsBoolean());
        assertNull(gate.begin(7));
    }
    @Test public void backgroundCancellationAndNewSelectionInvalidateOldTicket(){
        AtomicBoolean foreground=new AtomicBoolean(true);
        AtomicLong proof=new AtomicLong(7),time=new AtomicLong(1000);
        IllustratedReportGate gate=new IllustratedReportGate(foreground::get,proof::get,time::get);
        IllustratedReportGate.Ticket first=gate.begin(7);
        gate.cancel();assertFalse(first.getAsBoolean());
        IllustratedReportGate.Ticket second=gate.begin(7);
        IllustratedReportGate.Ticket third=gate.begin(7);
        assertFalse(second.getAsBoolean());assertTrue(third.getAsBoolean());
        foreground.set(false);assertFalse(third.getAsBoolean());assertNull(gate.begin(7));
    }
    @Test public void confirmationExpiresEvenWithSameOwner(){
        AtomicLong time=new AtomicLong(1000);
        IllustratedReportGate gate=new IllustratedReportGate(()->true,()->7L,time::get);
        IllustratedReportGate.Ticket ticket=gate.begin(7);
        time.set(181000);assertTrue(ticket.getAsBoolean());
        time.set(181001);assertFalse(ticket.getAsBoolean());
    }
    @Test public void layoutBoundsAndAspectRatio(){
        assertTrue(ReportImageLayout.validDimensions(2048,1024));
        assertFalse(ReportImageLayout.validDimensions(2048,2048));
        assertFalse(ReportImageLayout.validDimensions(2049,10));
        assertFalse(ReportImageLayout.validDimensions(0,100));
        assertFalse(ReportImageLayout.validDimensions(Integer.MAX_VALUE,Integer.MAX_VALUE));
        for(int[] size:new int[][]{{2048,1024},{400,1200},{500,500},{1,1}}){
            ReportImageLayout.Box b=ReportImageLayout.fit(size[0],size[1]);
            assertEquals(size[0]/(float)size[1],b.width()/b.height(),0.001f);
            assertTrue(b.left>=ReportImageLayout.MARGIN-0.01f);
            assertTrue(b.right<=ReportImageLayout.PAGE_WIDTH-ReportImageLayout.MARGIN+0.01f);
            assertTrue(b.top>=ReportImageLayout.IMAGE_TOP-0.01f);
            assertTrue(b.bottom<=ReportImageLayout.IMAGE_BOTTOM+0.01f);
        }
    }
    @Test public void suppliedTextIsBoundedNotSilentlyTruncated(){
        ReportImageLayout.validateText("Dos círculos. No son rojos.",1800);
        assertEquals("Ejemplo (una figura)",ReportImageLayout.caption("Ejemplo\n(una figura)"));
        for(String invalid:new String[]{"", "x".repeat(1801), "bad\u0001", "bad\uD800"}){
            try{ReportImageLayout.validateText(invalid,1800);fail(invalid);}catch(IllegalArgumentException expected){}
        }
        try{ReportImageLayout.caption("x".repeat(201));fail();}catch(IllegalArgumentException expected){}
    }
}
