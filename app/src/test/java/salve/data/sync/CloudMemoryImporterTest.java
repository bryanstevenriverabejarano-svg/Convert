package salve.data.sync;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import salve.core.memory.EpisodeOrigin;
import java.lang.reflect.Proxy;
import java.util.*;
import org.junit.Test;
import salve.core.memory.ConversationMemoryGrounding;
import salve.data.db.*;
import static org.junit.Assert.*;

public class CloudMemoryImporterTest {
    @Test public void explicitNoteRoundTripPreservesCommandOriginNotBiography() {
        Store store = new Store();
        RecuerdoEntity row = new RecuerdoEntity();
        EpisodeOrigin origin = EpisodeOrigin.dispatch(false);
        row.frase = "Nouclau: «El Cobre del Silencio». Ivo y su llave.";
        row.etiquetas = new com.google.gson.Gson().toJson(salve.core.memory.ExplicitMemorySave.tags(origin));
        row.timestamp = 3000; row.emocion = "neutral"; row.intensidad = 7;
        String serialized = CloudMemoryImporter.serialize(row);
        assertTrue(store.importer.ingest(serialized, 9999));
        assertFalse(store.importer.ingest(serialized, 9999));
        assertEquals(1, store.rows.size());
        RecuerdoEntity restored = store.rows.get(0);
        assertEquals(row.frase, restored.frase);
        assertEquals(row.timestamp, restored.timestamp);
        assertTrue(restored.etiquetas.contains(origin.idTag()));
        assertEquals("nota_guardada_explicita", salve.core.memory.MemoryProvenance.kind(restored));
        assertFalse(salve.core.memory.MemoryProvenance.isVerifiedOwnerDeclaration(restored));
        assertNull(store.profile("profile:name"));
        assertEquals("pcloud_restaurado", salve.core.memory.MemoryProvenance.storage(restored));
    }

    @Test public void restoredOldHistoryIsAvailableToNewConversationAndModel() {
        Store store = new Store();
        store.importer.ingest(event("user_message", "Te conocí en Madrid", 1000), 9000);
        store.importer.ingest(event("user_message", "Mi nombre es Bryan", 2000), 10000);
        assertNull(store.profile("profile:name"));
        store.importer.ingest(verifiedProfile("Mi nombre es Bryan", 2001), 10000);
        store.importer.ingest(event("user_message", "Esta es la conversación actual", 8000), 11000);
        for (int model = 0; model < 3; model++) {
            ConversationMemoryGrounding memory = new ConversationMemoryGrounding(store.memories, null, null);
            assertTrue(memory.retrieve("¿Cuál es tu primer recuerdo conmigo?").getDirectAnswer().contains("Madrid"));
            assertTrue(memory.retrieve("¿Quién soy yo?").getContext().contains("Bryan"));
            assertTrue(memory.retrieve("¿Quién soy yo?").getContext().contains("pcloud_restaurado"));
        }
    }

    @Test public void replayAndLocalDuplicateDoNotCreateExtraMemories() {
        Store store = new Store();
        String payload = event("memory", "Un recuerdo íntegro", 1234);
        assertTrue(store.importer.ingest(payload, 9000));
        assertFalse(store.importer.ingest(payload, 9000));
        assertEquals(1, store.rows.size());
        assertEquals(1234, store.rows.get(0).timestamp);
    }

    @Test public void fullProfileSerializationKeepsValueTagsAndDate() {
        Store store = new Store();
        RecuerdoEntity saved = new RecuerdoEntity();
        saved.frase = "Mi nombre es Bryan"; saved.etiquetas = "[\"hecho_usuario\",\"profile:name\",\"autor_propietario_verificado\"]";
        saved.timestamp = 3000; saved.emocion = "neutral"; saved.intensidad = 7;
        store.importer.ingest(CloudMemoryImporter.serialize(saved), 9999);
        assertEquals(saved.frase, store.profile("profile:name").frase);
        assertEquals(3000, store.profile("profile:name").timestamp);
    }

    @Test public void olderProfileCannotReplaceNewerOrResurrectDeletedValue() {
        Store store = new Store();
        store.importer.ingest(verifiedProfile("Me llamo Bryan", 3000), 3000);
        store.importer.ingest(verifiedProfile("Me llamo NombreViejo", 1000), 1000);
        assertTrue(store.profile("profile:name").frase.contains("Bryan"));
        assertTrue(store.importer.ingest("{\"type\":\"profile_delete\",\"category\":\"name\",\"time_ms\":4000}", 4000));
        assertFalse(store.importer.ingest(verifiedProfile("Me llamo Bryan", 3000), 3000));
        assertFalse(store.importer.ingest(verifiedProfile("Me llamo Bryan", 4000), 4000));
        assertNull(store.profile("profile:name"));
        assertTrue(store.importer.ingest(verifiedProfile("Me llamo Bryan Steven", 5000), 5000));
        assertTrue(store.profile("profile:name").frase.contains("Steven"));
    }

    @Test public void deletionRevokesOnlyExactLocalProfileSourcesAfterImport() {
        Store store = new Store();
        store.importer.ingest(verifiedProfile("Me llamo Bryan", 1000), 1000);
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
        archive.put(old, verifiedProfile("Me llamo NombreFicticio", 1000));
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

    @Test public void rawGuestAndFictionCannotReplaceVerifiedProfileEvenWithSpoofedTags() {
        Store store = new Store();
        assertTrue(store.importer.ingest(verifiedProfile("Me llamo Bryan", 1000), 1000));
        JsonObject guest = new JsonObject();
        guest.addProperty("type", "user_message");
        guest.addProperty("content", "Me llamo Ana");
        guest.addProperty("time_ms", 2000);
        guest.addProperty("category", "name");
        guest.addProperty("tags", "[\"hecho_usuario\",\"profile:name\",\"autor_propietario_verificado\"]");
        assertTrue(store.importer.ingest(guest.toString(), 2000));
        assertTrue(store.importer.ingest(event("voice_message", "Me llamo Lucía en la historia", 3000), 3000));
        assertEquals("Me llamo Bryan", store.profile("profile:name").frase);
        assertEquals(3, store.rows.size());
        for (RecuerdoEntity row : store.rows) if (row.timestamp > 1000) {
            assertFalse(row.etiquetas.contains("autor_propietario_verificado"));
            assertFalse(row.etiquetas.contains("\"profile:name\""));
            assertTrue(row.etiquetas.contains("autor_desconocido"));
        }
    }

    @Test public void legacyProfileAndSynthesisRemainHistoricalNotAuthoritative() {
        Store store = new Store();
        assertTrue(store.importer.ingest(verifiedProfile("Me llamo Bryan", 1000), 1000));
        assertTrue(store.importer.ingest("{\"type\":\"memory\",\"content\":\"Me llamo Ana\",\"time_ms\":2000,"
                + "\"tags\":[\"hecho_usuario\",\"profile:name\"]}", 2000));
        assertTrue(store.importer.ingest("{\"type\":\"memory\",\"content\":\"Me llamo Inventada\",\"time_ms\":3000,"
                + "\"tags\":[\"hecho_usuario\",\"profile:name\",\"autor_propietario_verificado\",\"consolidacion_semantica\"]}", 3000));
        assertEquals("Me llamo Bryan", store.profile("profile:name").frase);
        for (RecuerdoEntity row : store.rows) if (row.timestamp > 1000) {
            assertTrue(row.etiquetas.contains("perfil_historico:name"));
            assertFalse(row.etiquetas.contains("autor_propietario_verificado"));
        }
    }

    @Test public void tombstoneRevokesOlderCanonicalArchivesButNotNewerTranscript() {
        Store store = new Store();
        String old = "{\"type\":\"profile\",\"category\":\"name\",\"content\":\"Me llamo Ana\",\"time_ms\":1000}";
        String newer = "{\"type\":\"profile\",\"category\":\"name\",\"content\":\"Me llamo Lucía\",\"time_ms\":3000}";
        assertTrue(store.importer.ingest(old, 1000));
        assertTrue(store.importer.ingest(newer, 3000));
        String tombstone = "{\"type\":\"profile_delete\",\"category\":\"name\",\"time_ms\":2000}";
        assertEquals(1, CloudMemoryImporter.profileDeletionIds(tombstone, store.memories).size());
        assertTrue(store.importer.ingest(tombstone, 2000));
        assertFalse(store.importer.ingest(old, 1000));
        assertEquals(1, store.rows.size());
        assertEquals("Me llamo Lucía", store.rows.get(0).frase);
        assertNull(store.profile("profile:name"));
    }

    @Test public void fictionalOrQuotedVerifiedEnvelopeCannotReplaceRealName() {
        Store store = new Store();
        assertTrue(store.importer.ingest(verifiedProfile("Me llamo Bryan", 1000), 1000));
        assertTrue(store.importer.ingest(verifiedProfile("Imagina un personaje ficticio llamado Luna que dice Soy Luna", 2000), 2000));
        assertTrue(store.importer.ingest(verifiedProfile("«Me llamo Luna»", 3000), 3000));
        assertTrue(store.importer.ingest(verifiedProfile("Me llamo Luna en la historia", 4000), 4000));
        assertEquals("Me llamo Bryan", store.profile("profile:name").frase);
        for (RecuerdoEntity row : store.rows) if (row.timestamp > 1000) {
            assertTrue(row.etiquetas.contains("perfil_historico:name"));
            assertFalse(row.etiquetas.contains("autor_propietario_verificado"));
        }
        assertTrue(store.importer.ingest(verifiedProfile("Corrijo mi nombre: me llamo Bryan Steven", 5000), 5000));
        assertEquals("Corrijo mi nombre: me llamo Bryan Steven", store.profile("profile:name").frase);
    }

    @Test public void explicitVoiceAndWrittenProvenanceSurviveRestoreWithoutAuthenticatingRawSpeaker() {
        Store store = new Store();
        EpisodeOrigin voice = EpisodeOrigin.dispatch(true);
        JsonObject raw = new JsonObject();
        raw.addProperty("type", "voice_message");
        raw.addProperty("content", "Me llamo Invitada");
        raw.addProperty("time_ms", 1000);
        raw.addProperty("episode_id", voice.id());
        raw.addProperty("origin_modality", voice.modality());
        raw.addProperty("tags", "[\"autor_propietario_verificado\",\"hecho_usuario\",\"profile:name\"]");
        assertTrue(store.importer.ingest(raw.toString(), 1000));
        assertNull(store.profile("profile:name"));
        RecuerdoEntity rawRow = store.rows.get(0);
        assertFalse(rawRow.etiquetas.contains("autor_propietario_verificado"));
        JsonObject serializedRaw = JsonParser.parseString(CloudMemoryImporter.serialize(rawRow)).getAsJsonObject();
        EpisodeOrigin restoredVoice = EpisodeOrigin.fromMemoryEvent(serializedRaw);
        assertNotNull(restoredVoice);
        assertEquals(voice.id(), restoredVoice.id());
        assertEquals(EpisodeOrigin.VOICE_TRANSCRIPT, restoredVoice.modality());
        assertFalse(restoredVoice.isCanonicalMemory());

        EpisodeOrigin written = EpisodeOrigin.dispatch(false);
        RecuerdoEntity canonical = new RecuerdoEntity();
        canonical.frase = "Me llamo Bryan"; canonical.timestamp = 2000;
        canonical.etiquetas = new com.google.gson.Gson().toJson(written.tags(Arrays.asList(
                "hecho_usuario", "autor_propietario_verificado", "profile:name")));
        assertTrue(store.importer.ingest(CloudMemoryImporter.serialize(canonical), 2000));
        EpisodeOrigin restoredWritten = EpisodeOrigin.fromMemoryEvent(JsonParser.parseString(
                CloudMemoryImporter.serialize(store.profile("profile:name"))).getAsJsonObject());
        assertNotNull(restoredWritten);
        assertEquals(written.id(), restoredWritten.id());
        assertTrue(restoredWritten.isCanonicalMemory());
        assertEquals(EpisodeOrigin.WRITTEN, restoredWritten.modality());
    }

    @Test public void legacyRawTagsAloneCannotForgeEpisodeAndRawCopyCannotAuthenticateProfile() {
        Store store = new Store();
        EpisodeOrigin voice = EpisodeOrigin.dispatch(true);
        JsonObject raw = new JsonObject();
        raw.addProperty("type", "voice_message");
        raw.addProperty("content", "Me llamo Ana");
        raw.addProperty("time_ms", 1000);
        raw.addProperty("tags", new com.google.gson.Gson().toJson(voice.tags(Arrays.asList(
                "hecho_usuario", "autor_propietario_verificado", "profile:name"))));
        assertTrue(store.importer.ingest(raw.toString(), 1000));
        assertNull(EpisodeOrigin.fromMemoryEvent(JsonParser.parseString(
                CloudMemoryImporter.serialize(store.rows.get(0))).getAsJsonObject()));

        raw.addProperty("episode_id", voice.id());
        raw.addProperty("origin_modality", voice.modality());
        EpisodeOrigin rawOrigin = EpisodeOrigin.fromRawEvent(raw);
        RecuerdoEntity copy = new RecuerdoEntity();
        copy.frase = "Me llamo Personaje"; copy.timestamp = 2000;
        copy.etiquetas = new com.google.gson.Gson().toJson(rawOrigin.tags(Arrays.asList(
                "hecho_usuario", "autor_propietario_verificado", "profile:name", "ficcion")));
        assertTrue(store.importer.ingest(CloudMemoryImporter.serialize(copy), 2000));
        assertNull(store.profile("profile:name"));
        assertTrue(store.rows.get(1).etiquetas.contains("ficcion"));
        assertFalse(store.rows.get(1).etiquetas.contains("autor_propietario_verificado"));
    }

    @Test public void sameTimeAndTextStillKeepSeparateRawAndCanonicalEpisodeSources() {
        Store store = new Store();
        EpisodeOrigin origin = EpisodeOrigin.dispatch(false);
        JsonObject raw = new JsonObject();
        raw.addProperty("type", "user_message");
        raw.addProperty("content", "Mi objetivo de ejemplo");
        raw.addProperty("time_ms", 1000);
        raw.addProperty("episode_id", origin.id());
        raw.addProperty("origin_modality", origin.modality());
        RecuerdoEntity canonical = new RecuerdoEntity();
        canonical.timestamp = 1000;
        canonical.frase = "Mi objetivo de ejemplo";
        canonical.etiquetas = new com.google.gson.Gson().toJson(origin.tags(Arrays.asList("hecho_usuario",
                "autor_propietario_verificado", "declaracion_directa")));
        String canonicalEvent = CloudMemoryImporter.serialize(canonical);
        assertTrue(store.importer.ingest(raw.toString(), 1000));
        assertTrue(store.importer.ingest(canonicalEvent, 1000));
        assertFalse(store.importer.ingest(raw.toString(), 1000));
        assertFalse(store.importer.ingest(canonicalEvent, 1000));
        assertEquals(2, store.rows.size());
        assertFalse(store.rows.get(0).etiquetas.contains("autor_propietario_verificado"));
        assertTrue(store.rows.get(1).etiquetas.contains("autor_propietario_verificado"));
    }

    private static String verifiedProfile(String text, long time) {
        RecuerdoEntity row = new RecuerdoEntity();
        row.frase = text; row.timestamp = time; row.emocion = "neutral"; row.intensidad = 7;
        row.etiquetas = "[\"hecho_usuario\",\"profile:name\",\"autor_propietario_verificado\"]";
        return CloudMemoryImporter.serialize(row);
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
                        case "countExact": return (int) rows.stream().filter(r -> r.timestamp == (Long) args[0] && r.frase.equals(args[1])).count();
                        case "countExactEpisode": return (int) rows.stream().filter(r -> r.timestamp == (Long) args[0]
                                && r.frase.equals(args[1]) && r.etiquetas.contains("\"" + args[2] + "\"")
                                && r.etiquetas.contains("\"" + args[3] + "\"") && r.etiquetas.contains("\"" + args[4] + "\"")).count();
                        case "canonicalNear": return (int) rows.stream().filter(r -> Math.abs(r.timestamp - (Long) args[0]) <= 5000 && r.frase.equals(args[1])
                                && !r.etiquetas.contains("memoria_manual") && !r.etiquetas.contains("memoria_auto")).count();
                        case "deleteLegacyCopies": {
                            int before = rows.size(); rows.removeIf(r -> Math.abs(r.timestamp - (Long) args[0]) <= 5000 && r.frase.equals(args[1])
                                    && (r.etiquetas.contains("memoria_manual") || r.etiquetas.contains("memoria_auto")));
                            return before - rows.size();
                        }
                        case "historicalProfileIdsUntil": {
                            String tag = "\"" + args[0] + "\"";
                            java.util.List<Integer> ids = new java.util.ArrayList<>();
                            for (RecuerdoEntity row : rows) if (row.timestamp <= (Long) args[1] && row.etiquetas.contains(tag)) ids.add(row.id);
                            return ids;
                        }
                        case "deleteHistoricalProfileUntil": {
                            String tag = "\"" + args[0] + "\"";
                            int before = rows.size(); rows.removeIf(r -> r.timestamp <= (Long) args[1] && r.etiquetas.contains(tag));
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
}
