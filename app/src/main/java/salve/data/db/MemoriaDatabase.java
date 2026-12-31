package salve.data.db;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.annotation.NonNull;
import androidx.sqlite.SQLiteConnection;
import androidx.sqlite.driver.bundled.BundledSQLiteDriver;

/**
 * MemoriaDatabase.java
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
        version = 9,
        exportSchema = true
)
public abstract class MemoriaDatabase extends RoomDatabase {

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

    // ============================================================
    // SINGLETON
    // ============================================================
    private static volatile MemoriaDatabase INSTANCE;

    /** A single canonical FTS5 external-content index, with migration and fail-closed validation. */
    private static RoomDatabase.Builder<MemoriaDatabase> configure(RoomDatabase.Builder<MemoriaDatabase> builder){
        return builder.setDriver(new BundledSQLiteDriver())
          .addMigrations(MemoryMigrations.FROM_4_TO_5,MemoryMigrations.FROM_5_TO_6,
            MemoryMigrations.FROM_6_TO_7,MemoryMigrations.FROM_7_TO_8,Fts5SchemaRehearsal.migration(-1))
          .addCallback(new Callback(){
            @Override public void onCreate(@NonNull SQLiteConnection db){Fts5SchemaRehearsal.create(db);}
            @Override public void onOpen(@NonNull SQLiteConnection db){Fts5SchemaGuard.verify(db);}
          });
    }
    public static RoomDatabase.Builder<MemoriaDatabase> builder(Context context,String name){
        return configure(Room.databaseBuilder(context.getApplicationContext(),MemoriaDatabase.class,name));
    }
    public static RoomDatabase.Builder<MemoriaDatabase> inMemoryBuilder(Context context){
        return configure(Room.inMemoryDatabaseBuilder(context.getApplicationContext(),MemoriaDatabase.class));
    }

    public static MemoriaDatabase getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (MemoriaDatabase.class) {
                if (INSTANCE == null) {
                    INSTANCE = builder(context, "memoria.db").build();
                }
            }
        }
        return INSTANCE;
    }
}
