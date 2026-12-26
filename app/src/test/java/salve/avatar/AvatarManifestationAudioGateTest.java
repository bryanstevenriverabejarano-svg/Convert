package salve.avatar;
import org.junit.Test;
import static org.junit.Assert.*;
public class AvatarManifestationAudioGateTest {
    @Test public void waitingDoesNotConsumePlayAndEarlyDecodedSoundPlaysOnce() {
        AvatarManifestationAudioGate gate = new AvatarManifestationAudioGate();
        assertFalse(gate.claim(false, 0, true));
        assertFalse(gate.claim(true, 0, false));
        assertTrue(gate.claim(true, .03f, true));
        assertFalse(gate.claim(true, .04f, true));
    }
    @Test public void lateLoadDoesNotPlayOutOfSync() {
        AvatarManifestationAudioGate gate = new AvatarManifestationAudioGate();
        assertFalse(gate.claim(true, .08f, false));
        assertFalse(gate.claim(true, .9f, true));
    }
    @Test public void cancelAndInvalidTimelineNeverPlay() {
        AvatarManifestationAudioGate gate = new AvatarManifestationAudioGate();
        gate.cancel();
        assertFalse(gate.claim(true, 0, true));
        gate = new AvatarManifestationAudioGate();
        assertFalse(gate.claim(true, Float.NaN, true));
        assertFalse(gate.claim(true, 0, true));
    }
}
