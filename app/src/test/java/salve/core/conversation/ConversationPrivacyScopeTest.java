package salve.core.conversation;
import org.junit.Test;
import java.io.File;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;
public class ConversationPrivacyScopeTest {
 @Test public void verificationControlsOwnerHistoryAndRevokesOldReferences() throws Exception {
  File checkpoint = Files.createTempDirectory("salve-scope-test").resolve("owner.bin").toFile();
  AtomicInteger loads = new AtomicInteger();
  ConversationPrivacyScope scope = new ConversationPrivacyScope(() -> {loads.incrementAndGet();return new ConversationSession(new FileConversationStore(checkpoint));});
  ConversationSession unverified=scope.select(false,1);unverified.addUser("synthetic_guest_1");
  assertEquals(0,loads.get());
  ConversationSession owner=scope.select(true,2);assertFalse(owner.asPromptTranscript().contains("synthetic_guest_1"));assertTrue(unverified.snapshot().isEmpty());
  owner.addUser("synthetic_owner");FileConversationStore.awaitWrites();
  ConversationSession guest=scope.select(false,3);assertTrue(owner.snapshot().isEmpty());assertFalse(guest.asPromptTranscript().contains("synthetic_owner"));
  guest.addUser("synthetic_guest_2");assertFalse(scope.select(false,4).asPromptTranscript().contains("synthetic_guest_2"));
  ConversationSession back=scope.select(true,5);assertTrue(back.asPromptTranscript().contains("synthetic_owner"));assertFalse(back.asPromptTranscript().contains("synthetic_guest"));scope.close();
 }
}
