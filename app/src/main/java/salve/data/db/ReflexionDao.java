package salve.data.db;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;
import java.util.ArrayList;

@Dao
public interface ReflexionDao {
    @Insert
    void insertReflexion(ReflexionEntity reflexion);

    @Query("SELECT * FROM reflexiones WHERE id > :after ORDER BY id ASC LIMIT 128")
    List<ReflexionEntity> pageAfter(long after);

    /** No implicit deletion or unnoticed partial list. */
    default List<ReflexionEntity> getAllReflexiones() {
        List<ReflexionEntity> out = new ArrayList<>();
        long after = 0;
        for (;;) {
            List<ReflexionEntity> page=pageAfter(after);
            if(page.isEmpty())return out;
            out.addAll(page);
            if(out.size()>10000)throw new IllegalStateException("Demasiados registros para una sola consulta; usa páginas");
            after=page.get(page.size()-1).id;
        }
    }
}