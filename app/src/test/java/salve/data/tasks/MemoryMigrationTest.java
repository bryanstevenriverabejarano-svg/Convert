package salve.data.tasks;

import android.app.Application;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import salve.data.db.MemoriaDatabase;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28, application = Application.class)
public class MemoryMigrationTest {
    private Context context;
    private MemoriaDatabase migrated;
    @Before public void setup() { context = RuntimeEnvironment.getApplication(); context.deleteDatabase("migration-test"); }
    @After public void cleanup() { if (migrated != null) migrated.close(); context.deleteDatabase("migration-test"); }
    private void legacy(int version) throws Exception {
        context.getDatabasePath("migration-test").getParentFile().mkdirs();
        try (SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath("migration-test"), null);
             InputStream input = getClass().getResourceAsStream("/salve/memory-v4.sql")) {
            assertNotNull(input);
            String sql = new String(input.readAllBytes(), StandardCharsets.UTF_8).replaceAll("(?m)^--.*$", "");
            if (version >= 6) {
                try (InputStream schema = getClass().getResourceAsStream("/salve.data.db.MemoriaDatabase/" + version + ".json")) {
                    assertNotNull(schema);
                    for (JsonElement entity : JsonParser.parseString(new String(schema.readAllBytes(), StandardCharsets.UTF_8))
                            .getAsJsonObject().getAsJsonObject("database").getAsJsonArray("entities")) {
                        String table = entity.getAsJsonObject().get("tableName").getAsString();
                        db.execSQL(entity.getAsJsonObject().get("createSql").getAsString().replace("${TABLE_NAME}", table));
                        if (entity.getAsJsonObject().has("contentSyncTriggers"))
                            for (JsonElement trigger : entity.getAsJsonObject().getAsJsonArray("contentSyncTriggers")) db.execSQL(trigger.getAsString());
                        if (entity.getAsJsonObject().has("indices"))
                            for (JsonElement index : entity.getAsJsonObject().getAsJsonArray("indices"))
                                db.execSQL(index.getAsJsonObject().get("createSql").getAsString().replace("${TABLE_NAME}", table));
                    }
                }
            } else for (String statement : sql.split(";")) if (!statement.trim().isEmpty()) db.execSQL(statement);
            db.execSQL("INSERT INTO recuerdos VALUES (7, 'Mi nombre es Bryan', 'no evaluada', 7, '[\"profile:name\"]', '0101', 1234)");
            db.execSQL("INSERT INTO misiones VALUES (8, 'Conservar mi historia')");
            db.execSQL("INSERT INTO reflexiones VALUES (9, 'nota', 'Contenido conservado', 0.2, 'curiosidad', 'declarado', 0.3, 'pendiente', 1235)");
            db.execSQL("INSERT INTO plugins VALUES (10, 'local', '1', '/private/tool', 0.4, 1236)");
            db.execSQL("INSERT INTO sync_events VALUES (11, '{\"type\":\"user_message\"}', 1237, 2)");
            db.execSQL("INSERT INTO knowledge_nodes VALUES (12, 'Salve', 'tema', 'curiosidad', 'Resumen', '[]', 1, 1238)");
            db.execSQL("INSERT INTO knowledge_nodes VALUES (13, 'Bryan', 'tema', 'curiosidad', 'Resumen', '[]', 1, 1238)");
            db.execSQL("INSERT INTO knowledge_relations VALUES (14, 12, 13, 'conecta', 0.5, 'Asociación', 1239)");
            if (version == 5) {
                db.execSQL("CREATE TABLE memory_sync_state (`key` TEXT NOT NULL, updatedAt INTEGER NOT NULL, deleted INTEGER NOT NULL, PRIMARY KEY(`key`))");
                db.execSQL("INSERT INTO memory_sync_state VALUES ('profile:residence', 9000, 1)");
            }
            if (version >= 6) {
                db.execSQL("INSERT INTO agent_control VALUES (1, 1)");
                db.execSQL("INSERT INTO agent_research_tasks VALUES ('pending', 'Tema', 'QUEUED', '', NULL, NULL, 0, 1234, 1234, 0, 0)");
            }
            db.setVersion(version);
        }
    }
    private void assertMigrated() {
        migrated = MemoriaDatabase.builder(context, "migration-test").allowMainThreadQueries().build();
        assertEquals("Mi nombre es Bryan", migrated.recuerdoDao().primerRecuerdo().frase);
        assertEquals(1234, migrated.recuerdoDao().primerRecuerdo().timestamp);
        assertEquals(7, migrated.recuerdoDao().primerRecuerdo().id);
        assertEquals(9, androidx.room.support.RoomSupportSQLite.getSupportWrapper(migrated).getVersion());
        assertEquals(7, migrated.recuerdoDao().buscarIndice("\"bryan\"", true, 4).get(0).id);
        assertEquals(2, migrated.syncEventDao().getPending(1).get(0).tries);
        for (String table : new String[]{"misiones", "reflexiones", "plugins", "knowledge_relations"})
            // The migrated database uses Room's SQLiteDriver, not an OpenHelper.Factory.
            // Execute the same read against the real driver through Room's supported wrapper.
            try (Cursor rows = androidx.room.support.RoomSupportSQLite.getSupportWrapper(migrated)
                    .query("SELECT COUNT(*) FROM " + table)) {
                assertTrue(rows.moveToFirst()); assertEquals(1, rows.getInt(0));
            }
        assertEquals("Salve", migrated.knowledgeNodeDao().findById(12).etiqueta);
    }
    @Test public void migratesHistoricalFourThroughSevenWithoutLoss() throws Exception { legacy(4); assertMigrated(); }
    @Test public void migratesExportedSixRebuildsIndexAndPreservesAgentState() throws Exception {
        legacy(6); assertMigrated();
        assertEquals(1, migrated.researchTaskDao().pendingCount());
        assertEquals(1, migrated.researchTaskDao().paused());
        assertEquals("Tema", migrated.researchTaskDao().get("pending").question);
    }
    @Test public void migratesExportedSevenPreservesIndexAndAddsAgentTables() throws Exception {
        legacy(7); assertMigrated();
        assertEquals(0, migrated.agentDao().pendingCount()); assertTrue(migrated.agentDao().subscriptions().isEmpty());
        assertTrue(migrated.agentDao().stats().isEmpty());
        assertEquals(1, migrated.researchTaskDao().paused());
        androidx.room.support.RoomSupportSQLite.getSupportWrapper(migrated).execSQL("UPDATE recuerdos SET frase='Memoria renovada' WHERE id=7");
        assertEquals(0, migrated.recuerdoDao().buscarIndice("\"bryan\"", true, 4).size());
        assertEquals(1, migrated.recuerdoDao().buscarIndice("\"renovada\"", true, 4).size());
    }
    @Test public void migratesFiveAndPreservesProfileDeletionRevision() throws Exception {
        legacy(5); assertMigrated();
        assertTrue(migrated.memorySyncStateDao().get("profile:residence").deleted);
        assertEquals(9000, migrated.memorySyncStateDao().get("profile:residence").updatedAt);
    }
    @Test public void unknownOlderVersionFailsWithoutErasingAnyRows() throws Exception {
        legacy(3); // Unsupported version marker, deliberately not claimed as a historical v3 schema.
        migrated = MemoriaDatabase.builder(context, "migration-test").allowMainThreadQueries().build();
        // The wrapper is lazy. Force the actual Room read/open; constructing the wrapper alone
        // cannot detect a missing migration and must not be mistaken for successful opening.
        assertThrows(IllegalStateException.class, () -> migrated.recuerdoDao().contarTodos());
        migrated.close(); migrated = null;
        try (SQLiteDatabase original = SQLiteDatabase.openDatabase(context.getDatabasePath("migration-test").getPath(), null, SQLiteDatabase.OPEN_READONLY);
             Cursor rows = original.rawQuery("SELECT frase FROM recuerdos WHERE id = 7", null)) {
            assertEquals(3, original.getVersion()); assertTrue(rows.moveToFirst()); assertEquals("Mi nombre es Bryan", rows.getString(0));
        }
    }
    @Test public void freshInstallCanOpenAllNewTables() {
        migrated = MemoriaDatabase.builder(context, "migration-test").allowMainThreadQueries().build();
        assertEquals(0, migrated.researchTaskDao().pendingCount()); assertEquals(0, migrated.researchTaskDao().paused());
    }
}
