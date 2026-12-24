package salve.data.db;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Transaction;
import java.util.ArrayList;
import java.util.List;

/** Metadata registry only: a row or score never grants permission to load executable code. */
@Dao
public interface PluginDao {
    @Insert(onConflict=OnConflictStrategy.ABORT)
    long insertMetadata(PluginEntity plugin);

    @Query("SELECT * FROM plugins WHERE name = :name AND version = :version ORDER BY id ASC LIMIT 2")
    List<PluginEntity> matchingIdentity(String name,String version);

    /** No silent replacement or choosing by score/path. Existing conflicting rows stay visible. */
    @Transaction
    default long insertPlugin(PluginEntity plugin) {
        if(plugin==null || plugin.id!=0 || plugin.name==null || plugin.name.trim().isEmpty() ||
                plugin.name.length()>128 || plugin.version==null || plugin.version.trim().isEmpty() ||
                plugin.version.length()>128 || plugin.filePath==null || plugin.filePath.length()>1024 ||
                !Double.isFinite(plugin.score))throw new IllegalArgumentException("Metadatos de complemento inválidos");
        List<PluginEntity> matches=matchingIdentity(plugin.name,plugin.version);
        if(matches.size()==1 && java.util.Objects.equals(matches.get(0).filePath,plugin.filePath))
            return matches.get(0).id;
        if(!matches.isEmpty())throw new IllegalStateException("Identidad de complemento ambigua; requiere revisión");
        return insertMetadata(plugin);
    }

    @Query("SELECT * FROM plugins WHERE id > :after ORDER BY id ASC LIMIT 128")
    List<PluginEntity> pagePlugins(long after);

    default List<PluginEntity> getAllPlugins() {
        List<PluginEntity> out=new ArrayList<>();long after=0;
        for(;;){
            List<PluginEntity> page=pagePlugins(after);if(page.isEmpty())return out;
            out.addAll(page);
            if(out.size()>4096)throw new IllegalStateException("Inventario demasiado grande para una operación completa");
            after=page.get(page.size()-1).id;
        }
    }

    @Query("SELECT id FROM plugins WHERE name = :name ORDER BY id ASC LIMIT 2")
    List<Integer> idsNamed(String name);

    @Query("DELETE FROM plugins WHERE id = :id")
    int deletePluginById(int id);

    /** Ambiguity is a conflict, not permission to delete all homonyms. */
    @Transaction
    default void deletePlugin(String name) {
        List<Integer> ids=idsNamed(name);
        if(ids.size()>1)throw new IllegalStateException("Selecciona el ID exacto del complemento");
        if(ids.size()==1)deletePluginById(ids.get(0));
    }

    /** Explicit maintenance at the authorized caller only; no automatic cleanup. */
    @Query("DELETE FROM plugins")
    void deleteAllPlugins();
}
