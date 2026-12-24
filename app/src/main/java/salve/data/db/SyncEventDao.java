package salve.data.db;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

@Dao
public interface SyncEventDao {
    @Insert
    long insert(SyncEventEntity e);

    /** Pending outbox entries. tries=-1 means synchronized and retained in the local journal. */
    @Query("SELECT * FROM sync_events WHERE tries >= 0 ORDER BY tries ASC, createdAt ASC LIMIT :limit")
    List<SyncEventEntity> getPending(int limit);

    /** Network delivery requires a local consent receipt; historical unbound entries are never uploaded. */
    @Query("SELECT e.* FROM sync_events e JOIN memory_sync_state s ON s.`key` = :prefix || CAST(e.id AS TEXT) AND s.deleted = 0 WHERE e.tries >= 0 AND e.tries < :maxTries ORDER BY e.id ASC LIMIT :limit")
    List<SyncEventEntity> getAuthorizedPending(String prefix, int maxTries, int limit);

    @Query("SELECT COUNT(*) FROM sync_events e JOIN memory_sync_state s ON s.`key` = :prefix || CAST(e.id AS TEXT) AND s.deleted = 0 WHERE e.tries >= 0 AND e.tries < :maxTries")
    int authorizedPendingCount(String prefix, int maxTries);

    @Query("SELECT COUNT(*) FROM sync_events WHERE tries >= 0")
    int unconfirmedCount();

    @Query("SELECT COUNT(*) FROM sync_events WHERE tries = -1")
    int acknowledgedCount();

    @Query("UPDATE sync_events SET tries = -1 WHERE id = :id AND tries = :expected AND EXISTS (SELECT 1 FROM memory_sync_state WHERE `key` = :receipt AND deleted = 0)")
    int markAuthorizedSynced(long id, int expected, String receipt);

    @Query("UPDATE sync_events SET tries = tries + 1 WHERE id = :id AND tries = :expected AND EXISTS (SELECT 1 FROM memory_sync_state WHERE `key` = :receipt AND deleted = 0)")
    int incAuthorizedTries(long id, int expected, String receipt);

    @Query("SELECT * FROM sync_events ORDER BY createdAt DESC LIMIT :n")
    List<SyncEventEntity> getLast(int n);

    @Query("SELECT * FROM sync_events WHERE id > :afterId ORDER BY id ASC LIMIT :limit")
    List<SyncEventEntity> pageAfter(long afterId, int limit);

    /** Kept for explicit maintenance; cloud synchronization does not delete successful entries. */
    @Delete
    void delete(SyncEventEntity e);

    @Query("UPDATE sync_events SET tries = -1 WHERE id = :id")
    void markSynced(long id);

    @Query("UPDATE sync_events SET tries = tries + 1 WHERE id = :id")
    void incTries(long id);

    @Query("SELECT COUNT(*) FROM sync_events WHERE createdAt = :createdAt AND payload = :payload")
    int countExact(long createdAt, String payload);

    @Query("DELETE FROM sync_events WHERE tries >= :maxTries")
    void purgeFailed(int maxTries);
}
