package salve.core.mind;

import org.junit.Test;
import java.util.HashSet;
import java.util.Set;
import static org.junit.Assert.*;
import static salve.core.mind.DeductionOracle.Relation.*;

public class DeductionOracleTest {
    private static DeductionOracle.Statement s(int from, int to, DeductionOracle.Relation rel) {
        return new DeductionOracle.Statement(from, to, rel);
    }

    @Test public void doesNotInferAnIntersectionFromUnrelatedExistence() {
        assertEquals(3, DeductionOracle.classify(new DeductionOracle.Statement[]{
                s(0, 1, ALL), s(1, 2, SOME)}, s(0, 2, SOME)));
    }

    @Test public void universalsDoNotAssumeExistence() {
        assertEquals(3, DeductionOracle.classify(new DeductionOracle.Statement[]{
                s(0, 1, ALL), s(1, 2, ALL)}, s(0, 2, SOME)));
        assertEquals(1, DeductionOracle.classify(new DeductionOracle.Statement[]{
                s(0, 1, ALL), s(1, 2, ALL)}, s(0, 2, ALL)));
    }

    @Test public void refutationAndInconsistencyAreDifferent() {
        assertEquals(2, DeductionOracle.classify(new DeductionOracle.Statement[]{
                s(0, 1, SOME), s(1, 2, NONE)}, s(0, 2, ALL)));
        assertEquals(0, DeductionOracle.classify(new DeductionOracle.Statement[]{
                s(0, 1, SOME), s(0, 1, NONE)}, s(0, 2, ALL)));
    }

    @Test public void generatedCasesAreReproducibleDiverseAndBalanced() {
        Set<String> seen = new HashSet<>();
        int[] counts = new int[4];
        for (int n = 0; n < 90; n++) {
            DeductionOracle.Case c = DeductionOracle.generate(n);
            assertEquals(1 + n % 3, c.expected);
            assertEquals(c.question, DeductionOracle.generate(n).question);
            assertEquals(c.expected, DeductionOracle.generate(n).expected);
            assertTrue(seen.add(c.question));
            assertTrue(c.question.length() < 850);
            counts[c.expected]++;
        }
        assertArrayEquals(new int[]{0, 30, 30, 30}, counts);
    }
}
