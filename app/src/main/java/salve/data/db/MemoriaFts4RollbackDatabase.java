package salve.data.db;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

/**
 * MemoriaFts4RollbackDatabase.java
 *
 * Base de datos Room que gestiona entidades de:
 *  - Recuerdos de largo plazo.
 *  - Reflexiones generadas en el ciclo de sueño.
 *  - Misiones estáticas y dinámicas.
 *  - Plugins dinámicos cargados y persistidos.
 *  - Eventos de sincronización pendientes (offline-first).
 */
@Database(
        entities = {
                RecuerdoEntity.class,           // Recuerdos persistidos
                RecuerdoSearchEntity.class,     // Índice derivado, sin otra copia del texto
                ReflexionEntity.class,          // Reflexiones generadas
                MisionEntity.class,             // Misiones estáticas/dinámicas
                PluginEntity.class,             // Plugins dinámicos descubiertos
                SyncEventEntity.class,          // Eventos pendientes de sincronizar
                KnowledgeNodeEntity.class,      // Nodos del grafo de conocimiento vivo
                KnowledgeRelationEntity.class,  // Relaciones del grafo
                MemorySyncStateEntity.class,
                ResearchTaskEntity.class,
                AgentControlEntity.class,
                AgentRunEntity.class, AgentSubscriptionEntity.class, AgentToolStatEntity.class
        },
        version = 8,
        exportSchema = false
)
public abstract class MemoriaFts4RollbackDatabase extends RoomDatabase {

    /** DAO para operaciones sobre RecuerdoEntity. */
    public abstract RecuerdoDao recuerdoDao();

    /** DAO para operaciones sobre ReflexionEntity. */
    public abstract ReflexionDao reflexionDao();

    /** DAO para operaciones sobre MisionEntity. */
    public abstract MisionDao misionDao();

    /** DAO para operaciones sobre PluginEntity. */
    public abstract PluginDao pluginDao();

    /** DAO para eventos de sincronización pendientes (offline-first). */
    public abstract SyncEventDao syncEventDao();

    /** DAO para nodos del grafo de conocimiento. */
    public abstract KnowledgeNodeDao knowledgeNodeDao();

    /** DAO para relaciones del grafo de conocimiento. */
    public abstract KnowledgeRelationDao knowledgeRelationDao();

    public abstract MemorySyncStateDao memorySyncStateDao();

    public abstract ResearchTaskDao researchTaskDao();
    public abstract AgentDao agentDao();

    public static RoomDatabase.Builder<MemoriaFts4RollbackDatabase> builder(Context context,String name){
        if(name==null||!name.startsWith("salve-fts5-fixture-")||!name.endsWith(".db"))throw new IllegalArgumentException("Only a fixture database");
        return Room.databaseBuilder(context.getApplicationContext(),MemoriaFts4RollbackDatabase.class,name)
                .addMigrations(MemoryMigrations.FROM_4_TO_5,MemoryMigrations.FROM_5_TO_6,MemoryMigrations.FROM_6_TO_7,MemoryMigrations.FROM_7_TO_8);
    }
}
