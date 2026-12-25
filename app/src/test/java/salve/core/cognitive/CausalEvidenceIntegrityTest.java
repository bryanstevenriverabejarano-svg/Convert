package salve.core.cognitive;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

/** Denial of corrupt/duplicate evidence; synthetic concepts only. */
public class CausalEvidenceIntegrityTest {
    @Test public void invalidStrengthNeverEntersGraph() {
        ReasoningEngine engine = new ReasoningEngine();
        for (float value : new float[]{Float.NaN, Float.POSITIVE_INFINITY, -0.5f, 1.5f})
            assertThrows(IllegalArgumentException.class, () ->
                    engine.registerCausalLink("a","b",value,ReasoningEngine.LinkType.LOGICAL));
        assertEquals(0, engine.getTotalLinks());
    }

    @Test public void repeatedPremiseCannotInflateConfidence() {
        ReasoningEngine engine = new ReasoningEngine();
        engine.registerCausalLink("a","b",0.8f,ReasoningEngine.LinkType.LOGICAL);
        assertEquals(0.8f,engine.generateHypothesis(Arrays.asList("a"," A ","a")).confidence,0.0001f);
    }

    @Test public void invalidRestoredGraphDoesNotReplaceValidData() {
        ReasoningEngine engine = new ReasoningEngine();
        engine.registerCausalLink("a","b",0.7f,ReasoningEngine.LinkType.LOGICAL);
        Map<String,List<ReasoningEngine.CausalLink>> broken=new HashMap<>();
        ReasoningEngine.CausalLink invalid = new ReasoningEngine.CausalLink();
        invalid.effect="d"; invalid.strength=Float.NaN; invalid.type=ReasoningEngine.LinkType.LOGICAL; invalid.observationCount=1;
        broken.put("c",Collections.singletonList(invalid));
        assertThrows(IllegalArgumentException.class, () -> engine.setAllCausalLinks(broken));
        assertNotNull(engine.link("a","b"));
        assertNull(engine.link("c","d"));
    }

    @Test public void exportedMetadataCannotMutateGraph() {
        ReasoningEngine engine = new ReasoningEngine();
        engine.registerCausalLink("a","b",0.7f,ReasoningEngine.LinkType.LOGICAL);
        engine.getAllCausalLinks().get("a").get(0).strength=Float.NaN;
        assertEquals(0.7f,engine.link("a","b").strength,0.0001f);
    }

    @Test public void corruptedLinkCannotBecomePredictionOrExplanation() {
        ReasoningEngine engine = new ReasoningEngine();
        engine.registerCausalLink("a","b",0.7f,ReasoningEngine.LinkType.LOGICAL);
        engine.link("a","b").strength=Float.NaN;
        assertTrue(engine.predict("a",1).isEmpty());
        assertTrue(engine.explain("b",1).isEmpty());
    }

    @Test public void corruptLinkCannotBeReportedAsKnown() {
        ReasoningEngine engine = new ReasoningEngine();
        engine.registerCausalLink("a","b",0.7f,ReasoningEngine.LinkType.LOGICAL);
        engine.link("a","b").strength=Float.NaN;
        assertNull(engine.link("a","b"));
        assertFalse(engine.hasCausalKnowledge("a"));
    }

    @Test public void saturatedObservationCounterCannotWrap() {
        ReasoningEngine engine = new ReasoningEngine();
        engine.registerCausalLink("a","b",0.7f,ReasoningEngine.LinkType.LOGICAL);
        engine.link("a","b").observationCount=Integer.MAX_VALUE;
        engine.registerCausalLink("a","b",0.7f,ReasoningEngine.LinkType.LOGICAL);
        assertEquals(Integer.MAX_VALUE,engine.link("a","b").observationCount);
    }
}
