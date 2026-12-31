package salve.data.db;
import android.content.Context;
import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.sqlite.SQLiteConnection;
import androidx.sqlite.driver.bundled.BundledSQLiteDriver;

/** Dedicated fixture database. Never opens memoria.db, never replaces the live singleton. */
@Database(entities={RecuerdoEntity.class,ReflexionEntity.class,MisionEntity.class,PluginEntity.class,
 SyncEventEntity.class,KnowledgeNodeEntity.class,KnowledgeRelationEntity.class,MemorySyncStateEntity.class,
 ResearchTaskEntity.class,AgentControlEntity.class,AgentRunEntity.class,AgentSubscriptionEntity.class,AgentToolStatEntity.class},
 version=9,exportSchema=false)
public abstract class MemoriaFts5RehearsalDatabase extends RoomDatabase {
 public abstract RecuerdoDao recuerdoDao();
 public abstract ReflexionDao reflexionDao();
 public abstract MisionDao misionDao();
 public abstract PluginDao pluginDao();
 public abstract SyncEventDao syncEventDao();
 public abstract KnowledgeNodeDao knowledgeNodeDao();
 public abstract KnowledgeRelationDao knowledgeRelationDao();
 public abstract MemorySyncStateDao memorySyncStateDao();
 public abstract ResearchTaskDao researchTaskDao();
 public abstract AgentDao agentDao();
 public static RoomDatabase.Builder<MemoriaFts5RehearsalDatabase> fixture(Context context,String name,int fault){
  if(name==null||!name.startsWith("salve-fts5-fixture-")||!name.endsWith(".db"))throw new IllegalArgumentException("Only a fixture database");
  return Room.databaseBuilder(context.getApplicationContext(),MemoriaFts5RehearsalDatabase.class,name)
   .setDriver(new BundledSQLiteDriver()).addMigrations(MemoryMigrations.FROM_4_TO_5,MemoryMigrations.FROM_5_TO_6,MemoryMigrations.FROM_6_TO_7,MemoryMigrations.FROM_7_TO_8,Fts5SchemaRehearsal.migration(fault))
   .addCallback(new Callback(){
    @Override public void onCreate(@NonNull SQLiteConnection db){Fts5SchemaRehearsal.create(db);}
   });
 }
}
