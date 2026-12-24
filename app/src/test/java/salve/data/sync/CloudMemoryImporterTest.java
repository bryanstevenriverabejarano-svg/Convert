package salve.data.sync;

import com.google.gson.JsonObject;
import java.lang.reflect.Proxy;
import java.util.*;
import org.junit.Test;
import salve.core.memory.ConversationMemoryGrounding;
import salve.data.db.*;
import static org.junit.Assert.*;

public class CloudMemoryImporterTest {
    @Test public void restoredOldHistoryIsAvailableToConversationGrounding() {
        Store store = new Store();
        store.importer.ingest(event("user_message", "Te conocí en Madrid", 1000), 9000);
        store.importer.ingest(event("user_message", "Mi nombre es Bryan", 2000), 10000);
        store.importer.ingest(event("user_message", "Esta es la conversación actual", 8000), 11000);
        ConversationMemoryGrounding memory = new ConversationMemoryGrounding(store.memories, null, null);
        assertTrue(memory.retrieve("¿Cuál es tu primer recuerdo conmigo?").getDirectAnswer().contains("Madrid"));
        assertTrue(memory.retrieve("¿Quién soy yo?").getContext().contains("Bryan"));
        assertTrue(memory.retrieve("¿Quién soy yo?").getContext().contains("pcloud_restaurado"));
    }

    @Test public void replayAndLocalDuplicateDoNotCreateExtraMemories() {
        Store store = new Store();
        String payload = event("memory", "Un recuerdo íntegro", 1234);
        assertTrue(store.importer.ingest(payload, 9000));
        assertFalse(store.importer.ingest(payload, 9000));
        assertEquals(1, store.rows.size());
        assertEquals(1234, store.rows.get(0).timestamp);
    }

    @Test public void exactTextAndTimeDoNotCollapseDistinctProvenance() {
        Store store=new Store();
        String a="{\"type\":\"memory\",\"content\":\"Texto sintético\",\"time_ms\":1234,\"tags\":[\"fuente_a\"]}";
        String b="{\"type\":\"memory\",\"content\":\"Texto sintético\",\"time_ms\":1234,\"tags\":[\"fuente_b\"]}";
        assertTrue(store.importer.ingest(a,1234));assertTrue(store.importer.ingest(b,1234));
        assertFalse(store.importer.ingest(a,1234));assertEquals(2,store.rows.size());
    }

    @Test public void typedLegacyProvenanceCannotBeDeletedByNearbyCanonicalText() {
        Store store=new Store();
        assertTrue(store.importer.ingest("{\"type\":\"memoria_manual\",\"content\":\"Texto sintético\",\"time_ms\":1234,\"tags\":[\"fuente_a\"]}",1234));
        assertTrue(store.importer.ingest("{\"type\":\"memory\",\"content\":\"Texto sintético\",\"time_ms\":1234,\"tags\":[\"fuente_b\"]}",1234));
        assertEquals(2,store.rows.size());
    }

    @Test public void legacyCleanupDoesNotRemoveDistantOrUnrelatedRows() {
        Store store=new Store();
        assertTrue(store.importer.ingest(event("memoria_manual", "Dato sintético", 1001),1001));
        assertTrue(store.importer.ingest(event("memoria_manual", "Dato sintético", 10000),10000));
        assertTrue(store.importer.ingest(event("memoria_manual", "Otro", 1000),1000));
        String full="{\"type\":\"memory\",\"content\":\"Dato sintético\",\"time_ms\":1000,\"tags\":[\"hecho_usuario\"]}";
        assertTrue(store.importer.ingest(full,1000));
        assertEquals(3,store.rows.size());
        assertTrue(store.rows.stream().anyMatch(r->r.timestamp==10000 && r.frase.equals("Dato sintético")));
        assertTrue(store.rows.stream().anyMatch(r->r.frase.equals("Otro")));
        assertFalse(store.rows.stream().anyMatch(r->r.timestamp==1001));
    }

    @Test public void fullProfileSerializationKeepsValueTagsAndDate() {
        Store store = new Store();
        RecuerdoEntity saved = new RecuerdoEntity();
        saved.frase = "Mi nombre es Bryan"; saved.etiquetas = "[\"hecho_usuario\",\"profile:name\"]";
        saved.timestamp = 3000; saved.emocion = "neutral"; saved.intensidad = 7;
        store.importer.ingest(CloudMemoryImporter.serialize(saved), 9999);
        assertEquals(saved.frase, store.profile("profile:name").frase);
        assertEquals(3000, store.profile("profile:name").timestamp);
    }

    @Test public void olderProfileCannotReplaceNewerOrResurrectDeletedValue() {
        Store store = new Store();
        store.importer.ingest(event("user_message", "Me llamo Bryan", 3000), 3000);
        store.importer.ingest(event("user_message", "Me llamo NombreViejo", 1000), 1000);
        assertTrue(store.profile("profile:name").frase.contains("Bryan"));
        assertTrue(store.importer.ingest("{\"type\":\"profile_delete\",\"category\":\"name\",\"time_ms\":4000}", 4000));
        assertFalse(store.importer.ingest(event("user_message", "Me llamo Bryan", 3000), 3000));
        assertFalse(store.importer.ingest(event("user_message", "Me llamo Bryan", 4000), 4000));
        assertNull(store.profile("profile:name"));
        assertTrue(store.importer.ingest(event("user_message", "Me llamo Bryan de nuevo", 5000), 5000));
        assertTrue(store.profile("profile:name").frase.contains("de nuevo"));
    }

    @Test public void deletionRevokesOnlyExactLocalProfileSourcesAfterImport() {
        Store store = new Store();
        store.importer.ingest(event("user_message", "Me llamo Bryan", 1000), 1000);
        RecuerdoEntity personal = store.profile("profile:name");
        assertNotNull(personal);
        final int id = personal.id;
        String tombstone = "{\"type\":\"profile_delete\",\"category\":\"name\",\"time_ms\":2000}";
        assertEquals(Collections.singletonList(id),
                CloudMemoryImporter.profileDeletionIds(tombstone, store.memories));
        assertTrue(store.importer.ingest(tombstone, 2000));
        assertTrue(CloudMemoryImporter.profileDeletionIds(tombstone, store.memories).isEmpty());
        assertTrue(CloudMemoryImporter.profileDeletionIds(
                "{\"type\":\"memory\",\"category\":\"name\"}", store.memories).isEmpty());
        assertTrue(CloudMemoryImporter.profileDeletionIds(
                "{\"type\":\"profile_delete\",\"category\":\"../../x\"}", store.memories).isEmpty());
    }

    @Test public void oldCategoryOnlyLogAndAssistantTextCannotInventUserIdentity() {
        Store store = new Store();
        assertFalse(store.importer.ingest(event("memoria_perfil", "name", 1000), 1000));
        assertFalse(store.importer.ingest(event("assistant_message", "Me llamo Inventado", 1000), 1000));
        assertNull(store.profile("profile:name"));
    }

    @Test public void legacyDuplicateCannotTurnConfigurationIntoASharedMemory() {
        Store store = new Store();
        store.importer.ingest(event("memoria_manual", "Manifiesto instalado", 1001), 1001);
        String full = "{\"type\":\"memory\",\"content\":\"Manifiesto instalado\",\"time_ms\":1000,\"tags\":[\"manifiesto\"]}";
        store.importer.ingest(full, 1000);
        assertEquals(1, store.rows.size());
        assertTrue(store.rows.get(0).etiquetas.contains("manifiesto"));
        assertFalse(store.importer.ingest(event("memoria_manual", "Manifiesto instalado", 1001), 1001));
    }

    @Test public void legacyPreferenceDeletionCannotBeReclassifiedIntoNewProfile() {
        Store store = new Store();
        store.importer.ingest("{\"type\":\"profile_delete\",\"category\":\"preference_no\",\"time_ms\":2000}", 2000);
        assertFalse(store.importer.ingest(event("user_message", "Prefiero no salir", 1000), 1000));
        assertNull(store.profile("profile:preference_salir"));
        assertTrue(store.importer.ingest(event("user_message", "Prefiero no salir", 3000), 3000));
    }

    @Test public void typedLegacyProfileIsValidatedAndTombstoneStillWins() {
        Store store = new Store();
        String old = "{\"type\":\"profile\",\"category\":\"name\",\"content\":\"Me llamo Ana\",\"time_ms\":1000}";
        assertTrue(store.importer.ingest(old, 1000));
        assertEquals("Me llamo Ana", store.profile("profile:name").frase);
        assertTrue(store.importer.ingest("{\"type\":\"profile_delete\",\"category\":\"name\",\"time_ms\":2000}", 2000));
        assertFalse(store.importer.ingest(old, 1000));
        assertTrue(store.rows.isEmpty());
        String mismatch = "{\"type\":\"profile\",\"category\":\"name\",\"content\":\"Vivo en Lima\",\"time_ms\":3000}";
        assertFalse(store.importer.ingest(mismatch, 3000));
        assertTrue(store.rows.isEmpty());
    }

    @Test public void synthesizedTaggedProfileDoesNotInventIdentity() {
        Store store = new Store();
        store.importer.ingest("{\"type\":\"memory\",\"content\":\"Me llamo Inventado\",\"time_ms\":1000,\"tags\":[\"sintesis_agente\",\"profile:name\",\"hecho_usuario\"]}", 1000);
        assertNull(store.profile("profile:name"));
        assertEquals(1, store.rows.size());
        assertFalse(store.rows.get(0).etiquetas.contains("profile:name"));
    }

    @Test public void localJournalRepairDoesNotClaimARemoteDownload() {
        Store store = new Store();
        store.importer.ingest(event("memory", "Un dato local", 1000), 1000, false);
        assertFalse(store.rows.get(0).etiquetas.contains("pcloud"));
        assertTrue(store.rows.get(0).etiquetas.contains("diario_local"));
    }

    @Test public void partialRestoreDoesNotClaimThatLocalRowIsFirstEverMemory() {
        Store store = new Store();
        store.importer.ingest(event("user_message", "Registro actual", 5000), 5000);
        ConversationMemoryGrounding.Result result = new ConversationMemoryGrounding(store.memories, null, null)
                .retrieve("primer recuerdo conmigo").withCloudStatus("pCloud pendiente", false);
        assertEquals(ConversationMemoryGrounding.Status.PARTIAL, result.getStatus());
        assertTrue(result.getDirectAnswer().contains("disponibles ahora"));
        assertTrue(result.getDirectAnswer().contains("pCloud pendiente"));
    }

    @Test public void malformedJournalEntryCannotDeleteAnExistingLegacyRecord() {
        Store store = new Store();
        store.importer.ingest(event("memoria_manual", "Recuerdo intacto", 1001), 1001);
        String bad = "{\"type\":\"memory\",\"content\":\"Recuerdo intacto\",\"time_ms\":1000,\"tags\":{}}";
        try { store.importer.ingest(bad, 1000); fail("Invalid tags accepted"); }
        catch (IllegalArgumentException expected) { }
        assertEquals(1, store.rows.size());
        assertEquals("Recuerdo intacto", store.rows.get(0).frase);
        try { store.importer.ingest("[]", 1000); fail("Invalid root accepted"); }
        catch (IllegalArgumentException expected) { }
        try { store.importer.ingest("{\"type\":\"memory\",\"time_ms\":{}}", 1000); fail("Invalid date accepted"); }
        catch (IllegalArgumentException expected) { }
    }

    @Test(expected = IllegalArgumentException.class)
    public void invalidDateDoesNotBecomeTheEarliestMemory() {
        new Store().importer.ingest(event("memory", "Sin fecha", -1), 2000);
    }

    @Test public void initialBatchRestoresADeletionBeforeAnOlderProfileCanAppear() {
        Store restored = new Store(); // No local history, as on a replacement phone.
        Map<String, String> archive = new LinkedHashMap<>();
        String old = "/Salve/events/1000-1.json";
        String live = "/Salve/events/2000-2.json";
        String deleted = "/Salve/events/3000-3.json";
        archive.put(old, event("user_message", "Me llamo NombreFicticio", 1000));
        archive.put(live, event("user_message", "Construimos un telescopio", 2000));
        archive.put(deleted, "{\"type\":\"profile_delete\",\"category\":\"name\",\"time_ms\":3000}");
        List<String> paths = new ArrayList<>(archive.keySet());
        paths.add("/Salve/events/no-es-un-evento.jpg");
        CloudMemoryImporter.orderRestorePaths(paths);
        assertEquals(3, paths.size());

        // Only one file fits in the first batch. No obsolete profile may be published.
        String first = paths.get(0);
        assertTrue(restored.importer.ingest(archive.get(first), CloudMemoryImporter.timestampFromEventPath(first)));
        assertNull(restored.profile("profile:name"));
        assertTrue(restored.states.get("profile:name").deleted);

        // A reconnect delivers the remaining batch, plus repeat deliveries of old events.
        for (String path : paths.subList(1, paths.size()))
            restored.importer.ingest(archive.get(path), CloudMemoryImporter.timestampFromEventPath(path));
        for (String path : paths)
            assertFalse(restored.importer.ingest(archive.get(path), CloudMemoryImporter.timestampFromEventPath(path)));
        assertNull(restored.profile("profile:name"));
        assertEquals(1, restored.rows.size());
        assertEquals(2000L, restored.rows.get(0).timestamp);

        ConversationMemoryGrounding memory = new ConversationMemoryGrounding(restored.memories, null, null);
        assertTrue(memory.retrieve("¿Cuál es tu primer recuerdo conmigo?").getDirectAnswer().contains("telescopio"));
        assertFalse(memory.retrieve("¿Cuál es tu primer recuerdo conmigo?").getContext().contains("NombreFicticio"));
    }

    private static String event(String type, String text, long time) {
        JsonObject event = new JsonObject(); event.addProperty("type", type);
        event.addProperty("content", text); event.addProperty("time_ms", time);
        return event.toString();
    }

    private static final class Store {
        final List<RecuerdoEntity> rows = new ArrayList<>();
        final Map<String, MemorySyncStateEntity> revisions = new HashMap<>();
        int nextId = 1;
        RecuerdoEntity profile(String tag) {
            return rows.stream().filter(r -> r.etiquetas.contains("\"" + tag + "\""))
                    .max(Comparator.comparingLong(r -> r.timestamp)).orElse(null);
        }
        final RecuerdoDao memories = (RecuerdoDao) Proxy.newProxyInstance(getClass().getClassLoader(), new Class[]{RecuerdoDao.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "insertRecuerdo": {
                            RecuerdoEntity row = (RecuerdoEntity) args[0]; row.id = nextId++; rows.add(row); return null;
                        }
                        case "exactCandidates": case "nearCandidates":
                            long timestamp=(Long)args[0], after=(Long)args[2];
                            boolean near=method.getName().equals("nearCandidates");
                            List<RecuerdoEntity> found=new ArrayList<>();
                            for(RecuerdoEntity row:rows)if(row.id>after && row.frase.equals(args[1])
                                    && (near?Math.abs(row.timestamp-timestamp)<=5000:row.timestamp==timestamp))found.add(row);
                            found.sort(Comparator.comparingInt(r->r.id));
                            return found.subList(0,Math.min(128,found.size()));
                        case "eliminarId":
                            int oldSize=rows.size();
                            rows.removeIf(r->r.id==(Integer)args[0]);
                            return oldSize-rows.size();
                        case "countExact": return (int) rows.stream().filter(r -> r.timestamp == (Long) args[0] && r.frase.equals(args[1])).count();
                        case "canonicalNear": return (int) rows.stream().filter(r -> Math.abs(r.timestamp - (Long) args[0]) <= 5000 && r.frase.equals(args[1])
                                && !r.etiquetas.contains("memoria_manual") && !r.etiquetas.contains("memoria_auto")).count();
                        case "deleteLegacyCopies": {
                            int before = rows.size(); rows.removeIf(r -> Math.abs(r.timestamp - (Long) args[0]) <= 5000 && r.frase.equals(args[1])
                                    && (r.etiquetas.contains("memoria_manual") || r.etiquetas.contains("memoria_auto")));
                            return before - rows.size();
                        }
                        case "idsPorEtiqueta": {
                            String tag = "\"" + args[0] + "\"";
                            java.util.List<Integer> ids = new java.util.ArrayList<>();
                            for (RecuerdoEntity row : rows) if (row.etiquetas.contains(tag)) ids.add(row.id);
                            return ids;
                        }
                        case "ultimoPorEtiqueta": return profile((String) args[0]);
                        case "eliminarPorEtiqueta": {
                            int before = rows.size(); rows.removeIf(r -> r.etiquetas.contains("\"" + args[0] + "\"")); return before - rows.size();
                        }
                        case "reemplazarPorEtiqueta": {
                            rows.removeIf(r -> r.etiquetas.contains("\"" + args[0] + "\""));
                            RecuerdoEntity row = (RecuerdoEntity) args[1]; row.id = nextId++; rows.add(row); return null;
                        }
                        case "primerRecuerdo": case "primerRecuerdoCompartido":
                            return rows.stream().min(Comparator.comparingLong(r -> r.timestamp)).orElse(null);
                        default: throw new AssertionError(method.getName());
                    }
                });
        final MemorySyncStateDao states = (MemorySyncStateDao) Proxy.newProxyInstance(getClass().getClassLoader(), new Class[]{MemorySyncStateDao.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("get")) return revisions.get(args[0]);
                    if (method.getName().equals("put")) { MemorySyncStateEntity state = (MemorySyncStateEntity) args[0]; revisions.put(state.key, state); return null; }
                    throw new AssertionError(method.getName());
                });
        final CloudMemoryImporter importer = new CloudMemoryImporter(memories, states);
    }

    @Test public void excessiveTagsCannotDiscardProvenanceOrCreatePrivateProfile() {
        Store store = new Store();
        JsonObject event = new JsonObject();
        event.addProperty("type", "memory");
        event.addProperty("content", "Me llamo Sintético");
        event.addProperty("time_ms", 1000);
        com.google.gson.JsonArray tags = new com.google.gson.JsonArray();
        tags.add("hecho_usuario");
        for (int i = 0; i < 49; i++) tags.add("fixture_" + i);
        tags.add("sintesis_agente");
        event.add("tags", tags);
        assertThrows(IllegalArgumentException.class, () -> store.importer.ingest(event.toString(), 1000));
        assertNull(store.profile("profile:name"));
        assertTrue(store.rows.isEmpty());
    }

    @Test public void invalidTagLengthAndNonStringContentAreRejectedBeforeMutation() {
        Store store = new Store();
        String oversized = "{\"type\":\"memory\",\"content\":\"Dato sintético\",\"time_ms\":1000,\"tags\":[\""
                + "x".repeat(121) + "\"]}";
        assertThrows(IllegalArgumentException.class, () -> store.importer.ingest(oversized, 1000));
        assertThrows(IllegalArgumentException.class, () -> store.importer.ingest(
                "{\"type\":\"memory\",\"content\":true,\"time_ms\":1000}", 1000));
        assertTrue(store.rows.isEmpty());
    }
}
