package salve.data.db;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Transaction;

import java.util.List;
import java.util.ArrayList;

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

    /** Literal lookup: % and _ are ordinary characters, never wildcard selectors. */
    @Query("SELECT * FROM recuerdos WHERE length(:palabraClave) > 0 AND instr(lower(frase), lower(:palabraClave)) > 0 ORDER BY timestamp DESC, id DESC LIMIT max(0,min(:limite,501))")
    List<RecuerdoEntity> buscarRecientes(String palabraClave, int limite);

    default List<RecuerdoEntity> filtrarRecuerdos(String palabraClave) {
        List<RecuerdoEntity> rows = buscarRecientes(palabraClave,501);
        if (rows.size() > 500) throw new IllegalStateException("Demasiados resultados; concreta la búsqueda");
        return rows;
    }

    @Query("SELECT * FROM recuerdos ORDER BY timestamp ASC, id ASC LIMIT 1")
    RecuerdoEntity primerRecuerdo();

    @Query("SELECT COUNT(*) FROM recuerdos")
    int contarTodos();

    /** El más antiguo con fecha (los recuerdos antiguos sin fecha tienen timestamp 0 y no dicen cuándo). */
    @Query("SELECT * FROM recuerdos WHERE timestamp > 0 ORDER BY timestamp ASC, id ASC LIMIT 1")
    RecuerdoEntity primerRecuerdoFechado();

    @Query("SELECT * FROM recuerdos ORDER BY timestamp DESC, id DESC LIMIT 1")
    RecuerdoEntity ultimoRecuerdo();

    @Query("SELECT * FROM recuerdos WHERE id > :afterId AND (instr(etiquetas, :encodedTag) > 0 OR instr(etiquetas, char(92)) > 0) ORDER BY id ASC LIMIT 128")
    List<RecuerdoEntity> tagCandidates(String encodedTag, long afterId);

    /** Parse actual JSON string-list entries. No deletion based on a substring. */
    default List<RecuerdoEntity> exactTagged(String etiqueta) {
        String encoded = StoredMemoryTags.encoded(etiqueta);
        List<RecuerdoEntity> matches = new ArrayList<>();
        long after = 0;
        for (;;) {
            List<RecuerdoEntity> page = tagCandidates(encoded,after);
            if (page.isEmpty()) return matches;
            for (RecuerdoEntity row:page) {
                if (StoredMemoryTags.contains(row.etiquetas,etiqueta)) matches.add(row);
                if (matches.size()>4096) throw new IllegalStateException("Demasiados registros para operar sin revisión");
                after=row.id;
            }
        }
    }

    default RecuerdoEntity ultimoPorEtiqueta(String etiqueta) {
        RecuerdoEntity best=null;
        for(RecuerdoEntity row:exactTagged(etiqueta))
            if(best==null || row.timestamp>best.timestamp || row.timestamp==best.timestamp && row.id>best.id) best=row;
        return best;
    }

    @Query("DELETE FROM recuerdos WHERE id = :id")
    int eliminarId(int id);

    @Transaction
    default int eliminarPorEtiqueta(String etiqueta) {
        int deleted=0;
        for(RecuerdoEntity row:exactTagged(etiqueta)) deleted+=eliminarId(row.id);
        return deleted;
    }

    default List<Integer> idsPorEtiqueta(String etiqueta) {
        List<Integer> ids=new ArrayList<>();
        for(RecuerdoEntity row:exactTagged(etiqueta)) ids.add(row.id);
        return ids;
    }

    @Query("SELECT * FROM recuerdos WHERE id > :afterId AND (instr(etiquetas, 'profile:') > 0 OR instr(etiquetas, char(92)) > 0) ORDER BY id ASC LIMIT 128")
    List<RecuerdoEntity> profileCandidates(long afterId);

    default List<RecuerdoEntity> perfiles() {
        List<RecuerdoEntity> out=new ArrayList<>();
        long after=0;
        for(;;) {
            List<RecuerdoEntity> page=profileCandidates(after);
            if(page.isEmpty())break;
            for(RecuerdoEntity row:page) {
                after=row.id;
                if(StoredMemoryTags.profile(row.etiquetas))out.add(row);
                if(out.size()>4096)throw new IllegalStateException("Demasiados perfiles; no se devuelve un conjunto incompleto");
            }
        }
        out.sort(java.util.Comparator.comparingLong((RecuerdoEntity r)->r.timestamp).thenComparingInt(r->r.id));
        return out;
    }

    @Query("SELECT * FROM recuerdos WHERE timestamp = :time AND frase = :text AND id > :afterId ORDER BY id ASC LIMIT 128")
    List<RecuerdoEntity> exactCandidates(long time,String text,long afterId);

    @Query("SELECT * FROM recuerdos WHERE frase = :text AND timestamp BETWEEN :time - 5000 AND :time + 5000 AND id > :afterId ORDER BY id ASC LIMIT 128")
    List<RecuerdoEntity> nearCandidates(long time,String text,long afterId);

    @Query("SELECT * FROM recuerdos WHERE id > :afterId ORDER BY id ASC LIMIT max(0,min(:limit,512))")
    List<RecuerdoEntity> pageForCloud(long afterId, int limit);

    /** Cold history stays in Room/FTS; only the newest 50k are embedded on this phone. */
    @Query("SELECT COALESCE((SELECT id FROM recuerdos ORDER BY id DESC LIMIT 1 OFFSET 49999), 0)")
    long vectorFloor();
    @Query("SELECT * FROM recuerdos WHERE timestamp = :time LIMIT 65")
    List<RecuerdoEntity> rowsAt(long time);

    /** Recupera recuerdos concretos (por ejemplo, candidatos de la búsqueda semántica). */
    @Query("SELECT * FROM recuerdos WHERE id IN (:ids)")
    List<RecuerdoEntity> porIds(List<Integer> ids);

    @Query("SELECT * FROM recuerdos ORDER BY timestamp DESC, id DESC LIMIT max(0,min(:limit,512))")
    List<RecuerdoEntity> recientes(int limit);

    @Query("SELECT id FROM recuerdos WHERE id > :afterId ORDER BY id ASC LIMIT 512")
    List<Integer> pageIds(long afterId);

    /** Complete set or explicit failure; callers must never prune using a silently truncated set. */
    default List<Integer> todosLosIds() {
        List<Integer> out=new ArrayList<>();
        long after=0;
        for(;;) {
            List<Integer> page=pageIds(after);
            if(page.isEmpty())return out;
            out.addAll(page);
            if(out.size()>200000)throw new IllegalStateException("Índice demasiado grande para una operación completa");
            after=page.get(page.size()-1);
        }
    }

    @Query("SELECT * FROM recuerdos WHERE timestamp > :time OR (timestamp = :time AND id > :afterId) ORDER BY timestamp ASC, id ASC LIMIT 128")
    List<RecuerdoEntity> sharedFirstPage(long time,int afterId);

    @Query("SELECT * FROM recuerdos WHERE timestamp < :time OR (timestamp = :time AND id < :afterId) ORDER BY timestamp DESC, id DESC LIMIT 128")
    List<RecuerdoEntity> sharedLastPage(long time,int afterId);

    default RecuerdoEntity sharedExtreme(boolean first) {
        long time=first?Long.MIN_VALUE:Long.MAX_VALUE;
        int id=first?Integer.MIN_VALUE:Integer.MAX_VALUE;
        for(int p=0;p<1563;p++){
            List<RecuerdoEntity> page=first?sharedFirstPage(time,id):sharedLastPage(time,id);
            if(page.isEmpty())return null;
            for(RecuerdoEntity row:page){
                if(StoredMemoryTags.sharedCandidate(row.etiquetas))return row;
                time=row.timestamp;id=row.id;
            }
        }
        throw new IllegalStateException("Demasiados candidatos; búsqueda de cronología incompleta");
    }

    default RecuerdoEntity primerRecuerdoCompartido(){return sharedExtreme(true);}
    default RecuerdoEntity ultimoRecuerdoCompartido(){return sharedExtreme(false);}

    /** Expressions are built from quoted tokens; Room binds them as data. */
    @Query("SELECT recuerdos.* FROM recuerdos JOIN recuerdos_fts ON recuerdos.id = recuerdos_fts.rowid WHERE recuerdos_fts MATCH :expression AND (timestamp < :time OR (timestamp = :time AND id < :afterId)) ORDER BY timestamp DESC, id DESC LIMIT 128")
    List<RecuerdoEntity> indexPage(String expression,long time,int afterId);

    default List<RecuerdoEntity> buscarIndice(String expression,boolean personal,int limite){
        List<RecuerdoEntity> out=new ArrayList<>();
        int max=Math.max(0,Math.min(limite,512));
        if(max==0)return out;
        long time=Long.MAX_VALUE;int id=Integer.MAX_VALUE;
        for(int p=0;p<1563;p++){
            List<RecuerdoEntity> page=indexPage(expression,time,id);
            if(page.isEmpty())return out;
            for(RecuerdoEntity row:page){
                time=row.timestamp;id=row.id;
                if(!personal || StoredMemoryTags.sharedCandidate(row.etiquetas))out.add(row);
                if(out.size()==max)return out;
            }
        }
        throw new IllegalStateException("Demasiados candidatos; búsqueda personal incompleta");
    }

    @Transaction
    default void reemplazarPorEtiqueta(String etiqueta, RecuerdoEntity recuerdo) {
        if (recuerdo == null || !StoredMemoryTags.contains(recuerdo.etiquetas,etiqueta))
            throw new IllegalArgumentException("El nuevo registro no conserva su etiqueta exacta");
        eliminarPorEtiqueta(etiqueta);
        insertRecuerdo(recuerdo);
    }
}
