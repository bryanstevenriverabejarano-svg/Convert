package salve.data.tasks;

import org.junit.Test;
import static org.junit.Assert.*;
import salve.core.tasks.ResearchReceipt;

public class ConversationResearchEvidenceTest {
    private ResearchReceipt receipt() {
        ResearchReceipt r=new ResearchReceipt();r.status="PARTIAL";r.answer="Resultado sintético";
        r.sources.add(new ResearchReceipt.Source("https://example.org/topic","Extracción sintética"));r.providers.add("Adaptador de prueba");return r;
    }
    @Test public void metadataPrivacyUsesExactDecodedTags(){
        assertFalse(salve.data.db.StoredMemoryTags.sharedCandidate("[\"investigacion_pu\\u0062lica\"]"));
        assertTrue(salve.data.db.StoredMemoryTags.sharedCandidate("[\"not_investigacion_publica\"]"));
        assertFalse(salve.data.db.StoredMemoryTags.sharedCandidate("[malformed]"));
        assertFalse(salve.data.db.StoredMemoryTags.sharedCandidate("[\"manifiesto\"]"));
    }
    @Test public void receiptTagBindsQuestionAndSourceAndKeepsSnapshotImmutable(){
        ResearchReceipt r=receipt();
        ConversationResearchEvidence first=ConversationResearchEvidence.snapshot("Pregunta",r);
        assertEquals(first.tag,ConversationResearchEvidence.snapshot("Pregunta",receipt()).tag);
        r.sources.get(0).excerpt="Distinta extracción";
        assertNotEquals(first.tag,ConversationResearchEvidence.snapshot("Pregunta",r).tag);
        assertNotEquals(first.tag,ConversationResearchEvidence.snapshot("Otra pregunta",receipt()).tag);
        assertEquals("Extracción sintética",ConversationResearchEvidence.read(first.metadata,first.tag).sources.get(0).excerpt);
        assertThrows(IllegalArgumentException.class,()->ConversationResearchEvidence.read(first.metadata+" ",first.tag));
        assertThrows(IllegalArgumentException.class,()->ConversationResearchEvidence.read(first.metadata,"research-receipt:incorrecto"));
    }
}
