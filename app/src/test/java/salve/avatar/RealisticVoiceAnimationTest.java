package salve.avatar;

import org.junit.Test;
import static org.junit.Assert.*;

public class RealisticVoiceAnimationTest {
    private static void base(AvatarMotion m) {
        RealisticSpriteAnimation.Frame f = RealisticSpriteAnimation.select(new AvatarState(), m.snapshot(), 0, 0, false);
        assertEquals("base", f.sheet);
        assertEquals(0, f.index);
    }

    @Test public void ordinaryListeningKeepsAnimatedBaseAndClosedMouth() {
        AvatarMotion m = new AvatarMotion(); m.activate(1); m.listening(1, true); m.advance(.1f);
        assertTrue(m.snapshot().listening); assertEquals(0, m.snapshot().mouthOpen, 0);
        base(m);
        m.listening(1, false); base(m);
    }

    @Test public void ordinaryThinkingAndSpeakingUseLivingBase() {
        AvatarMotion m = new AvatarMotion(); m.activate(1); m.beginTurn(1, 2, "Explícame algo");
        assertTrue(m.snapshot().thinking); base(m);
        m.response(1, 2, AvatarMotionProtocol.parse("Una idea [[salve_motion:EXPLAIN:WARM]]"));
        m.speechPending(1, 2, "test"); m.speechStart(1, "test"); m.advance(.1f);
        assertTrue(m.snapshot().speaking); base(m);
        assertTrue(m.snapshot().mouthOpen > 0);
    }

    @Test public void explicitWaveAndWalkingStillKeepTheirOwnFrames() {
        AvatarMotion m = new AvatarMotion(); m.activate(1); m.beginTurn(1, 2, "Hola");
        m.response(1, 2, AvatarMotionProtocol.parse("Hola [[salve_motion:WAVE:WARM]]"));
        m.speechPending(1, 2, "wave"); m.speechStart(1, "wave"); m.advance(.1f);
        AvatarState a = new AvatarState();
        assertEquals("wave", RealisticSpriteAnimation.select(a, m.snapshot(), 0, 0, false).sheet);
        a.walkTo(.8f); assertEquals("walk", RealisticSpriteAnimation.select(a, m.snapshot(), 0, 0, false).sheet);
    }
}
