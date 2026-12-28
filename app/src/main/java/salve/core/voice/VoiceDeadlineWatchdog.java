package salve.core.voice;

import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** Single main-thread timer for an active voice loop. An early timer is not a transition:
 * rearm it, rather than losing all future deadlines. The clock and queue are injectable. */
public final class VoiceDeadlineWatchdog implements Runnable {
    public interface Queue {
        void remove(Runnable task);
        void postDelayed(Runnable task, long delayMillis);
    }

    private final VoiceConversationLoop loop;
    private final Queue queue;
    private final LongSupplier now;
    private final Consumer<VoiceConversationLoop.Step> apply;
    private final Runnable early;
    private boolean armed;

    public VoiceDeadlineWatchdog(VoiceConversationLoop loop, Queue queue, LongSupplier now,
                                 Consumer<VoiceConversationLoop.Step> apply, Runnable early) {
        this.loop=loop; this.queue=queue; this.now=now; this.apply=apply; this.early=early;
    }

    /** Call on each real state transition; at most one pending deadline. */
    public void arm() {
        cancel();
        if (!loop.isActive()) return;
        armed=true;
        queue.postDelayed(this, Math.max(1L,loop.nextDeadlineMillis()-now.getAsLong()));
    }

    public void cancel() {
        armed=false;
        queue.remove(this);
    }

    @Override public void run() {
        if (!armed || !loop.isActive()) return;
        armed=false;
        VoiceConversationLoop.Step step=loop.tick(now.getAsLong());
        if (step.action == VoiceConversationLoop.Action.NONE) {
            // Handler uptime and elapsed-realtime can differ/round at a deadline.
            // No state transition means the same deadline still needs a timer.
            early.run();
            arm();
        } else {
            apply.accept(step); // the adapter arms the new deadline, or cancels on STOP
        }
    }
}