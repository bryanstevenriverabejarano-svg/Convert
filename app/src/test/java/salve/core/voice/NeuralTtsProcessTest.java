package salve.core.voice;

import org.junit.Test;
import static org.junit.Assert.*;

public class NeuralTtsProcessTest {
    @Test public void onlyExactMainProcessMayRestoreOrStartUserRuntimes() {
        assertTrue(NeuralTtsProcess.isMain("com.salve.app", "com.salve.app"));
        assertTrue(NeuralTtsProcess.isMain("com.salve.debug", "com.salve.debug"));
        assertFalse(NeuralTtsProcess.isMain("com.salve.app", "com.salve.app:neural_tts"));
        assertFalse(NeuralTtsProcess.isMain("com.salve.app", "com.salve.app:other"));
        assertFalse(NeuralTtsProcess.isMain("com.salve.app", "com.salve.app.other"));
    }

    @Test public void unknownProcessCannotTriggerMainSideEffects() {
        assertFalse(NeuralTtsProcess.isMain("com.salve.app", null));
        assertFalse(NeuralTtsProcess.isMain("com.salve.app", ""));
        assertFalse(NeuralTtsProcess.isMain(null, null));
        assertFalse(NeuralTtsProcess.isMain("", ""));
    }
}
