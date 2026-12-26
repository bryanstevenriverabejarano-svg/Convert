package salve.core.memory;

import com.google.gson.JsonObject;
import org.junit.Test;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

public class EpisodeOriginTest {
    @Test public void dispatchIsIndependentOfTextAndAuthorshipAndTagsRoundTrip() {
        EpisodeOrigin voice = EpisodeOrigin.dispatch(true);
        EpisodeOrigin written = EpisodeOrigin.dispatch(false);
        assertNotEquals(voice.id(), written.id());
        assertTrue(voice.matchesInput(true));
        assertFalse(voice.matchesInput(false));
        List<String> tags = voice.tags(Arrays.asList("autor_invitado", "ficcion", "hecho_usuario"));
        assertTrue(tags.contains("autor_invitado"));
        assertTrue(tags.contains("ficcion"));
        assertFalse(tags.contains("autor_propietario_verificado"));
        EpisodeOrigin parsed = EpisodeOrigin.fromTags(tags);
        assertEquals(voice.id(), parsed.id());
        assertEquals(EpisodeOrigin.VOICE_TRANSCRIPT, parsed.modality());
        assertTrue(parsed.isCanonicalMemory());
    }

    @Test public void missingDuplicateOrContradictoryTagsRemainUnknown() {
        EpisodeOrigin origin = EpisodeOrigin.dispatch(false);
        List<String> tags = origin.tags(new ArrayList<>());
        tags.add("origin_modality:voice_transcript");
        assertNull(EpisodeOrigin.fromTags(tags));
        assertNull(EpisodeOrigin.fromTags(Arrays.asList("episode_id:" + origin.id())));
        assertNull(EpisodeOrigin.fromTags(Arrays.asList("episode_id:bad", "origin_modality:written", "episode_source:canonical_memory")));
        assertTrue(EpisodeOrigin.strip(tags).isEmpty());
    }

    @Test public void rawOriginRequiresExplicitMatchingEnvelope() {
        EpisodeOrigin origin = EpisodeOrigin.dispatch(true);
        JsonObject raw = new JsonObject();
        raw.addProperty("type", "voice_message");
        assertNull(EpisodeOrigin.fromRawEvent(raw));
        raw.addProperty("episode_id", origin.id());
        raw.addProperty("origin_modality", origin.modality());
        EpisodeOrigin parsed = EpisodeOrigin.fromRawEvent(raw);
        assertEquals(origin.id(), parsed.id());
        assertFalse(parsed.isCanonicalMemory());
        raw.addProperty("type", "user_message");
        assertNull(EpisodeOrigin.fromRawEvent(raw));
    }
}
