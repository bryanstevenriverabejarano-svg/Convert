package salve.data.db;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;
import java.util.ArrayList;

@Dao
public interface MisionDao {

    @Insert
    void insert(MisionEntity mision);

    @Query("SELECT * FROM misiones WHERE id > :after ORDER BY id ASC LIMIT 128")
    List<MisionEntity> pageAfter(long after);

    /** No implicit deletion or unnoticed partial list. */
    default List<MisionEntity> getAll() {
        List<MisionEntity> out = new ArrayList<>();
        long after = 0;
        for (;;) {
            List<MisionEntity> page=pageAfter(after);
            if(page.isEmpty())return out;
            out.addAll(page);
            if(out.size()>10000)throw new IllegalStateException("Demasiados registros para una sola consulta; usa páginas");
            after=page.get(page.size()-1).id;
        }
    }

    // Podrías añadir más métodos, ej. para borrar misiones, buscar por texto, etc.
}