package salve.core.chess;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.Test;
import java.util.UUID;
import static org.junit.Assert.*;

/** Synthetic fixtures for local data integrity; neither cloud nor real user data. */
public class ChessArchiveIntegrityTest {
    private static String archiveWithInvalid(int heldCount) {
        JsonArray games = new JsonArray();
        ChessExperience.Receipt valid = ChessExperience.record(UUID.randomUUID().toString(),
                42L, 0, ChessGame.start().play("e2e4"));
        games.add(JsonParser.parseString(valid.encode()));
        games.add("invalid receipt");
        JsonArray rejected = new JsonArray();
        for (int i = 0; i < heldCount; i++) rejected.add("held " + i);
        JsonObject envelope = new JsonObject();
        envelope.add("games", games);
        envelope.add("rejected", rejected);
        return envelope.toString();
    }

    @Test public void quarantineAtLimitIsStillReadable() {
        ChessExperience.Archive a = ChessExperience.Archive.decode(archiveWithInvalid(63));
        assertEquals(1, a.size());
        assertEquals(64, a.rejectedCount());
        ChessExperience.Archive reopened = ChessExperience.Archive.decode(a.encode());
        assertEquals(a.encode(), reopened.encode());
        assertEquals(1, reopened.size());
    }

    @Test public void overfullQuarantineRefusesToProduceUnreadableArchive() {
        assertThrows(IllegalArgumentException.class,
                () -> ChessExperience.Archive.decode(archiveWithInvalid(64)));
    }

    @Test public void fullQuarantineCannotSilentlyDiscardConflictingReceipt() {
        ChessExperience.Archive archive = ChessExperience.Archive.decode(archiveWithInvalid(63));
        ChessExperience.Receipt stored = archive.recent().get(0);
        ChessExperience.Receipt conflicting = ChessExperience.record(stored.id, stored.at, 0,
                ChessGame.start().play("d2d4"));
        String before = archive.encode();
        assertThrows(IllegalArgumentException.class, () -> archive.add(conflicting));
        assertEquals(before, archive.encode());
    }

    @Test public void outputCannotExceedTheDecodeLimit() {
        JsonObject envelope = new JsonObject();
        envelope.add("games", new JsonArray());
        JsonArray held = new JsonArray();
        char[] filler = new char[2 * ChessExperience.MAX_ARCHIVE_CHARS - 40];
        java.util.Arrays.fill(filler, 'x');
        held.add(new String(filler));
        envelope.add("rejected", held);
        ChessExperience.Archive a = ChessExperience.Archive.decode(envelope.toString());
        ChessExperience.Receipt valid = ChessExperience.record(UUID.randomUUID().toString(),
                42L, 0, ChessGame.start().play("e2e4"));
        assertTrue(a.add(valid));
        assertThrows(IllegalArgumentException.class, a::encode);
    }

    @Test public void captureCannotExceedObservations() {
        String[] parts = new ChessLearning().encode().split(",", -1);
        parts[2] = "1"; // capture reported with zero observations
        assertThrows(IllegalArgumentException.class, () -> ChessLearning.decode(String.join(",", parts)));
    }

    @Test public void terminalOutcomesCannotExceedObservations() {
        String[] parts = new ChessLearning().encode().split(",", -1);
        parts[1] = "1"; // one observation cannot terminate two games
        parts[4] = "1";
        parts[5] = "1";
        assertThrows(IllegalArgumentException.class, () -> ChessLearning.decode(String.join(",", parts)));
    }

    @Test public void saturatedHistoricalCountersRemainReadable() {
        String[] parts = new ChessLearning().encode().split(",", -1);
        parts[1] = "1000000000";
        parts[4] = "1000000000";
        parts[5] = "1";
        String stored = String.join(",", parts);
        assertEquals(stored, ChessLearning.decode(stored).encode());
    }
}
