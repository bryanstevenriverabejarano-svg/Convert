package salve.core.mind;

import org.junit.Test;
import static org.junit.Assert.*;
import static salve.core.mind.CategoricalDeduction.*;

public class CategoricalDeductionTest {
    private static Receipt receipt(String request) {
        Form f = parse(request);
        assertNotNull(request, f);
        Receipt r = verify(request,f.premise1,f.premise2,f.query);
        assertNotNull(r);
        return r;
    }

    @Test public void actualAndNewUnderdeterminedCasesHaveBothWitnesses() {
        Receipt r = receipt("Todos los robles son arboles y algunos arboles tienen flores. Se deduce necesariamente que algunos robles tienen flores? Una frase con el motivo.");
        assertEquals(Outcome.UNDETERMINED,r.outcome);
        assertTrue(r.trueWitness != 0 && r.falseWitness != 0);
        assertEquals("tener:flores",r.terms.get(2));
        Receipt newCase = receipt("Todos los pilotos son viajeros y algunos viajeros son músicos. Se deduce necesariamente que algunos pilotos son músicos?");
        assertEquals(Outcome.UNDETERMINED,newCase.outcome);
        for (Receipt x : new Receipt[]{r,newCase}) {
            // Validate witness membership directly: A subset B, some B and C; query = some A and C.
            assertTrue((x.trueWitness & 0x22)==0 && (x.falseWitness & 0x22)==0);
            assertTrue((x.trueWitness & 0xC0)!=0 && (x.falseWitness & 0xC0)!=0);
            assertTrue((x.trueWitness & 0xA0)!=0 && (x.falseWitness & 0xA0)==0);
        }
    }

    @Test public void universalExistentialNegativesAndInconsistencyRemainDistinct() {
        Receipt yes = receipt("Todos los alfa son beta; todos los beta son gamma. Se deduce necesariamente que todos los alfa son gamma?");
        assertEquals(Outcome.ENTAILED,yes.outcome);
        assertTrue(yes.trueWitness!=0 && yes.falseWitness==0);
        Receipt no = receipt("Algunos alfa son beta y ninguno de los beta es gamma. Se deduce necesariamente que todos los alfa son gamma?");
        assertEquals(Outcome.REFUTED,no.outcome);
        assertTrue(no.trueWitness==0 && no.falseWitness!=0);
        Receipt negative = receipt("Algunos alfa son beta y ninguno de los beta es gamma. Se deduce necesariamente que algunos alfa no son gamma?");
        assertEquals(Outcome.ENTAILED,negative.outcome);
        Receipt inconsistent = receipt("Algunos alfa son beta y ninguno de los alfa es beta. Se deduce necesariamente que todos los alfa son gamma?");
        assertEquals(Outcome.INCONSISTENT,inconsistent.outcome);
        assertEquals(0,inconsistent.trueWitness|inconsistent.falseWitness);
        Receipt notExistential = receipt("Todos los alfa son beta; todos los beta son gamma. Se deduce necesariamente que algunos alfa son gamma?");
        assertEquals(Outcome.UNDETERMINED,notExistential.outcome);
    }

    @Test public void ambiguousScopesAndUnrequestedWorldAssertionsAreNotFormalized() {
        for (String request : new String[]{
                "Todos los alfa no son beta y algunos beta son gamma. Se deduce necesariamente que algunos alfa son gamma?",
                "Todos los alfa son beta y ninguno de los beta no es gamma. Se deduce necesariamente que algunos alfa son gamma?",
                "Todos los alfa son beta y algunos beta son gamma. Se deduce necesariamente que algunos ellos son gamma?",
                "Todos los papa son papá y algunos papá son gamma. Se deduce necesariamente que algunos papa son gamma?",
                "Todos los alfa son beta y algunos beta son gamma. Se deduce necesariamente que algunos alfa son delta?",
                "Todos los alfa son beta y algunos beta son gamma. Se deduce necesariamente que algunos alfa son gamma? Busca en internet.",
                "Todos los robles son árboles y algunos árboles tienen flores.",
                "Todos los alfa son beta y algunos beta son gamma. Se deduce necesariamente que algunos alfa son gamma o delta?"})
            assertNull(request,parse(request));
    }

    @Test public void modelCannotAlterLiteralTermsOrQuantifiers() {
        String q="Todos los alfa son beta y algunos beta son gamma. Se deduce necesariamente que algunos alfa son gamma?";
        Form f=parse(q);
        assertNotNull(f);
        assertNull(verify(q,new Clause("alfa","beta",Quantifier.SOME),f.premise2,f.query));
        assertNull(verify(q,f.premise1,new Clause("beta","delta",Quantifier.SOME),f.query));
        assertNull(verify(q,f.premise1,f.premise2,new Clause("alfa","gamma",Quantifier.ALL)));
        assertNull(verify(q,f.premise1,f.premise2,null));
    }
}
