package salve.data.sync;

import static org.junit.Assert.*;
import java.util.*;
import org.junit.Test;
import salve.data.db.MemorySyncStateEntity;

public class RemoteRestoreReceiptsTest {
    @Test public void thousandsOfReceiptsUseSmallSequentialQueriesWithoutDroppingOldMatches() {
        List<String> paths = new ArrayList<>();
        Map<String, MemorySyncStateEntity> stored = new HashMap<>();
        for (int i = 4097; i > 0; i--) {
            String path = "/Salve/events/" + i + "-1.json";
            paths.add(path);
            if (i != 1 && i != 257)
                stored.put("remote:" + path, MemorySyncStateEntity.of("remote:" + path, i, i == 4097));
        }
        List<Integer> sizes = new ArrayList<>();
        RemoteRestoreReceipts lookup = new RemoteRestoreReceipts(paths, keys -> {
            sizes.add(keys.size());
            List<MemorySyncStateEntity> result = new ArrayList<>();
            for (String key : keys) if (stored.containsKey(key)) result.add(stored.get(key));
            Collections.reverse(result); // SQL has no ordering requirement.
            return result;
        });
        int missing = 0, rejected = 0, verified = 0;
        for (int i = 0; i < paths.size(); i++) {
            MemorySyncStateEntity receipt = lookup.at(i);
            if (receipt == null) missing++;
            else if (receipt.deleted) rejected++;
            else verified++;
        }
        assertEquals(2, missing);
        assertEquals(1, rejected);
        assertEquals(4094, verified);
        assertEquals(33, sizes.size());
        for (int size : sizes) assertTrue(size <= RemoteRestoreReceipts.WINDOW);
    }

    @Test public void retryUsesFreshPersistentReceiptWindowWithoutTrustingPreviousAbsence() {
        List<String> paths = Arrays.asList("a", "b");
        Map<String, MemorySyncStateEntity> stored = new HashMap<>();
        java.util.function.Function<List<String>, List<MemorySyncStateEntity>> query = keys -> {
            List<MemorySyncStateEntity> result = new ArrayList<>();
            for (String key : keys) if (stored.containsKey(key)) result.add(stored.get(key));
            return result;
        };
        assertNull(new RemoteRestoreReceipts(paths, query).at(0));
        stored.put("remote:a", MemorySyncStateEntity.of("remote:a", 1, false));
        RemoteRestoreReceipts nextBatch = new RemoteRestoreReceipts(paths, query);
        assertNotNull(nextBatch.at(0));
        assertNull(nextBatch.at(1));
    }

    @Test public void duplicatePathsCannotProduceDuplicateDownloadsOrTotals() {
        List<String> paths = new ArrayList<>(Arrays.asList("new", "new", "middle", "old", "old"));
        RemoteRestoreReceipts.deduplicateSorted(paths);
        assertEquals(Arrays.asList("new", "middle", "old"), paths);
        List<String> empty = new ArrayList<>();
        RemoteRestoreReceipts.deduplicateSorted(empty);
        assertTrue(empty.isEmpty());
    }

    @Test(expected = NullPointerException.class)
    public void missingQueryResultIsFailureNotAnEmptyReceiptStore() {
        new RemoteRestoreReceipts(Collections.singletonList("a"), keys -> null).at(0);
    }

    @Test(expected = IllegalStateException.class)
    public void unrequestedReceiptIsFailureNotEvidence() {
        new RemoteRestoreReceipts(Collections.singletonList("a"), keys ->
                Collections.singletonList(MemorySyncStateEntity.of("remote:other", 1, false))).at(0);
    }

    @Test public void noNewMemoriesIsNotClaimedWhenPartialOrCancelled() {
        assertTrue(RemoteRestoreReceipts.recoveredPrefix(0, false, false).contains("no puedo afirmar"));
        assertTrue(RemoteRestoreReceipts.recoveredPrefix(0, true, true).contains("no puedo afirmar"));
        assertTrue(RemoteRestoreReceipts.recoveredPrefix(0, true, false).startsWith("No había"));
        assertTrue(RemoteRestoreReceipts.recoveredPrefix(3, false, false).startsWith("He recuperado 3"));
    }

    @Test public void eventAcceptanceDoesNotInventNewMemories() {
        assertFalse(RemoteRestoreReceipts.countsAsMemory(false, false, false)); // raw assistant/journal or duplicate
        assertFalse(RemoteRestoreReceipts.countsAsMemory(true, true, false)); // accepted tombstone
        assertTrue(RemoteRestoreReceipts.countsAsMemory(true, false, false));
        assertTrue(RemoteRestoreReceipts.countsAsMemory(false, false, true));
    }
}
