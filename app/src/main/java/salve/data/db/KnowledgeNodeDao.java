package salve.data.db;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface KnowledgeNodeDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    long insert(KnowledgeNodeEntity entity);

    @Update
    void update(KnowledgeNodeEntity entity);

    @Query("SELECT * FROM knowledge_nodes WHERE etiqueta = :label LIMIT 1")
    KnowledgeNodeEntity findByEtiqueta(String label);

    @Query("SELECT * FROM knowledge_nodes ORDER BY relevanciaCreativa DESC, creadoEn DESC LIMIT max(0,min(:limit,500))")
    List<KnowledgeNodeEntity> fetchMasRelevantes(int limit);

    @Query("SELECT * FROM knowledge_nodes WHERE tipo = :tipo ORDER BY creadoEn DESC LIMIT max(0,min(:limit,500))")
    List<KnowledgeNodeEntity> fetchPorTipo(String tipo, int limit);

    @Query("SELECT * FROM knowledge_nodes WHERE id = :id LIMIT 1")
    KnowledgeNodeEntity findById(long id);

    @Query("SELECT * FROM knowledge_nodes WHERE length(:texto) > 0 AND (instr(lower(etiqueta), lower(:texto)) > 0 OR instr(lower(resumen), lower(:texto)) > 0 OR instr(lower(etiquetasSerializadas), lower(:texto)) > 0) ORDER BY relevanciaCreativa DESC, creadoEn DESC, id ASC LIMIT max(0,min(:limit,500))")
    List<KnowledgeNodeEntity> buscarPorTexto(String texto, int limit);

    @Query("UPDATE knowledge_nodes SET relevanciaCreativa = max(-1000,min(1000,relevanciaCreativa + :delta)) WHERE id = :nodeId")
    void incrementarRelevancia(long nodeId, int delta);
    @Query("DELETE FROM knowledge_nodes WHERE id=:nodeId AND tipo='persona_confirmada' AND substr(etiqueta,1,length('persona_confirmada:'))='persona_confirmada:' AND NOT EXISTS(SELECT 1 FROM knowledge_relations WHERE origenId=:nodeId OR destinoId=:nodeId)")
    int deleteOrphanVisualPerson(long nodeId);
}
