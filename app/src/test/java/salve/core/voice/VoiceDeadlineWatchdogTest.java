package salve.core.voice;

import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

/** Exercises the production timer adapter, not only the pure loop. No Android/audio/model. */
public class VoiceDeadlineWatchdogTest {
    private static final class FakeQueue implements VoiceDeadlineWatchdog.Queue {
        Runnable pending;
        long delay;
        @Override public void remove(Runnable task) { if (pending==task) pending=null; }
        @Override public void postDelayed(Runnable task,long ms) {
            assertNull("only one timer",pending); assertTrue(ms>0); pending=task; delay=ms;
        }
        void fire() { Runnable task=pending; assertNotNull(task); pending=null; task.run(); }
    }
    private static final class Harness {
        long now=1000;
        int early;
        final VoiceConversationLoop loop=new VoiceConversationLoop(true);
        final FakeQueue queue=new FakeQueue();
        final List<VoiceConversationLoop.Step> actions=new ArrayList<>();
        final VoiceDeadlineWatchdog timer=new VoiceDeadlineWatchdog(loop,queue,()->now,this::apply,()->early++);
        void apply(VoiceConversationLoop.Step step) {
            if(step.action==VoiceConversationLoop.Action.NONE) return;
            actions.add(step); timer.arm();
        }
        long start() { apply(loop.start(now)); return loop.token(); }
        long finishTts() {
            long token=start(); now+=20; apply(loop.recognized(token,"La llave es azul.",now));
            now+=50000; apply(loop.replied(token,true,now)); now+=100; apply(loop.speechStarted(token,now));
            now+=1500; apply(loop.speechFinished(token,true,now));
            assertEquals(VoiceConversationLoop.State.COOLDOWN,loop.state());
            assertEquals(VoiceConversationLoop.ECHO_GUARD_MS,queue.delay);
            return token;
        }
    }
    @Test public void earlyHandlerCallbackAfterTtsMustNotStrandCooldown() {
        Harness h=new Harness(); long first=h.finishTts(); long due=h.loop.nextDeadlineMillis(); int before=h.actions.size();
        h.now=due-1; h.queue.fire();
        assertEquals(1,h.early); assertEquals(before,h.actions.size());
        assertEquals(VoiceConversationLoop.State.COOLDOWN,h.loop.state()); assertEquals(1,h.queue.delay);
        // Reproduces old adapter's NONE path, which returned without any following timer.
        h.queue.fire(); assertEquals(2,h.early); assertNotNull(h.queue.pending);
        h.now=due; h.queue.fire();
        assertEquals(VoiceConversationLoop.State.LISTENING,h.loop.state());
        assertEquals(VoiceConversationLoop.Action.LISTEN,h.actions.get(before).action);
        assertEquals(first+1,h.loop.token()); assertFalse(h.loop.owns(first));
        assertEquals(VoiceConversationLoop.CAPTURE_TIMEOUT_MS,h.queue.delay);
        // The next actual user turn and TTS can rearm too, without a duplicate listener.
        h.now+=100; h.apply(h.loop.recognized(h.loop.token(),"Otra pregunta.",h.now));
        h.now+=200; h.apply(h.loop.replied(h.loop.token(),true,h.now));
        h.now+=200; h.apply(h.loop.speechFinished(h.loop.token(),true,h.now));
        h.now=h.loop.nextDeadlineMillis(); h.queue.fire(); assertEquals(first+2,h.loop.token());
    }
    @Test public void ordinaryDeadlineAndFragmentCooldownRearm() {
        Harness h=new Harness(); long token=h.start(); h.now+=100;
        h.apply(h.loop.recognized(token,"Quiero que me digas el",h.now));
        assertEquals(VoiceConversationLoop.State.COOLDOWN,h.loop.state());
        h.now=h.loop.nextDeadlineMillis()-1; h.queue.fire(); assertNotNull(h.queue.pending);
        h.now++; h.queue.fire(); assertEquals(VoiceConversationLoop.State.LISTENING,h.loop.state());
        assertTrue(h.loop.hasHeldSpeech()); assertEquals(token+1,h.loop.token());
    }
    @Test public void stopOrDismissDuringEchoGuardNeverReopensMic() {
        Harness h=new Harness(); h.finishTts(); Runnable stale=h.queue.pending;
        h.apply(h.loop.stop(VoiceConversationLoop.StopReason.LIFECYCLE)); h.timer.cancel();
        h.now+=20000; stale.run(); assertNull(h.queue.pending);
        assertEquals(VoiceConversationLoop.State.STOPPED,h.loop.state());
        assertEquals(VoiceConversationLoop.Action.STOP,h.actions.get(h.actions.size()-1).action);
    }
    @Test public void expiredSessionBeatsCooldownAndHasNoFurtherTimer() {
        Harness h=new Harness(); h.finishTts(); h.now+=VoiceConversationLoop.HANDS_FREE_SESSION_LIMIT_MS;
        h.queue.fire(); assertEquals(VoiceConversationLoop.StopReason.SESSION_LIMIT,h.loop.stopReason());
        assertNull(h.queue.pending);
    }
    @Test public void noTransitionOnCanceledTimerEvenIfLoopStillActive() {
        Harness h=new Harness(); h.finishTts(); Runnable stale=h.queue.pending; int before=h.actions.size();
        h.timer.cancel(); h.now+=10000; stale.run(); assertEquals(before,h.actions.size());
        assertNull(h.queue.pending);
    }
}