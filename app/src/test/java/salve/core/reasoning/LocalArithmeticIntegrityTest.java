package salve.core.reasoning;

import org.junit.Test;
import static org.junit.Assert.*;

/** Bounded arithmetic correctness and honest presentation; no model or external tool. */
public class LocalArithmeticIntegrityTest {
    @Test public void zeroLeadingDotIsDecimalNotThousands() {
        ExactCalculator.Result r = ExactCalculator.evaluate("0.125*8");
        assertNotNull(r);
        assertEquals("1", r.spanish());
        assertFalse(r.approximate);
    }

    @Test public void exactCancellationDoesNotRoundAwayTheDifference() {
        ExactCalculator.Result r = ExactCalculator.evaluate("10000000000000001+1-10000000000000001");
        assertNotNull(r);
        assertEquals("1", r.spanish());
        assertFalse(r.approximate);
    }

    @Test public void dotGroupingWithNonzeroThousandsStillWorks() {
        assertEquals("4680", ExactCalculator.evaluate("2.340*2").spanish());
        assertEquals("1", ExactCalculator.evaluate("0,125*8").spanish());
        assertEquals("Resultado exacto: 0,125*8 = 1.", MathGrounding.ensureResult("0.125*8", "Es 1000."));
    }

    @Test public void boundedArithmeticKeepsExistingScaleLimits() {
        assertNull(ExactCalculator.evaluate("(10^400)^400"));
        assertTrue(ExactCalculator.evaluate("1/3").approximate);
    }
}
