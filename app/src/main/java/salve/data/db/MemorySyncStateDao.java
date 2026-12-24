package salve.data.db;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

@Dao
public interface MemorySyncStateDao {
    @Query("SELECT * FROM memory_sync_state WHERE `key` = :key LIMIT 1")
    MemorySyncStateEntity get(String key);
    @Query("SELECT * FROM memory_sync_state WHERE deleted = 1 AND `key` LIKE 'profile:%'")
    java.util.List<MemorySyncStateEntity> deletedProfiles();
    @Query("SELECT * FROM memory_sync_state WHERE `key` LIKE 'revoke_v1:%' ORDER BY updatedAt LIMIT 24")
    java.util.List<MemorySyncStateEntity> pendingRevocations();
    @Query("DELETE FROM memory_sync_state WHERE `key` = :key")
    void remove(String key);
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void put(MemorySyncStateEntity state);
}
