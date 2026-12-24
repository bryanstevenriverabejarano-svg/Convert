package salve.core.identity;
import org.junit.Test;
import static org.junit.Assert.*;
public class OwnerReviewTicketTest {
 @Test public void verificationAndExplicitReviewRequired() {
   OwnerReviewTicket t = new OwnerReviewTicket(100, 4);
   assertFalse(t.consume(true,true,4,101));
   t = new OwnerReviewTicket(100,4);
   assertTrue(t.authenticate(true,true,5,101));
   assertTrue(t.consume(true,true,5,102));
   assertFalse(t.consume(true,true,5,103));
 }
 @Test public void staleOwnerAndCancellationFailClosed() {
   OwnerReviewTicket t = new OwnerReviewTicket(100,4);
   assertFalse(t.authenticate(true,true,6,101));
   t = new OwnerReviewTicket(100,4);
   assertTrue(t.authenticate(true,true,5,101));
   assertFalse(t.consume(true,false,5,102));
   t = new OwnerReviewTicket(100,4);
   assertTrue(t.authenticate(true,true,5,101));
   t.cancel(); assertFalse(t.consume(true,true,5,102));
 }
 @Test public void deadlineAndNativeRejectionFailClosed() {
   OwnerReviewTicket t = new OwnerReviewTicket(100,4);
   assertFalse(t.authenticate(false,true,5,101));
   t = new OwnerReviewTicket(100,4);
   assertTrue(t.authenticate(true,true,5,101));
   assertFalse(t.consume(true,true,5,100+OwnerReviewTicket.TTL_MS));
   t = new OwnerReviewTicket(100,4);
   assertFalse(t.authenticate(true,true,5,99));
 }
}
