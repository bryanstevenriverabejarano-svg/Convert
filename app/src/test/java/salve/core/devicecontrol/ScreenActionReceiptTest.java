package salve.core.devicecontrol;
import org.junit.Test;
import static org.junit.Assert.*;
import salve.core.devicecontrol.ScreenActionReceipt.Binding;
import salve.core.devicecontrol.ScreenActionReceipt.Operation;
public class ScreenActionReceiptTest {
    private static Binding write(String text) { return new Binding(Operation.FOCUSED_WRITE,"com.example.a","",text,0,0); }
    @Test public void exactSameSingleUseBindingIsRequired() {
        ScreenActionReceipt guard = new ScreenActionReceipt();
        Binding a = write("fictitious");
        guard.approve(a, 1, 1000);
        assertTrue(guard.consume(a, write("fictitious"), 1, 1001));
        assertFalse(guard.consume(a, write("fictitious"), 1, 1002));
        guard.approve(a, 1, 1000);
        assertFalse(guard.consume(write("fictitious"), write("fictitious"), 1, 1001));
    }
    @Test public void changedPayloadOwnerExpiryOrActionNeverWorks() {
        ScreenActionReceipt guard = new ScreenActionReceipt();
        Binding a = write("fictitious");
        guard.approve(a, 1, 1000);
        assertFalse(guard.consume(a, write("different"), 1, 1001));
        guard.approve(a, 1, 1000);
        assertFalse(guard.consume(a, a, 2, 1001));
        guard.approve(a, 1, 1000);
        assertFalse(guard.consume(a, a, 1, 62000));
        guard.approve(a, 1, 1000);
        assertFalse(guard.consume(a,new Binding(Operation.POINT_CLICK,"com.example.a","","",10,10),1,1001));
        guard.approve(a,1,1000); guard.invalidate();
        assertFalse(guard.consume(a,a,1,1001));
    }
}
