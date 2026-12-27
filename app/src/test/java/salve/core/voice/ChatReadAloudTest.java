package salve.core.voice;

import org.junit.Test;
import static org.junit.Assert.*;

public class ChatReadAloudTest {
    @Test public void typedChatCanBeMutedAndRestoredWithoutChangingVoiceInput() {
        ChatReadAloud policy = new ChatReadAloud();
        assertTrue(policy.allows(false));
        policy.setEnabled(false);
        assertFalse(policy.allows(false));
        assertTrue(policy.allows(true)); // live session
        policy.withInput(true, () -> assertTrue(policy.allows(false))); // explicit dictated turn
        assertFalse(policy.allows(false)); // next typed turn does not inherit speech
        policy.setEnabled(true);
        assertTrue(policy.allows(false));
    }

    @Test public void mutedReplyPublishesWithoutReachingSynthesis() {
        ChatReadAloud policy = new ChatReadAloud();
        policy.setEnabled(false);
        int[] published = {0}, synthesized = {0};
        if (!policy.publishWithoutSpeechIfMuted(false, () -> published[0]++)) synthesized[0]++;
        assertEquals(1, published[0]);
        assertEquals(0, synthesized[0]);
        policy.setEnabled(true);
        assertFalse(policy.publishWithoutSpeechIfMuted(false, () -> published[0]++));
        assertEquals(1, published[0]); // normal path delivers once later
    }

    @Test public void nestedAndFailedDispatchNeverLeaksVoiceAuthorization() {
        ChatReadAloud policy = new ChatReadAloud();
        policy.setEnabled(false);
        try {
            policy.withInput(true, () -> {
                policy.withInput(false, () -> assertFalse(policy.allows(false)));
                assertTrue(policy.allows(false));
                throw new IllegalStateException("synthetic");
            });
            fail();
        } catch (IllegalStateException expected) { }
        assertFalse(policy.allows(false));
    }
}
