package salve.sketch;
import org.junit.Test;
import static org.junit.Assert.*;
public class ReferenceCoverageTest {
    @Test public void partOfAnObjectIsNotTheWhole() {
        assertFalse(ReferenceCoverage.parse("VEO: techo visto desde el porche y jardin\nFALTA: fachada exterior y casa completa\nCOBERTURA: PARCIAL").usable());
        assertFalse(ReferenceCoverage.parse("VEO: techo, jardin\nFALTA: la fachada\nCOBERTURA: COMPLETA").usable());
    }
    @Test public void fullObservedSubjectCanBeUsed() {
        assertTrue(ReferenceCoverage.parse("VEO: casa completa, porche, tejado\nFALTA: NADA\nCOBERTURA: COMPLETA").usable());
        assertTrue(ReferenceCoverage.parse("VEO: manillar, sillin y dos ruedas de una bicicleta\nFALTA: ninguna\nCOBERTURA: COMPLETA").usable());
    }
    @Test public void absentOrAmbiguousEvidenceCannotPass() {
        assertFalse(ReferenceCoverage.parse(null).usable());
        assertFalse(ReferenceCoverage.parse("COBERTURA: COMPLETA").usable());
        assertFalse(ReferenceCoverage.parse("VEO: bicicleta\nFALTA: NADA\nCOBERTURA: COMPLETA\nCOBERTURA: NO").usable());
        assertFalse(ReferenceCoverage.parse("VEO: algunas formas\nFALTA: incierto\nCOBERTURA: INCIERTA").usable());
        assertFalse(ReferenceCoverage.parse("VEO: un edificio\nFALTA: \nCOBERTURA: COMPLETA").usable());
    }
}
