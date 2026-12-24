package salve.data.db;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface KnowledgeRelationDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    long insertNew(KnowledgeRelationEntity entity);

    /** No replacement of an existing edge, and no inferred weight outside its domain. */
    default long insert(KnowledgeRelationEntity entity) {
        if (entity == null || entity.origenId <= 0 || entity.destinoId <= 0 ||
                !Double.isFinite(entity.peso) || entity.peso < 0 || entity.peso > 1)
            throw new IllegalArgumentException("Relación inválida");
        return insertNew(entity);
    }

    @Query("SELECT * FROM knowledge_relations WHERE origenId = :nodeId ORDER BY creadoEn DESC LIMIT max(0,min(:limit,500))")
    List<KnowledgeRelationEntity> relacionesDesde(long nodeId, int limit);

    @Query("SELECT * FROM knowledge_relations ORDER BY creadoEn DESC LIMIT max(0,min(:limit,500))")
    List<KnowledgeRelationEntity> recientes(int limit);

    /** One-hop traversal includes incoming links as well as outgoing links. */
    @Query("SELECT * FROM knowledge_relations WHERE origenId = :nodeId OR destinoId = :nodeId ORDER BY peso DESC, creadoEn DESC, id ASC LIMIT max(0,min(:limit,500))")
    List<KnowledgeRelationEntity> relacionesDeNodo(long nodeId, int limit);

    @Query("DELETE FROM knowledge_relations WHERE destinoId = :photoId AND tipoRelacion = :type")
    void deleteVisualIdentity(long photoId, String type);
    @Query("SELECT origenId FROM knowledge_relations WHERE destinoId=:photoId AND tipoRelacion=:type")
    List<Long> visualIdentityOwners(long photoId,String type);
}
