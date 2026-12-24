package salve.core;

import org.junit.Test;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import salve.core.memory.MemoryProvenance;
import salve.data.db.RecuerdoEntity;
import static org.junit.Assert.*;

public class Audit06BMemoryTest {
    @Test public void metadataSelectsNewestAndNeverReintroducesAbsentSource() {
        List<MemoryGraphProjection.Source> live = new ArrayList<>();
        for (int i = 1; i <= 200; i++) live.add(new MemoryGraphProjection.Source(i, i, "original"));
        Collections.reverse(live);
        live.remove(0); // deletion in canonical Room projection
        List<MemoryGraphProjection.Source> result = MemoryGraphProjection.newest(live, 40);
        assertEquals(40, result.size());
        assertEquals(199, result.get(0).id);
        assertEquals(160, result.get(39).id);
        assertFalse(result.stream().anyMatch(source -> source.id == 200));
    }

    @Test public void timestampTiesAreDeterministic() {
        List<MemoryGraphProjection.Source> live = Arrays.asList(
            new MemoryGraphProjection.Source(1, 200, "original"), new MemoryGraphProjection.Source(9, 200, "original"));
        assertEquals(9, MemoryGraphProjection.newest(live, 1).get(0).id);
    }

    @Test public void contradictionIsNotGroupedAsSameClaim() {
        MemoriaSemantica policy = new MemoriaSemantica();
        assertTrue(policy.agruparEnClusters(Arrays.asList("Siento amor", "No siento amor")).isEmpty());
        assertTrue(policy.agruparEnClusters(Arrays.asList("Siento amor", "Jamás siento amor")).isEmpty());
        assertFalse(policy.agruparEnClusters(Arrays.asList("Siento amor", "Siento gratitud")).isEmpty());
        assertFalse(policy.sintetizarCluster(Arrays.asList("Marcador privado 424242", "otro")).contains("424242"));
    }

    @Test public void legacyDerivedMemoryIsNotPersonalEvidence() {
        RecuerdoEntity row = new RecuerdoEntity();
        row.etiquetas = "[\"consolidacion_semantica\",\"hecho_usuario\"]";
        assertEquals("sintesis_agente", MemoryProvenance.kind(row));
        assertFalse(MemoryProvenance.isPersonalCandidate(row));
    }

    @Test public void exactTextRoundTripAndLegacyConflictIsNotSilentlyGuessed() {
        String original = "Árbol 🧪 \n Con  ESPACIOS";
        assertEquals(original, CodificadorBinario.decodeExact(CodificadorBinario.encodeExact(original)));
        Map<String, String> legacy = new HashMap<>();
        legacy.put("dos", "0002");
        legacy.put("uno", "0001");
        assertEquals("uno dos", CodificadorBinario.decodeLegacy("0001-0002-", legacy));
        legacy.put("otro", "0001");
        assertEquals("[código ambiguo] dos", CodificadorBinario.decodeLegacy("0001-0002-", legacy));
    }

    @Test public void diaryEncryptionAuthenticatesRecordAndPreservesText() throws Exception {
        KeyGenerator g = KeyGenerator.getInstance("AES");
        g.init(256);
        SecretKey key = g.generateKey();
        String original = "Árbol \n Nota  424242";
        String ciphertext = DiaryCipher.seal(key, 0, original);
        assertFalse(ciphertext.contains(original));
        assertEquals(original, DiaryCipher.open(key, 0, ciphertext));
        assertThrows(Exception.class, () -> DiaryCipher.open(key, 1, ciphertext));
        assertThrows(Exception.class, () -> DiaryCipher.open(g.generateKey(), 0, ciphertext));
        assertNotEquals(ciphertext, DiaryCipher.seal(key, 0, original));
    }

    @Test public void defensiveSnapshotsCannotBeChangedByAliases() {
        List<String> tags = new ArrayList<>(Arrays.asList("original"));
        RecuerdoTemporal r = new RecuerdoTemporal("texto", "neutro", 1, tags);
        tags.clear();
        assertEquals(Arrays.asList("original"), r.getEtiquetas());
        assertThrows(UnsupportedOperationException.class, () -> r.getEtiquetas().clear());
        Map<String,String> params = new HashMap<>();
        params.put("id", "original");
        PlanStep step = new PlanStep(ActionType.CLICK_BY_ID, params);
        params.put("id","changed");
        assertEquals("original", step.params.get("id"));
        assertThrows(UnsupportedOperationException.class, () -> step.params.clear());
    }
}
