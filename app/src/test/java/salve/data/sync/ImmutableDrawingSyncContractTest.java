package salve.data.sync;

import static org.junit.Assert.*;
import static salve.data.sync.ImmutableDrawingSyncContract.*;
import org.junit.Test;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

public class ImmutableDrawingSyncContractTest {
    private static final byte[] DRAWING = "{\"schema\":1,\"synthetic\":\"geometry fixture only\"}"
            .getBytes(StandardCharsets.UTF_8);
    private static final SnapshotValidator VALIDATOR = (key, bytes) -> Arrays.equals(DRAWING, bytes);
    private static String key(byte[] drawing) { return "savedv1" + sha256(drawing); }

    private static SecretKey syntheticKey() throws Exception {
        KeyGenerator generator = KeyGenerator.getInstance("AES");
        generator.init(256);
        return generator.generateKey(); // ephemeral, never a user credential
    }

    private static Prepared fixture(SecretKey secret) {
        return prepare(key(DRAWING), DRAWING, 1000, secret, VALIDATOR);
    }

    private static final class FakeRemote implements ImmutableRemote {
        final Map<String, byte[]> objects = new HashMap<>();
        final List<String> creates = new ArrayList<>();
        String errorRead, errorCreate, raceDifferent, lieCreated;
        @Override public Read read(String path, int maxBytes) {
            if (path.equals(errorRead)) return Read.error();
            byte[] data = objects.get(path);
            if (data == null) return Read.missing();
            return data.length <= maxBytes ? Read.found(data) : Read.error();
        }
        @Override public synchronized CreateState createIfAbsent(String path, byte[] sealedBytes) {
            creates.add(path);
            if (path.equals(errorCreate)) return CreateState.ERROR;
            if (path.equals(lieCreated)) return CreateState.CREATED;
            if (path.equals(raceDifferent)) {
                objects.putIfAbsent(path, new byte[]{8, 9});
                return CreateState.EXISTS;
            }
            if (objects.containsKey(path)) return CreateState.EXISTS;
            objects.put(path, sealedBytes.clone());
            return CreateState.CREATED;
        }
    }

    private static final class Quarantine implements StagingStore {
        final Map<String, byte[]> staged = new HashMap<>();
        int calls;
        @Override public StageState stageIfAbsent(VerifiedSnapshot snapshot) {
            calls++;
            byte[] present = staged.get(snapshot.archiveKey);
            if (present != null) return Arrays.equals(present, snapshot.copyBytes()) ? StageState.SAME : StageState.CONFLICT;
            staged.put(snapshot.archiveKey, snapshot.copyBytes());
            return StageState.ADDED;
        }
    }

    @Test public void sealedObjectVerifiedBeforeManifestAndIdempotentAfterRestart() throws Exception {
        SecretKey secret = syntheticKey();
        Prepared p = fixture(secret);
        FakeRemote remote = new FakeRemote();
        assertEquals(Result.VERIFIED, publish(p, remote, Budget.standard()));
        assertEquals(Arrays.asList(p.objectPath(), p.manifestPath()), remote.creates);
        assertFalse(p.objectPath().contains(key(DRAWING)));
        assertFalse(p.manifestPath().contains(key(DRAWING)));
        assertFalse(new String(remote.objects.get(p.objectPath()), StandardCharsets.UTF_8).contains("geometry fixture"));
        assertFalse(new String(remote.objects.get(p.manifestPath()), StandardCharsets.UTF_8).contains(key(DRAWING)));
        Prepared restored = restorePrepared(p.objectId, p.manifestId, p.copySealedObject(),
                p.copySealedManifest(), secret, VALIDATOR);
        assertEquals(Result.VERIFIED, publish(restored, remote, Budget.standard()));
        assertEquals(2, remote.creates.size()); // no retry overwrite or duplicate manifest
        Quarantine inbox = new Quarantine();
        assertEquals(Result.STAGED, stage(p.manifestId, secret, remote, VALIDATOR, inbox, Budget.standard()));
        assertArrayEquals(DRAWING, inbox.staged.get(key(DRAWING)));
        assertEquals(Result.ALREADY_STAGED, stage(p.manifestId, secret, remote, VALIDATOR, inbox, Budget.standard()));
        assertEquals(1, inbox.staged.size());
    }

    @Test public void missingAndAccessFailureAreDistinctAndNeverInventRefs() throws Exception {
        SecretKey secret = syntheticKey(); Prepared p = fixture(secret);
        FakeRemote remote = new FakeRemote(); Quarantine inbox = new Quarantine();
        assertEquals(Result.MISSING, stage(p.manifestId, secret, remote, VALIDATOR, inbox, Budget.standard()));
        remote.errorRead = p.manifestPath();
        assertEquals(Result.ERROR, stage(p.manifestId, secret, remote, VALIDATOR, inbox, Budget.standard()));
        remote.errorRead = p.objectPath();
        assertEquals(Result.ERROR, publish(p, remote, Budget.standard()));
        assertTrue(remote.creates.isEmpty());
        remote.errorRead = null;
        assertEquals(Result.VERIFIED, publish(p, remote, Budget.standard()));
        remote.objects.remove(p.objectPath());
        assertEquals(Result.INCOMPLETE, stage(p.manifestId, secret, remote, VALIDATOR, inbox, Budget.standard()));
        assertEquals(0, inbox.calls);
    }

    @Test public void interruptedPublishLeavesOnlyUnreferencedObjectAndRetryDoesNotOverwrite() throws Exception {
        SecretKey secret = syntheticKey(); Prepared p = fixture(secret);
        FakeRemote remote = new FakeRemote();
        remote.errorCreate = p.manifestPath();
        assertEquals(Result.ERROR, publish(p, remote, Budget.standard()));
        assertTrue(remote.objects.containsKey(p.objectPath()));
        assertFalse(remote.objects.containsKey(p.manifestPath()));
        byte[] before = remote.objects.get(p.objectPath()).clone();
        remote.errorCreate = null;
        assertEquals(Result.VERIFIED, publish(p, remote, Budget.standard()));
        assertEquals(Arrays.asList(p.objectPath(), p.manifestPath(), p.manifestPath()), remote.creates);
        assertArrayEquals(before, remote.objects.get(p.objectPath()));
    }

    @Test public void conflictsDuringCreateAndUnverifiedSuccessNeverPublishManifest() throws Exception {
        Prepared p = fixture(syntheticKey());
        FakeRemote existing = new FakeRemote();
        existing.objects.put(p.objectPath(), new byte[]{1, 2});
        assertEquals(Result.CONFLICT, publish(p, existing, Budget.standard()));
        assertTrue(existing.creates.isEmpty());
        assertArrayEquals(new byte[]{1, 2}, existing.objects.get(p.objectPath()));
        FakeRemote race = new FakeRemote();
        race.raceDifferent = p.objectPath();
        assertEquals(Result.CONFLICT, publish(p, race, Budget.standard()));
        assertArrayEquals(new byte[]{8, 9}, race.objects.get(p.objectPath()));
        assertFalse(race.objects.containsKey(p.manifestPath()));
        FakeRemote liar = new FakeRemote();
        liar.lieCreated = p.objectPath();
        assertEquals(Result.ERROR, publish(p, liar, Budget.standard()));
        assertEquals(Arrays.asList(p.objectPath()), liar.creates);
    }

    @Test public void corruptionWrongKeyAndReplayedPathsNeverEnterQuarantine() throws Exception {
        SecretKey secret = syntheticKey(); Prepared p = fixture(secret);
        FakeRemote remote = new FakeRemote(); Quarantine inbox = new Quarantine();
        assertEquals(Result.VERIFIED, publish(p, remote, Budget.standard()));
        assertEquals(Result.INVALID, stage(p.manifestId, syntheticKey(), remote, VALIDATOR, inbox, Budget.standard()));
        Prepared different = fixture(secret);
        remote.objects.put(different.manifestPath(), p.copySealedManifest());
        assertEquals(Result.INVALID, stage(different.manifestId, secret, remote, VALIDATOR, inbox, Budget.standard()));
        byte[] tampered = p.copySealedObject(); tampered[tampered.length - 1] ^= 1;
        remote.objects.put(p.objectPath(), tampered);
        assertEquals(Result.INVALID, stage(p.manifestId, secret, remote, VALIDATOR, inbox, Budget.standard()));
        assertEquals(0, inbox.calls);
        try {
            restorePrepared(p.objectId, p.manifestId, tampered, p.copySealedManifest(), secret, VALIDATOR);
            fail("corrupt outbox pair");
        } catch (IllegalArgumentException expected) { }
    }

    @Test public void quotaExhaustionAndLocalValidationFailClosed() throws Exception {
        SecretKey secret = syntheticKey(); Prepared p = fixture(secret);
        FakeRemote remote = new FakeRemote();
        assertEquals(Result.QUOTA, publish(p, remote, new Budget(3, MAX_TRANSFER_BYTES)));
        assertTrue(remote.objects.containsKey(p.objectPath()));
        assertFalse(remote.objects.containsKey(p.manifestPath()));
        assertEquals(Result.VERIFIED, publish(p, remote, Budget.standard()));
        Quarantine inbox = new Quarantine();
        assertEquals(Result.QUOTA, stage(p.manifestId, secret, remote, VALIDATOR, inbox, new Budget(1, MAX_TRANSFER_BYTES)));
        assertEquals(Result.INVALID, stage("../not-a-manifest", secret, remote, VALIDATOR, inbox, Budget.standard()));
        assertEquals(Result.INVALID, stage(p.manifestId, secret, remote, (k,b) -> false, inbox, Budget.standard()));
        assertEquals(0, inbox.calls);
        try { prepare(key(new byte[]{1}), DRAWING, 1000, secret, VALIDATOR); fail("wrong hash"); }
        catch (IllegalArgumentException expected) { }
        byte[] tooLarge = new byte[MAX_PAYLOAD_BYTES + 1];
        try { prepare(key(tooLarge), tooLarge, 1000, secret, (k,b) -> true); fail("size limit"); }
        catch (IllegalArgumentException expected) { }
    }

    @Test public void stagingConflictPreservesExistingDataAndRequiresVerifiedInput() throws Exception {
        SecretKey secret = syntheticKey(); Prepared p = fixture(secret);
        FakeRemote remote = new FakeRemote(); Quarantine inbox = new Quarantine();
        assertEquals(Result.VERIFIED, publish(p, remote, Budget.standard()));
        inbox.staged.put(key(DRAWING), new byte[]{4, 5});
        assertEquals(Result.CONFLICT, stage(p.manifestId, secret, remote, VALIDATOR, inbox, Budget.standard()));
        assertArrayEquals(new byte[]{4, 5}, inbox.staged.get(key(DRAWING)));
    }
    @Test public void twoDeviceCopiesKeepOpaqueObjectsButStageSameArchiveOnce() throws Exception {
        SecretKey secret = syntheticKey();
        Prepared first = fixture(secret), second = fixture(secret);
        FakeRemote remote = new FakeRemote(); Quarantine inbox = new Quarantine();
        assertNotEquals(first.objectId, second.objectId);
        assertNotEquals(first.manifestId, second.manifestId);
        assertEquals(Result.VERIFIED, publish(first, remote, Budget.standard()));
        assertEquals(Result.VERIFIED, publish(second, remote, Budget.standard()));
        assertEquals(4, remote.objects.size());
        assertEquals(Result.STAGED, stage(first.manifestId, secret, remote, VALIDATOR, inbox, Budget.standard()));
        assertEquals(Result.ALREADY_STAGED, stage(second.manifestId, secret, remote, VALIDATOR, inbox, Budget.standard()));
        assertEquals(1, inbox.staged.size());
        assertArrayEquals(DRAWING, inbox.staged.get(key(DRAWING)));
    }

}
