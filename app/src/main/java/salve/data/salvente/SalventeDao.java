package salve.data.salvente;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import java.util.List;

@Dao
public interface SalventeDao {
    @Insert(onConflict = OnConflictStrategy.ABORT) void insert(SalventeProfileEntity profile);
    @Query("SELECT * FROM salvente_profiles WHERE state != 'RETIRADO' ORDER BY created_at") List<SalventeProfileEntity> all();
    @Query("SELECT * FROM salvente_profiles WHERE id = :id AND state != 'RETIRADO'") SalventeProfileEntity get(String id);
    @Query("SELECT name FROM salvente_profiles WHERE state != 'RETIRADO' ORDER BY created_at") List<String> names();
    @Query("SELECT COUNT(*) FROM salvente_profiles WHERE id = :id") int countId(String id);
    @Query("UPDATE salvente_profiles SET state = :state, updated_at = :now WHERE id = :id AND state IN ('ACTIVO','PAUSADO')") int setState(String id, String state, long now);
    @Query("SELECT state FROM salvente_profiles WHERE id = :id") String state(String id);
    @Query("UPDATE salvente_profiles SET state = 'RETIRANDO', updated_at = :now WHERE id = :id AND state != 'RETIRADO'")
    int beginRetire(String id, long now);
    // Keep only an opaque retired ID, not the profile or its content; old IDs cannot be admitted again.
    @Query("UPDATE salvente_profiles SET state = 'RETIRADO', name = '', name_key = id, species = '', purpose = '', greeting = '', traits = '{}', capabilities = '[]', origin = '', created_at = 0, updated_at = :now WHERE id = :id AND state = 'RETIRANDO'")
    int finishRetire(String id, long now);

    @Insert void insertMemory(SalventeMemoryEntity memory);
    @Insert void insertMemories(List<SalventeMemoryEntity> memories);
    @Query("DELETE FROM salvente_memories WHERE salvente_id = :id") int deleteMemories(String id);
    @Query("SELECT * FROM salvente_memories WHERE salvente_id = :id ORDER BY created_at DESC, id DESC LIMIT :limit")
    List<SalventeMemoryEntity> memories(String id, int limit);
    @Query("SELECT COUNT(*) FROM salvente_memories WHERE salvente_id = :id") int memoryCount(String id);
    @Query("DELETE FROM salvente_memories WHERE salvente_id = :id AND id NOT IN "
            + "(SELECT id FROM salvente_memories WHERE salvente_id = :id ORDER BY created_at DESC, id DESC LIMIT :keep)")
    int trimMemories(String id, int keep);
}
