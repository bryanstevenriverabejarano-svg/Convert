package salve.data.db;

import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.sqlite.SQLiteConnection;
import androidx.sqlite.SQLiteStatement;

/** Only migrations backed by known schemas. Unknown versions are never erased. */
public final class MemoryMigrations {
    private MemoryMigrations() { }
    private static Migration migration(int from,int to,String... sql) {
        return new Migration(from,to) {
            @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
                for(String statement:sql)db.execSQL(statement);
            }
            @Override public void migrate(@NonNull SQLiteConnection db) {
                for(String statement:sql)try(SQLiteStatement prepared=db.prepare(statement)){prepared.step();}
            }
        };
    }
    public static final Migration FROM_4_TO_5 = migration(4,5,
        "CREATE TABLE IF NOT EXISTS memory_sync_state (`key` TEXT NOT NULL, updatedAt INTEGER NOT NULL, deleted INTEGER NOT NULL, PRIMARY KEY(`key`))");
    public static final Migration FROM_5_TO_6 = migration(5,6,
        "CREATE TABLE IF NOT EXISTS agent_research_tasks (id TEXT NOT NULL, question TEXT NOT NULL, status TEXT NOT NULL, owner TEXT NOT NULL, receipt TEXT, error TEXT, attempts INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, leaseUntil INTEGER NOT NULL, nextAttemptAt INTEGER NOT NULL, PRIMARY KEY(id))",
        "CREATE TABLE IF NOT EXISTS agent_control (id INTEGER NOT NULL, paused INTEGER NOT NULL, PRIMARY KEY(id))");
    public static final Migration FROM_6_TO_7 = migration(6,7,
        "CREATE VIRTUAL TABLE IF NOT EXISTS `recuerdos_fts` USING FTS4(`frase` TEXT, tokenize=unicode61, content=`recuerdos`)",
        "INSERT INTO recuerdos_fts(recuerdos_fts) VALUES ('rebuild')");
    public static final Migration FROM_7_TO_8 = migration(7,8,
        "CREATE TABLE IF NOT EXISTS agent_runs (id TEXT NOT NULL, status TEXT NOT NULL, owner TEXT NOT NULL, journal TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, leaseUntil INTEGER NOT NULL, PRIMARY KEY(id))",
        "CREATE TABLE IF NOT EXISTS agent_subscriptions (id TEXT NOT NULL, goal TEXT NOT NULL, event TEXT NOT NULL, bridge TEXT NOT NULL, enabled INTEGER NOT NULL, intervalMs INTEGER NOT NULL, nextAt INTEGER NOT NULL, PRIMARY KEY(id))",
        "CREATE TABLE IF NOT EXISTS agent_tool_stats (tool TEXT NOT NULL, successes INTEGER NOT NULL, failures INTEGER NOT NULL, elapsedMs INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(tool))");
}
