package salve.core.mind;

import org.junit.Test;
import salve.data.db.RecuerdoEntity;
import static org.junit.Assert.*;

public class DreamEpisodeProvenanceTest {
    private static RecuerdoEntity row(String tags) {
        RecuerdoEntity r = new RecuerdoEntity();
        r.id = 7; r.timestamp = 1234; r.frase = "Bryan prefiere té."; r.etiquetas = tags;
        return r;
    }
    private static final String VERIFIED = "[\"hecho_usuario\",\"autor_propietario_verificado\"]";

    @Test public void actualRoomSourceKeepsCitationTextButSeparatesAuthorTrust() {
        RecuerdoEntity r = row(VERIFIED);
        Episode e = Episode.fromStoredMemory(r);
        assertEquals(Episode.AuthorProvenance.VERIFIED_OWNER,e.authorProvenance());
        assertEquals("recuerdos:7",e.id);
        assertEquals(1234,e.at);
        assertEquals("[declaracion_usuario] Bryan prefiere té.", e.text);
        assertEquals(BeliefEvidence.Match.SUPPORT,BeliefEvidence.classify("Bryan prefiere té.",e));
        assertEquals(VERIFIED,r.etiquetas);
    }

    @Test public void identicalUnverifiedGuestOrFictionCannotBecomeOwnerFact() {
        String[] cases = {"[\"hecho_usuario\",\"autor_desconocido\"]",
            "[\"hecho_usuario\",\"autor_invitado\"]",
            "[\"hecho_usuario\",\"autor_propietario_verificado\",\"ficcion\"]",
            "[\"user_message\"]"};
        for(String tags:cases) {
            Episode e=Episode.fromStoredMemory(row(tags));
            assertEquals(tags.contains("ficcion") ? Episode.AuthorProvenance.OTHER : Episode.AuthorProvenance.UNVERIFIED_USER,e.authorProvenance());
            assertEquals("[declaracion_usuario] Bryan prefiere té.",e.text);
            assertEquals(BeliefEvidence.Match.UNCERTAIN,BeliefEvidence.classify("Bryan prefiere té.",e));
        }
    }

    @Test public void archivedFictionKeepsOriginalCitationAndNeverBecomesFact() {
        RecuerdoEntity r=row("[\"cuento\",\"mi_cuento\"]");
        assertTrue(salve.core.memory.MemoryProvenance.isFictionArtifact(r));
        Episode e=Episode.fromStoredMemory(r);
        assertEquals(Episode.AuthorProvenance.OTHER,e.authorProvenance());
        assertEquals("[registro_sin_autoria_confirmada] Bryan prefiere té.",e.text);
        assertEquals(BeliefEvidence.Match.UNCERTAIN,BeliefEvidence.classify("Bryan prefiere té.",e));
        assertEquals("[\"cuento\",\"mi_cuento\"]",r.etiquetas);
        r.etiquetas="[\"cuento\"]";
        assertFalse(salve.core.memory.MemoryProvenance.isFictionArtifact(r));
    }

    @Test public void unverifiedNegationCannotOverridePreviouslyVerifiedBelief() {
        RecuerdoEntity r=row("[\"hecho_usuario\",\"autor_desconocido\"]");
        r.frase="Bryan no prefiere té.";
        assertEquals(BeliefEvidence.Match.UNCERTAIN,BeliefEvidence.classify("Bryan prefiere té.",Episode.fromStoredMemory(r)));
        r.etiquetas=VERIFIED;
        assertEquals(BeliefEvidence.Match.AGAINST,BeliefEvidence.classify("Bryan prefiere té.",Episode.fromStoredMemory(r)));
    }

    @Test public void summariesAndExternalResearchRemainOtherAndConfigurationStillSkipped() {
        Episode summary=Episode.fromStoredMemory(row("[\"sintesis_agente\"]"));
        assertEquals(Episode.AuthorProvenance.OTHER,summary.authorProvenance());
        assertEquals(BeliefEvidence.Match.UNCERTAIN,BeliefEvidence.classify("Bryan prefiere té.",summary));
        assertNull(Episode.fromStoredMemory(row("[\"manifiesto\"]")));
    }
}
