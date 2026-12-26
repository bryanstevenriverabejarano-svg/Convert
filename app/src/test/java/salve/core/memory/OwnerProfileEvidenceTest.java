package salve.core.memory;

import org.junit.Test;
import salve.core.identity.PeopleGraph;
import salve.core.identity.SessionIdentity;
import salve.core.mind.Interlocutor;
import salve.data.db.RecuerdoEntity;
import java.util.Collections;
import static org.junit.Assert.*;

public class OwnerProfileEvidenceTest {
    private static RecuerdoEntity row(int id, String text, String tags) {
        RecuerdoEntity row = new RecuerdoEntity();
        row.id = id; row.frase = text; row.etiquetas = tags;
        return row;
    }
    private static final String VERIFIED_NAME =
            "[\"profile:name\",\"hecho_usuario\",\"autor_propietario_verificado\"]";

    @Test public void legacyLunaRemainsCandidateAndGraphFallsBackToConfiguredCreator() {
        RecuerdoEntity legacy = row(10, "Me llamo Luna", "[\"hecho_usuario\",\"profile:name\"]");
        Interlocutor.Known identity = OwnerProfileEvidence.interlocutor(legacy, null);
        assertNull(identity.name);
        assertNull(identity.nameSource);
        PeopleGraph graph = PeopleGraph.build(identity.name, Collections.emptyList());
        assertEquals("Bryan", graph.creator().name);
        assertEquals(PeopleGraph.CREATOR_ID, graph.creator().id);
        assertEquals("Me llamo Luna", legacy.frase);
        assertTrue(MemoryProvenance.isPersonalCandidate(legacy));
        // A subsequent introduction of a different person cannot establish the owner
        // merely because the legacy profile was invalid.
        SessionIdentity session = new SessionIdentity();
        session.onBiometricSuccess(1000);
        session.onDeclaredName("Luna", graph.creator().name, graph.familyPairs(), 1001);
        assertEquals(SessionIdentity.State.GUEST, session.state());
    }

    @Test public void onlyDirectVerifiedNameCanSupplyGraphCreatorAndSource() {
        RecuerdoEntity name = row(12, "Mi nombre completo es Bryan Steven Rivera Bejarano", VERIFIED_NAME);
        Interlocutor.Known identity = OwnerProfileEvidence.interlocutor(name, null);
        assertEquals("Bryan Steven Rivera Bejarano", identity.name);
        assertEquals("recuerdos:12", identity.nameSource);
        assertEquals(identity.name, PeopleGraph.build(identity.name, Collections.emptyList()).creator().name);
        RecuerdoEntity corrected = row(13, "Corrijo mi nombre: me llamo Bryan Steven", VERIFIED_NAME);
        assertEquals("Bryan Steven", OwnerProfileEvidence.interlocutor(corrected, null).name);
    }

    @Test public void fictionalQuotedAndContradictoryAuthorityCannotBecomeCreator() {
        for (String phrase : new String[] {
                "Imagina un personaje ficticio llamado Luna que dice Soy Luna",
                "Me llamo Luna en la historia", "«Me llamo Luna»", "Supongamos que me llamo Luna",
                "Me llamo Luna hipotéticamente"}) {
            assertNull(phrase, OwnerProfileEvidence.interlocutor(row(1, phrase, VERIFIED_NAME), null).name);
        }
        assertNull(OwnerProfileEvidence.interlocutor(row(2, "Me llamo Luna",
                "[\"profile:name\",\"user_message\",\"autor_propietario_verificado\"]"), null).name);
        assertNull(OwnerProfileEvidence.interlocutor(row(3, "Me llamo Luna",
                "[\"profile:name\",\"hecho_usuario\",\"autor_propietario_verificado\",\"ficcion\"]"), null).name);
    }

    @Test public void legacyFamilyCannotBecomeGraphEdgeButVerifiedDirectFactCan() {
        RecuerdoEntity legacy = row(20, "Mi hermana se llama Ana.", "[\"profile:family_hermana_ana\",\"hecho_usuario\"]");
        assertFalse(OwnerProfileEvidence.trustedFamily(legacy));
        RecuerdoEntity verified = row(21, "Mi hermana se llama Ana.",
                "[\"profile:family_hermana_ana\",\"hecho_usuario\",\"autor_propietario_verificado\"]");
        assertTrue(OwnerProfileEvidence.trustedFamily(verified));
    }
}
