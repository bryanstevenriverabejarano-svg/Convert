package salve.core.memory;

import org.junit.Test;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import salve.core.identity.SessionIdentity;
import static org.junit.Assert.*;

public class ExplicitMemorySaveTest {
    @Test public void literalPayloadKeepsCaseQuotesAndLineBreaks() {
        String note = "Nouclau: «El Cobre del Silencio»\nIvo, llave de cobre con forma de hoja.";
        assertEquals(note, ExplicitMemorySave.literalPayload("Salve, por favor, GUARDA: " + note));
        assertEquals(note, ExplicitMemorySave.payload("Guarda " + note));
        assertNull(ExplicitMemorySave.payload("En un relato Ivo dijo: guarda el secreto"));
        assertNull(ExplicitMemorySave.payload("¿Podríamos guardar una nota?"));
        assertEquals("", ExplicitMemorySave.literalPayload("Guarda:"));
        assertFalse(ExplicitMemorySave.valid(""));
    }

    @Test public void noteNeverPretendsToBeTheConversationItPointsAt() {
        assertTrue(ExplicitMemorySave.referenceOnly("nuestra conversación completa"));
        assertTrue(ExplicitMemorySave.referenceOnly("todo lo que hablamos"));
        assertTrue(ExplicitMemorySave.referenceOnly("esto"));
        assertFalse(ExplicitMemorySave.referenceOnly("Nuestra charla: Ivo, la llave de cobre."));
        assertTrue(ExplicitMemorySave.valid(new String(new char[8000]).replace('\0', 'x')));
        assertFalse(ExplicitMemorySave.valid(new String(new char[8001]).replace('\0', 'x')));
    }

    @Test public void tagsLinkOnlyTheSaveOrderAndItsModality() {
        for (boolean voice : new boolean[]{false,true}) {
            EpisodeOrigin origin = EpisodeOrigin.dispatch(voice);
            java.util.List<String> tags = ExplicitMemorySave.tags(origin);
            assertTrue(tags.contains(ExplicitMemorySave.NOTE_TAG));
            assertTrue(tags.contains(ExplicitMemorySave.WRITER_TAG));
            assertEquals(origin.id(), EpisodeOrigin.fromTags(tags).id());
            assertEquals(origin.modality(), EpisodeOrigin.fromTags(tags).modality());
            assertFalse(tags.contains("hecho_usuario"));
            assertFalse(tags.contains("autor_propietario_verificado"));
        }
    }

    @Test public void dispatchAuthorizationCannotBeGrantedByLaterVerificationOrANameClaim() {
        SessionIdentity identity = new SessionIdentity();
        long t = 5000;
        long before = identity.memoryVerificationStamp(t);
        identity.onDeclaredName("Bryan", "Bryan", java.util.Collections.emptyList(), t);
        assertFalse(ExplicitMemorySave.authorized(identity, before, false, t));
        identity.onBiometricSuccess(t);
        long after = identity.memoryVerificationStamp(t);
        assertTrue(ExplicitMemorySave.authorized(identity, after, false, t));
        assertFalse(ExplicitMemorySave.authorized(identity, before, false, t));
        assertFalse(ExplicitMemorySave.authorized(identity, after, true, t));
        assertFalse(ExplicitMemorySave.authorized(identity, after, false, t + SessionIdentity.VERIFICATION_TTL));
        identity.onDeclaredGuest(SessionIdentity.DeclaredMedium.DIGITAL_CLAIM);
        assertFalse(ExplicitMemorySave.authorized(identity, after, false, t + 1));
    }

    @Test public void authorizationIsRecheckedBeforeQueuedMutation() throws Exception {
        try (OrderedMemoryWrites queue = new OrderedMemoryWrites()) {
            CountDownLatch allowedIntoQueue = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            queue.execute(() -> {
                try { release.await(); }
                catch (InterruptedException stopped) { Thread.currentThread().interrupt(); }
            });
            AtomicBoolean allowed = new AtomicBoolean(true);
            AtomicInteger checks = new AtomicInteger(0), writes = new AtomicInteger(0);
            java.util.concurrent.atomic.AtomicReference<ExplicitMemorySave.Receipt> receipt =
                    new java.util.concurrent.atomic.AtomicReference<>();
            Thread request = new Thread(() -> receipt.set(ExplicitMemorySave.write(queue, () -> {
                if (checks.incrementAndGet() == 1) allowedIntoQueue.countDown();
                return allowed.get();
            }, () -> { writes.incrementAndGet(); return ExplicitMemorySave.Receipt.LOCAL_ONLY; }, 2000)));
            request.start();
            assertTrue(allowedIntoQueue.await(1, TimeUnit.SECONDS));
            allowed.set(false);
            release.countDown();
            request.join(2500);
            assertEquals(ExplicitMemorySave.Receipt.NO_ACCESS, receipt.get());
            assertEquals(0, writes.get());
        }
    }

    @Test public void exactMutationResultNotAnEarlierQueueBarrier() throws Exception {
        try (OrderedMemoryWrites queue = new OrderedMemoryWrites()) {
            queue.execute(() -> { throw new IllegalStateException("earlier unrelated failure"); });
            AtomicInteger writes = new AtomicInteger();
            assertEquals(ExplicitMemorySave.Receipt.LOCAL_WITH_OUTBOX,
                    ExplicitMemorySave.write(queue, () -> true, () -> {
                        writes.incrementAndGet();
                        return ExplicitMemorySave.Receipt.LOCAL_WITH_OUTBOX;
                    }, 1000));
            assertEquals(1, writes.get());
            assertEquals(ExplicitMemorySave.Receipt.FAILED,
                    ExplicitMemorySave.write(queue, () -> true, () -> {
                        throw new IllegalStateException("transaction failed");
                    }, 1000));
        }
    }

    @Test public void timeoutIsNotAConfirmationAndNeverRetriesTheMutation() throws Exception {
        try (OrderedMemoryWrites queue = new OrderedMemoryWrites()) {
            CountDownLatch release = new CountDownLatch(1);
            AtomicInteger writes = new AtomicInteger();
            ExplicitMemorySave.Receipt receipt;
            try {
                receipt = ExplicitMemorySave.write(queue, () -> true, () -> {
                    release.await();
                    writes.incrementAndGet();
                    return ExplicitMemorySave.Receipt.LOCAL_ONLY;
                }, 20);
                assertEquals(ExplicitMemorySave.Receipt.PENDING, receipt);
                assertFalse(receipt.confirmed());
            } finally { release.countDown(); }
            queue.awaitReady(2, TimeUnit.SECONDS);
            assertEquals(1, writes.get());
        }
    }

    @Test public void visibleReceiptNeverConfusesOutboxWithCloudOrWholeTranscript() {
        assertTrue(ExplicitMemorySave.Receipt.LOCAL_WITH_OUTBOX.confirmed());
        assertTrue(ExplicitMemorySave.Receipt.LOCAL_WITH_OUTBOX.message().contains("No he verificado su copia en pCloud"));
        assertTrue(ExplicitMemorySave.Receipt.LOCAL_WITH_OUTBOX.message().contains("no el original completo"));
        assertTrue(ExplicitMemorySave.Receipt.LOCAL_ONLY.message().contains("No confirmé un evento"));
        for (ExplicitMemorySave.Receipt receipt : new ExplicitMemorySave.Receipt[]{
                ExplicitMemorySave.Receipt.FAILED, ExplicitMemorySave.Receipt.PENDING,
                ExplicitMemorySave.Receipt.NO_ACCESS, ExplicitMemorySave.Receipt.REFERENCE_ONLY,
                ExplicitMemorySave.Receipt.INVALID, ExplicitMemorySave.Receipt.PROTECTED_SCOPE}) assertFalse(receipt.confirmed());
    }
}
