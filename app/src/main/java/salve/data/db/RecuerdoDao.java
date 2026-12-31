package salve.data.db;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Transaction;

import java.util.List;

/**
 * DAO para la entidad RecuerdoEntity.
 * Proporciona métodos para insertar y consultar recuerdos.
 */
@Dao
public interface RecuerdoDao {

    /**
     * Inserta un nuevo recuerdo en la base de datos.
     *
     * @param recuerdo la entidad RecuerdoEntity a insertar.
     */
    @Insert
    void insertRecuerdo(RecuerdoEntity recuerdo);

    /**
     * Recupera todos los recuerdos cuya frase contenga la palabraClave indicada.
     *
     * @param palabraClave fragmento de texto a buscar dentro de la columna 'frase'.
     * @return lista de entidades RecuerdoEntity que cumplan el criterio.
     */
    @Query("SELECT * FROM recuerdos WHERE frase LIKE '%' || :palabraClave || '%'")
    List<RecuerdoEntity> filtrarRecuerdos(String palabraClave);

    @Query("SELECT * FROM recuerdos WHERE frase LIKE '%' || :palabraClave || '%' ORDER BY timestamp DESC, id DESC LIMIT :limite")
    List<RecuerdoEntity> buscarRecientes(String palabraClave, int limite);

    @Query("SELECT * FROM recuerdos ORDER BY timestamp ASC, id ASC LIMIT 1")
    RecuerdoEntity primerRecuerdo();

    @Query("SELECT COUNT(*) FROM recuerdos")
    int contarTodos();

    /** El más antiguo con fecha (los recuerdos antiguos sin fecha tienen timestamp 0 y no dicen cuándo). */
    @Query("SELECT * FROM recuerdos WHERE timestamp > 0 ORDER BY timestamp ASC, id ASC LIMIT 1")
    RecuerdoEntity primerRecuerdoFechado();

    @Query("SELECT * FROM recuerdos ORDER BY timestamp DESC, id DESC LIMIT 1")
    RecuerdoEntity ultimoRecuerdo();

    /** Exact JSON tag boundaries avoid matching profile:name_extra for profile:name. */
    @Query("SELECT * FROM recuerdos WHERE instr(etiquetas, '\"' || :etiqueta || '\"') > 0 ORDER BY timestamp DESC, id DESC LIMIT 1")
    RecuerdoEntity ultimoPorEtiqueta(String etiqueta);

    @Query("DELETE FROM recuerdos WHERE instr(etiquetas, '\"' || :etiqueta || '\"') > 0")
    int eliminarPorEtiqueta(String etiqueta);

    /** Explicit profile tombstones revoke older canonical-profile archives, never raw chat. */
    @Query("SELECT id FROM recuerdos WHERE timestamp <= :time AND instr(etiquetas, '\"' || :tag || '\"') > 0")
    List<Integer> historicalProfileIdsUntil(String tag, long time);

    @Query("DELETE FROM recuerdos WHERE timestamp <= :time AND instr(etiquetas, '\"' || :tag || '\"') > 0")
    int deleteHistoricalProfileUntil(String tag, long time);


    /** IDs exactos antes del borrado: conectar citas y vectores, sin escanear memoria no restaurada. */
    @Query("SELECT id FROM recuerdos WHERE instr(etiquetas, '\"' || :etiqueta || '\"') > 0")
    List<Integer> idsPorEtiqueta(String etiqueta);

    @Query("SELECT COUNT(*) FROM recuerdos WHERE timestamp = :time AND frase = :text")
    int countExact(long time, String text);

    /** New explicit sources deduplicate by episode, modality and source role, not time alone. */
    @Query("SELECT COUNT(*) FROM recuerdos WHERE timestamp = :time AND frase = :text "
            + "AND instr(etiquetas, '\"' || :episode || '\"') > 0 "
            + "AND instr(etiquetas, '\"' || :modality || '\"') > 0 "
            + "AND instr(etiquetas, '\"' || :source || '\"') > 0")
    int countExactEpisode(long time, String text, String episode, String modality, String source);


    @Query("SELECT COUNT(*) FROM recuerdos WHERE frase = :text AND timestamp BETWEEN :time - 5000 AND :time + 5000 AND (etiquetas IS NULL OR (instr(etiquetas, '\"memoria_manual\"') = 0 AND instr(etiquetas, '\"memoria_auto\"') = 0))")
    int canonicalNear(long time, String text);

    @Query("DELETE FROM recuerdos WHERE frase = :text AND timestamp BETWEEN :time - 5000 AND :time + 5000 AND (instr(etiquetas, '\"memoria_manual\"') > 0 OR instr(etiquetas, '\"memoria_auto\"') > 0) AND (instr(etiquetas, '\"pcloud\"') > 0 OR instr(etiquetas, '\"diario_local\"') > 0)")
    int deleteLegacyCopies(long time, String text);

    @Query("SELECT * FROM recuerdos WHERE etiquetas LIKE '%profile:%' ORDER BY timestamp ASC")
    List<RecuerdoEntity> perfiles();

    @Query("SELECT * FROM recuerdos WHERE id > :afterId ORDER BY id ASC LIMIT :limit")
    List<RecuerdoEntity> pageForCloud(long afterId, int limit);
    /** Minimal full-snapshot projection for transient owner-verified lexical search. */
    @Query("SELECT id, frase, timestamp, etiquetas FROM recuerdos WHERE id > :afterId ORDER BY id ASC LIMIT :limit")
    List<RecuerdoLexicalRow> pageForLexicalIndex(long afterId,int limit);

    /** Recupera recuerdos concretos (por ejemplo, candidatos de la búsqueda semántica). */
    @Query("SELECT * FROM recuerdos WHERE id IN (:ids)")
    List<RecuerdoEntity> porIds(List<Integer> ids);

    @Query("SELECT * FROM recuerdos ORDER BY timestamp DESC, id DESC LIMIT :limit")
    List<RecuerdoEntity> recientes(int limit);

    @Query("SELECT id FROM recuerdos")
    List<Integer> todosLosIds();

    @Query("SELECT * FROM recuerdos WHERE (etiquetas IS NULL OR (instr(etiquetas, '\"manifiesto\"') = 0 AND instr(etiquetas, '\"identidad_creativa\"') = 0 AND instr(etiquetas, '\"investigacion_publica\"') = 0 AND instr(etiquetas, '\"fuentes_externas\"') = 0 AND instr(etiquetas, '\"sintesis_agente\"') = 0)) ORDER BY timestamp ASC, id ASC LIMIT 1")
    RecuerdoEntity primerRecuerdoCompartido();

    @Query("SELECT * FROM recuerdos WHERE (etiquetas IS NULL OR (instr(etiquetas, '\"manifiesto\"') = 0 AND instr(etiquetas, '\"identidad_creativa\"') = 0 AND instr(etiquetas, '\"investigacion_publica\"') = 0 AND instr(etiquetas, '\"fuentes_externas\"') = 0 AND instr(etiquetas, '\"sintesis_agente\"') = 0)) ORDER BY timestamp DESC, id DESC LIMIT 1")
    RecuerdoEntity ultimoRecuerdoCompartido();

    /** Expressions are built from quoted tokens; Room binds them as data. */
    @Query("SELECT recuerdos.* FROM recuerdos JOIN recuerdos_fts ON recuerdos.id = recuerdos_fts.rowid WHERE recuerdos_fts MATCH :expression AND (:personal = 0 OR (etiquetas IS NULL OR (instr(etiquetas, '\"manifiesto\"') = 0 AND instr(etiquetas, '\"identidad_creativa\"') = 0 AND instr(etiquetas, '\"investigacion_publica\"') = 0 AND instr(etiquetas, '\"fuentes_externas\"') = 0 AND instr(etiquetas, '\"sintesis_agente\"') = 0))) ORDER BY timestamp DESC, id DESC LIMIT :limite")
    List<RecuerdoEntity> buscarIndice(String expression, boolean personal, int limite);

    /** Same authorization/source filter, but admit older dated matches before ranking. */
    @Query("SELECT recuerdos.* FROM recuerdos JOIN recuerdos_fts ON recuerdos.id = recuerdos_fts.rowid WHERE recuerdos_fts MATCH :expression AND (:personal = 0 OR (etiquetas IS NULL OR (instr(etiquetas, '\"manifiesto\"') = 0 AND instr(etiquetas, '\"identidad_creativa\"') = 0 AND instr(etiquetas, '\"investigacion_publica\"') = 0 AND instr(etiquetas, '\"fuentes_externas\"') = 0 AND instr(etiquetas, '\"sintesis_agente\"') = 0))) ORDER BY CASE WHEN timestamp > 0 THEN 0 ELSE 1 END, timestamp ASC, id ASC LIMIT :limite")
    List<RecuerdoEntity> buscarIndiceAntiguos(String expression, boolean personal, int limite);

    @Transaction
    default void reemplazarPorEtiqueta(String etiqueta, RecuerdoEntity recuerdo) {
        eliminarPorEtiqueta(etiqueta);
        insertRecuerdo(recuerdo);
    }

    // The map's graph is a bounded visual sample. The explorer reads the entire local catalog
    // through SQLite, using the existing FTS4 index and a stable (timestamp,id) keyset.
    // The max ID freezes insertions for this traversal; a new search refreshes it.
    String BROWSE_FILTER = " id <= :maxId AND (:dated = 0 OR (timestamp >= :fromTime AND timestamp < :toTime))"
            + " AND (:hasText = 0 OR id IN (SELECT rowid FROM recuerdos_fts WHERE recuerdos_fts MATCH :expression))";
    String BROWSE_COLUMNS = "SELECT * FROM recuerdos WHERE" + BROWSE_FILTER;

    @Query("SELECT COALESCE(MAX(id), 0) FROM recuerdos")
    int explorerMaxId();

    @Query("SELECT COUNT(*) FROM recuerdos WHERE" + BROWSE_FILTER)
    int explorerCount(int maxId, boolean dated, long fromTime, long toTime, boolean hasText, String expression);

    @Query(BROWSE_COLUMNS + " ORDER BY timestamp DESC, id DESC LIMIT 1")
    RecuerdoEntity explorerFirst(int maxId, boolean dated, long fromTime, long toTime, boolean hasText, String expression);

    @Query(BROWSE_COLUMNS + " ORDER BY timestamp ASC, id ASC LIMIT 1")
    RecuerdoEntity explorerLast(int maxId, boolean dated, long fromTime, long toTime, boolean hasText, String expression);

    @Query(BROWSE_COLUMNS + " AND (timestamp < :at OR (timestamp = :at AND id < :cursorId))"
            + " ORDER BY timestamp DESC, id DESC LIMIT 1")
    RecuerdoEntity explorerNext(int maxId, boolean dated, long fromTime, long toTime, boolean hasText,
                                String expression, long at, int cursorId);

    @Query(BROWSE_COLUMNS + " AND (timestamp > :at OR (timestamp = :at AND id > :cursorId))"
            + " ORDER BY timestamp ASC, id ASC LIMIT 1")
    RecuerdoEntity explorerPrevious(int maxId, boolean dated, long fromTime, long toTime, boolean hasText,
                                    String expression, long at, int cursorId);

    @Query(BROWSE_COLUMNS + " AND id = :cursorId LIMIT 1")
    RecuerdoEntity explorerCurrent(int maxId, boolean dated, long fromTime, long toTime, boolean hasText,
                                   String expression, int cursorId);

    @Query("SELECT COUNT(*) FROM recuerdos WHERE" + BROWSE_FILTER
            + " AND (timestamp > :at OR (timestamp = :at AND id > :cursorId))")
    int explorerCountNewer(int maxId, boolean dated, long fromTime, long toTime, boolean hasText,
                           String expression, long at, int cursorId);
}
