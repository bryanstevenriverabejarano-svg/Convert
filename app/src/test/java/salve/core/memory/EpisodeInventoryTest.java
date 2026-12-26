package salve.core.memory;

import com.google.gson.JsonObject;
import com.google.gson.Gson;
import org.junit.Test;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

public class EpisodeInventoryTest {
    private static final String ID = "12345678-abcd-efab-1234-123456789012";
    private static EpisodeInventory.Entry visual(long id, long at, long created, String localOnly) {
        return new EpisodeInventory.Entry(id, at,
                "{\"type\":\"visual_memory\",\"time_ms\":" + at + ",\"content\":\"private caption\",\"visual_record\":{"
                + "\"id\":\"" + ID + "\",\"createdAt\":" + created + ",\"revision\":2,\"localOnly\":" + localOnly + "}}");
    }
    private static EpisodeInventory.Entry raw(long id, long at, EpisodeOrigin origin, String type) {
        JsonObject event = new JsonObject();
        event.addProperty("type", type);
        event.addProperty("episode_id", origin.id());
        event.addProperty("origin_modality", origin.modality());
        event.addProperty("content", "synthetic input");
        return new EpisodeInventory.Entry(id, at, event.toString());
    }

    private static EpisodeInventory.Entry canonical(long id, long at, EpisodeOrigin origin) {
        JsonObject event = new JsonObject();
        event.addProperty("type", "memory");
        event.addProperty("tags", new Gson().toJson(origin.tags(Arrays.asList("hecho_usuario", "autor_propietario_verificado"))));
        event.addProperty("content", "synthetic fact");
        return new EpisodeInventory.Entry(id, at, event.toString());
    }

    @Test public void explicitWrittenAndVoiceTranscriptionLinkByDispatchIdNotTime() {
        EpisodeOrigin written = EpisodeOrigin.dispatch(false), voice = EpisodeOrigin.dispatch(true);
        assertNotEquals(written.id(), voice.id());
        JsonObject manifest = EpisodeInventory.project(Arrays.asList(
                raw(1, 1000, written, "user_message"), canonical(2, 9000, written),
                raw(3, 9000, voice, "voice_message"), canonical(4, 1000, voice),
                new EpisodeInventory.Entry(5, 1000, "{\"type\":\"memory\",\"content\":\"legacy\"}")));
        assertEquals(2, manifest.getAsJsonArray("episode_links").size());
        String links = manifest.getAsJsonArray("episode_links").toString();
        assertTrue(links.contains("\"source\":\"evt:1\",\"target\":\"evt:2\""));
        assertTrue(links.contains("\"source\":\"evt:3\",\"target\":\"evt:4\""));
        assertFalse(links.contains("evt:5"));
        assertFalse(manifest.get("audio_linkage_available").getAsBoolean());
        assertEquals(0, manifest.getAsJsonArray("verified_links").size());
        String summary = EpisodeInventorySummary.describe(manifest);
        assertTrue(summary.contains("escritura: 2, transcripción de voz: 2, origen desconocido: 1"));
        assertTrue(summary.contains("Referencias compartidas de episodio explícito: 2"));
        assertFalse(summary.contains(written.id()));
        assertFalse(manifest.toString().contains("synthetic"));
    }

    @Test public void conflictingMetadataAndCopiedRawTranscriptCannotCreateCanonicalLink() {
        EpisodeOrigin written = EpisodeOrigin.dispatch(false);
        EpisodeInventory.Entry raw = raw(1, 1000, written, "user_message");
        JsonObject rawJson = com.google.gson.JsonParser.parseString(raw.payload).getAsJsonObject();
        EpisodeOrigin rawOrigin = EpisodeOrigin.fromRawEvent(rawJson);
        assertNotNull(rawOrigin);
        assertFalse(rawOrigin.isCanonicalMemory());
        JsonObject manifest = EpisodeInventory.project(Arrays.asList(raw, canonical(2, 2000, rawOrigin),
                raw(3, 1000, written, "voice_message"),
                new EpisodeInventory.Entry(4, 1000, "{\"type\":\"voice_message\"}"),
                canonical(5, 1000, EpisodeOrigin.dispatch(false))));
        assertEquals(0, manifest.getAsJsonArray("episode_links").size());
        assertTrue(manifest.toString().contains("raw_transcript_copy"));
        assertFalse(manifest.get("audio_linkage_available").getAsBoolean());
    }

    @Test public void ambiguousDuplicateDispatchDoesNotLinkEvenWithIdenticalTime() {
        EpisodeOrigin origin = EpisodeOrigin.dispatch(false);
        JsonObject manifest = EpisodeInventory.project(Arrays.asList(
                raw(1, 1000, origin, "user_message"), raw(2, 1000, origin, "user_message"),
                canonical(3, 1000, origin)));
        assertEquals(0, manifest.getAsJsonArray("episode_links").size());
    }

    @Test public void sameIdWithDifferentExplicitModalityIsNotLinked() {
        EpisodeOrigin written = EpisodeOrigin.dispatch(false);
        JsonObject memory = new JsonObject();
        memory.addProperty("type", "memory");
        memory.addProperty("tags", new Gson().toJson(Arrays.asList("episode_id:" + written.id(),
                "origin_modality:voice_transcript", "episode_source:canonical_memory")));
        JsonObject manifest = EpisodeInventory.project(Arrays.asList(raw(1, 1000, written, "user_message"),
                new EpisodeInventory.Entry(2, 1000, memory.toString())));
        assertEquals(0, manifest.getAsJsonArray("episode_links").size());
    }

    @Test public void exactReferenceDoesNotExposeContentOrAssertAudio() {
        EpisodeInventory.Entry text = new EpisodeInventory.Entry(8, 999,
                "{\"type\":\"memory\",\"content\":\"private transcript\",\"tags\":\"[\\\"visual:" + ID + "\\\"]\"}");
        JsonObject m = EpisodeInventory.project(Arrays.asList(visual(7, 1000, 1000, "true"), text));
        assertEquals(1, m.get("schema_version").getAsInt());
        assertFalse(m.get("complete_archive").getAsBoolean());
        assertFalse(m.get("audio_linkage_available").getAsBoolean());
        assertEquals(0, m.getAsJsonArray("approximate_associations").size());
        assertEquals(1, m.getAsJsonArray("verified_links").size());
        JsonObject link = m.getAsJsonArray("verified_links").get(0).getAsJsonObject();
        assertEquals("evt:7", link.get("source").getAsString());
        assertEquals("visual:" + ID, link.get("target").getAsString());
        assertEquals(2, link.get("revision").getAsInt());
        assertTrue(link.get("local_only_declared").getAsBoolean());
        assertFalse(m.toString().contains("private"));
        assertEquals("unknown", m.getAsJsonArray("events").get(1).getAsJsonObject().get("origin_modality").getAsString());
    }
    @Test public void inconsistentTimeAndMissingConsentFlagStayUnlinked() {
        JsonObject m = EpisodeInventory.project(Arrays.asList(
                visual(7, 1000, 1001, "false"), visual(8, 1002, 1002, "null"),
                new EpisodeInventory.Entry(9, 1003, "{\"type\":\"visual_memory\"}"),
                new EpisodeInventory.Entry(10, 1003, "not json")));
        assertEquals(0, m.getAsJsonArray("verified_links").size());
        assertEquals(3, m.get("unresolved_visual_events").getAsInt());
        assertEquals(4, m.getAsJsonArray("events").size());
    }
    @Test public void summaryShowsOnlyCountsAndLimits() {
        EpisodeInventory.Entry text = new EpisodeInventory.Entry(8, 999,
                "{\"type\":\"memory\",\"content\":\"https://private.example Secret name\"}");
        JsonObject m = EpisodeInventory.project(Arrays.asList(visual(7, 1000, 1000, "true"),
                visual(6, 998, 997, "false"), text, new EpisodeInventory.Entry(5, 996, "bad")));
        String summary = EpisodeInventorySummary.describe(m);
        assertTrue(summary.contains("4 de hasta 200 eventos"));
        assertTrue(summary.contains("Registros en texto: 1"));
        assertTrue(summary.contains("Eventos visuales: 2"));
        assertTrue(summary.contains("Otros/no clasificados: 1"));
        assertTrue(summary.contains("Referencias visuales estructurales verificadas: 1"));
        assertTrue(summary.contains("Eventos visuales sin referencia comprobada: 1"));
        assertTrue(summary.contains("audio: no disponibles"));
        assertFalse(summary.contains(ID));
        assertFalse(summary.contains("evt:"));
        assertFalse(summary.contains("https://"));
        assertFalse(summary.contains("private"));
        assertFalse(summary.contains("Secret name"));
    }
    @Test public void emptySummaryDoesNotImplyWholeArchiveOrAudioAbsence() {
        String summary = EpisodeInventorySummary.describe(EpisodeInventory.project(new ArrayList<>()));
        assertTrue(summary.contains("0 de hasta 200 eventos"));
        assertTrue(summary.contains("No es el archivo completo"));
        assertTrue(summary.contains("Enlaces con audio: no disponibles"));
    }
    @Test public void boundedAndStableForSameTimestamp() {
        List<EpisodeInventory.Entry> input = new ArrayList<>();
        for (int i = 1; i <= 201; i++) input.add(new EpisodeInventory.Entry(i, 1000, "{\"type\":\"memory\"}"));
        JsonObject m = EpisodeInventory.project(input);
        assertEquals(200, m.getAsJsonArray("events").size());
        assertEquals("evt:201", m.getAsJsonArray("events").get(0).getAsJsonObject().get("id").getAsString());
        assertEquals("evt:2", m.getAsJsonArray("events").get(199).getAsJsonObject().get("id").getAsString());
        assertEquals(0, m.getAsJsonArray("verified_links").size());
        assertEquals(201, input.size());
    }
}
