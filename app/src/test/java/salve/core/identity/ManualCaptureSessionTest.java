package salve.core.identity;
import org.junit.Test;
import static org.junit.Assert.*;
public class ManualCaptureSessionTest {
    @Test public void actualHostAndGenerationRequired() {
        ManualCaptureSession<Object> grant = new ManualCaptureSession<>(); Object host = new Object();
        assertFalse(grant.allows(host, 1, true));
        assertTrue(grant.grant(host, 1, grant.epoch()));
        assertTrue(grant.allows(host, 1, true));
        assertFalse(grant.allows(new Object(), 1, true));
        assertFalse(grant.allows(host, 2, true));
        assertFalse(grant.allows(host, 1, false));
        assertFalse(new ManualCaptureSession<Object>().allows(host, 1, true));
    }
    @Test public void screenOffOrCloseInvalidatesLateCallback() {
        ManualCaptureSession<Object> grant = new ManualCaptureSession<>(); Object host = new Object(); long old = grant.epoch();
        assertTrue(grant.grant(host, 1, old));
        assertSame(host, grant.revokeLifecycle());
        assertFalse(grant.allows(host, 1, true));
        assertFalse(grant.grant(host, 2, old));
        assertTrue(grant.grant(host, 2, grant.epoch()));
    }
    @Test public void biometricRejectionRevokesDespiteRemainingPrivateVerification() {
        ManualCaptureSession<Object> grant = new ManualCaptureSession<>(); Object host = new Object();
        SessionIdentity identity = new SessionIdentity(grant::revokeIdentity);
        assertTrue(identity.onBiometricSuccess(100, 0));
        assertTrue(grant.grant(host, identity.generation(), grant.epoch()));
        identity.onBiometricRejected(101);
        assertTrue(identity.privateAccess(true, 101));
        assertFalse(grant.allows(host, identity.generation(), true));
        assertFalse(identity.onBiometricSuccess(102, 0));
    }
    @Test public void voiceGuestExpiryAndRestoreNeverKeepCaptureGrant() {
        ManualCaptureSession<Object> grant = new ManualCaptureSession<>(); Object host = new Object();
        SessionIdentity identity = new SessionIdentity(grant::revokeIdentity);
        identity.onBiometricSuccess(100); grant.grant(host, identity.generation(), grant.epoch());
        identity.onVoiceSession(101); assertFalse(grant.allows(host, identity.generation(), true));
        identity.onBiometricSuccess(200); grant.grant(host, identity.generation(), grant.epoch());
        identity.onNotCreator(); assertFalse(grant.allows(host, identity.generation(), true));
        identity.onBiometricSuccess(300); grant.grant(host, identity.generation(), grant.epoch());
        identity.expire(300 + SessionIdentity.VERIFICATION_TTL); assertFalse(grant.allows(host, identity.generation(), true));
        identity.onBiometricSuccess(400); grant.grant(host, identity.generation(), grant.epoch());
        identity.restore(401, 402); assertTrue(identity.privateAccess(true, 402));
        assertFalse(grant.allows(host, identity.generation(), true));
    }
    @Test public void everyWindowGuardFailsClosed() {
        assertTrue(ManualCaptureSession.allowsMainWindow(true,true,true,true,true,true));
        assertFalse(ManualCaptureSession.allowsMainWindow(false,true,true,true,true,true));
        assertFalse(ManualCaptureSession.allowsMainWindow(true,false,true,true,true,true));
        assertFalse(ManualCaptureSession.allowsMainWindow(true,true,false,true,true,true));
        assertFalse(ManualCaptureSession.allowsMainWindow(true,true,true,false,true,true));
        assertFalse(ManualCaptureSession.allowsMainWindow(true,true,true,true,false,true));
        assertFalse(ManualCaptureSession.allowsMainWindow(true,true,true,true,true,false));
    }
}
