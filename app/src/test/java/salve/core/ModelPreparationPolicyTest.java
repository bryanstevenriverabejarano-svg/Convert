package salve.core;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.*;

public class ModelPreparationPolicyTest {
    private static final String E2B = "/models/e2b.gguf", E4B = "/models/e4b.gguf";
    private static final ModelPreparationPolicy.Artifact LOADED =
            new ModelPreparationPolicy.Artifact(E2B, 123, 456);

    private boolean reuse(String requested, String selected, String active, String verified,
                          boolean text, boolean ready, boolean local, boolean activating, boolean cancelled,
                          String vision, boolean wantsVision, ModelPreparationPolicy.Artifact current) {
        return ModelPreparationPolicy.canReuse(requested, selected, active, verified, text, ready, local,
                activating, cancelled, vision, wantsVision, LOADED, current);
    }

    @Test public void onlyIdenticalLiveTargetIsDeduplicated() {
        String tag = ModelPreparationPolicy.tag("E2B");
        assertTrue(ModelPreparationPolicy.pendingFor("E2B", Arrays.asList("worker", tag), false));
        assertFalse(ModelPreparationPolicy.pendingFor("E4B", Arrays.asList("worker", tag), false));
        assertFalse(ModelPreparationPolicy.pendingFor("E2B", Collections.singleton(tag), true));
        assertFalse(ModelPreparationPolicy.pendingFor("E2B", Collections.singleton("worker"), false));
    }

    @Test public void reusesOnlyTheExactPreviouslyVerifiedArtifactAndRoute() {
        assertTrue(reuse(E2B,E2B,E2B,E2B,true,true,true,false,false,null,false,LOADED));
        assertFalse(reuse(E4B,E2B,E2B,E2B,true,true,true,false,false,null,false,LOADED));
        assertFalse(reuse(E2B,E4B,E2B,E2B,true,true,true,false,false,null,false,LOADED));
        assertFalse(reuse(E2B,E2B,E4B,E2B,true,true,true,false,false,null,false,LOADED));
        assertFalse(reuse(E2B,E2B,E2B,E4B,true,true,true,false,false,null,false,LOADED));
        assertFalse(reuse(E2B,E2B,E2B,E2B,false,true,true,false,false,null,false,LOADED));
        assertFalse(reuse(E2B,E2B,E2B,E2B,true,false,true,false,false,null,false,LOADED));
        assertFalse(reuse(E2B,E2B,E2B,E2B,true,true,false,false,false,null,false,LOADED));
        assertFalse(reuse(E2B,E2B,E2B,E2B,true,true,true,true,false,null,false,LOADED));
        assertFalse(reuse(E2B,E2B,E2B,E2B,true,true,true,false,true,null,false,LOADED));
    }

    @Test public void changedFileOrVisionSelectionNeverCountsAsReuse() {
        assertFalse(reuse(E2B,E2B,E2B,E2B,true,true,true,false,false,null,false,null));
        assertFalse(reuse(E2B,E2B,E2B,E2B,true,true,true,false,false,null,false,
                new ModelPreparationPolicy.Artifact(E2B, 124, 456)));
        assertFalse(reuse(E2B,E2B,E2B,E2B,true,true,true,false,false,null,false,
                new ModelPreparationPolicy.Artifact(E2B, 123, 457)));
        assertFalse(reuse(E2B,E2B,E2B,E2B,true,true,true,false,false,E2B,false,LOADED));
        assertFalse(reuse(E2B,E2B,E2B,E2B,true,true,true,false,false,null,true,LOADED));
    }

    @Test public void foregroundRetryIsSpecificAndBounded() {
        Exception denial = new IllegalStateException("startForegroundService() not allowed: service");
        assertTrue(ModelPreparationPolicy.retryForegroundDenial(denial, 0));
        assertTrue(ModelPreparationPolicy.retryForegroundDenial(new RuntimeException("wrapped", denial), 1));
        assertFalse(ModelPreparationPolicy.retryForegroundDenial(denial, 2));
        assertFalse(ModelPreparationPolicy.retryForegroundDenial(new java.io.IOException("download failed"), 0));
        assertFalse(ModelPreparationPolicy.retryForegroundDenial(new SecurityException("permission denied"), 0));
    }
}
