package salve.core.research;

import org.junit.Test;
import static org.junit.Assert.*;

public class ResearchPromptBudgetTest {
    @Test public void extendedOrExtremeBudgetIsCapped() {
        assertEquals(10500, ResearchPromptBudget.cap(12000));
        assertEquals(10500, ResearchPromptBudget.cap(Integer.MAX_VALUE));
        assertTrue(ResearchPromptBudget.usable(12000));
    }

    @Test public void ordinaryAndCompactBudgetsArePreserved() {
        assertEquals(7000, ResearchPromptBudget.cap(7000));
        assertEquals(3000, ResearchPromptBudget.cap(3000));
        assertEquals(2000, ResearchPromptBudget.cap(2000));
        assertTrue(ResearchPromptBudget.usable(2000));
    }

    @Test public void insufficientBudgetIsNeverInflated() {
        assertEquals(1999, ResearchPromptBudget.cap(1999));
        assertEquals(0, ResearchPromptBudget.cap(-1));
        assertFalse(ResearchPromptBudget.usable(1999));
        assertFalse(ResearchPromptBudget.usable(0));
    }
}
