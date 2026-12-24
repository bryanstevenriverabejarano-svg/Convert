package salve.core.conversation;

import java.io.File;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class ConversationPersistenceAuditTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void normalizedWhitespaceNeverCorruptsTheBudget() {
        ConversationSession session = new ConversationSession(16, 256);
        for (int i = 0; i < 100; i++) session.addUser(" ".repeat(120) + "marker" + " ".repeat(120));
        assertEquals(16, session.snapshot().size());
        assertEquals(16 * 6, session.snapshot().stream().mapToInt(m -> m.getContent().length()).sum());
    }

    @Test public void contextTruncationNeverSplitsSurrogatePairs() {
        ConversationSession session = new ConversationSession(16, 256);
        String marker = "\n[Contenido truncado por el límite de contexto]";
        int split = 256 - marker.length();
        session.addUser("x".repeat(split - 1) + "😀" + "z".repeat(256));
        String text = session.snapshot().get(0).getContent();
        assertTrue(text.endsWith(marker));
        assertFalse(Character.isHighSurrogate(text.charAt(text.indexOf(marker)-1)));
        assertTrue(text.length() <= 256);
    }

    @Test public void clearInvalidatesOlderActivityAndDoesNotRestoreItsMarker() throws Exception {
        File path = new File(temp.getRoot(), "recent.bin");
        ConversationSession first = new ConversationSession(new FileConversationStore(path));
        first.addUser("PRIVATE_MARKER_SYNTHETIC");
        ConversationSession second = new ConversationSession(new FileConversationStore(path));
        assertTrue(second.hasPriorContext());
        second.clear();
        assertEquals("", second.persistenceWarning());
        // The first activity may still receive a late response. It must not be able to
        // serve its old transcript even in RAM, nor overwrite a newer checkpoint.
        first.addAssistant("LATE_RESPONSE");
        assertFalse(first.hasPriorContext());
        assertFalse(first.asPromptTranscript().contains("PRIVATE_MARKER_SYNTHETIC"));
        second.addUser("NEW_MARKER");
        FileConversationStore.awaitWrites();
        ConversationSession restored = new ConversationSession(new FileConversationStore(path));
        assertTrue(restored.asPromptTranscript().contains("NEW_MARKER"));
        assertFalse(restored.asPromptTranscript().contains("PRIVATE_MARKER_SYNTHETIC"));
        assertFalse(restored.asPromptTranscript().contains("LATE_RESPONSE"));
    }

    @Test public void blankMessageDoesNotResetSessionsSharingAPath() {
        File path = new File(temp.getRoot(), "recent.bin");
        ConversationSession blank = new ConversationSession(new FileConversationStore(path));
        assertFalse(blank.hasPriorContext());
        ConversationSession writer = new ConversationSession(new FileConversationStore(path));
        writer.addUser("KEEP_MARKER");
        blank.addUser("    ");
        assertTrue(writer.hasPriorContext());
        assertTrue(new ConversationSession(new FileConversationStore(path)).asPromptTranscript().contains("KEEP_MARKER"));
    }

    @Test public void unsuccessfulDiskClearReportsUnconfirmedState() throws Exception {
        File blocked = temp.newFile("blocked");
        ConversationSession session = new ConversationSession(new FileConversationStore(new File(blocked, "recent.bin")));
        session.addUser("Ephemeral marker");
        session.clear();
        assertFalse(session.hasPriorContext());
        assertTrue(session.persistenceWarning().contains("borrado"));
    }

    @Test public void coalescedSavingRetainsTheLastSnapshot() throws Exception {
        File path = new File(temp.getRoot(), "recent.bin");
        ConversationSession writer = new ConversationSession(new FileConversationStore(path));
        for (int i = 0; i < 500; i++) writer.addUser("entry=" + i);
        FileConversationStore.awaitWrites();
        ConversationSession reader = new ConversationSession(new FileConversationStore(path));
        assertEquals(16, reader.snapshot().size());
        assertEquals("entry=499", reader.snapshot().get(15).getContent());
    }

    @Test public void compoundDirectCorrectionReplacesOldLocationButAmbiguousDenialClears() {
        Clock clock = Clock.fixed(Instant.parse("2026-09-21T12:00:00Z"), ZoneOffset.UTC);
        ConversationSession session = new ConversationSession(16, 8000, clock);
        session.addUser("Estoy en Quito");
        session.addUser("Ya no estoy en Quito, estoy en Lima");
        assertFalse(session.relevantLocationContext("¿Dónde estoy?").contains("Quito"));
        assertTrue(session.relevantLocationContext("¿Dónde estoy?").contains("«Lima»"));
        session.addUser("Ya no estoy en Lima, quizá vaya a Cusco");
        assertTrue(session.relevantLocationContext("¿Dónde estoy?").contains("no hay una ubicación actual"));
        session.addUser("Estoy en Roma");
        session.addUser("No estoy en Madrid");
        assertTrue(session.relevantLocationContext("¿Dónde estoy?").contains("«Roma»"));
    }
}
