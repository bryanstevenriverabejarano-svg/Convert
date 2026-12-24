package salve.core.identity;
import static org.junit.Assert.*;
import org.junit.Test;
public class PrivateConfirmationTest {
    @Test public void onlySameVerifiedForegroundSessionCanConfirm() {
        SessionIdentity identity=new SessionIdentity();
        identity.onBiometricSuccess(1000);
        long bound=identity.generation();
        assertTrue(PrivateConfirmation.current(bound,identity.generation(),true));
        assertFalse(PrivateConfirmation.current(bound,identity.generation(),false));
        identity.onDeclaredName("Invitado","Bryan",java.util.Collections.emptyList(),1001);
        assertFalse(PrivateConfirmation.current(bound,identity.generation(),true));
        assertFalse(PrivateConfirmation.current(-1,-1,true));
        identity.onBiometricSuccess(1002);
        assertFalse(PrivateConfirmation.current(bound,identity.generation(),true));
    }
}
