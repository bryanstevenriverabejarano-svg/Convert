package salve.core.memory;

import android.content.Context;
import androidx.room.Room;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.time.LocalDate;
import java.time.ZoneId;
import salve.data.db.MemoriaDatabase;
import salve.data.db.RecuerdoEntity;
import static org.junit.Assert.*;

/** Synthetic local DB. Never reads the owner's actual records. */
@RunWith(AndroidJUnit4.class)
public class MemoryExplorerRepositoryTest {
    private static void insert(MemoriaDatabase db, String text, long timestamp, String tags) {
        RecuerdoEntity row = new RecuerdoEntity();
        row.frase = text; row.timestamp = timestamp; row.etiquetas = tags;
        db.recuerdoDao().insertRecuerdo(row);
    }
    @Test public void browsesAllAndOldFtsMatchesWithStableCursor() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        MemoriaDatabase db = Room.inMemoryDatabaseBuilder(context, MemoriaDatabase.class).build();
        try {
            ZoneId zone = ZoneId.of("Europe/Madrid");
            LocalDate day = LocalDate.of(2026, 12, 28);
            MemoryExplorerQuery date = new MemoryExplorerQuery("", day, zone);
            db.runInTransaction(() -> {
                insert(db, "Nouclau: llave de cobre", date.from, "[\"pcloud\"]");
                insert(db, "Nouclau: capítulo de cobre", date.from, "[\"ficcion\"]");
                insert(db, "Nouclau: fuera del día", date.to, "[]");
                insert(db, "Sin fecha", 0, "[]");
                for (int i=0; i<450; i++) insert(db, "Otro recuerdo " + i, date.from + i + 1, "[]");
            });
            MemoryExplorerRepository repo = new MemoryExplorerRepository(db);
            MemoryExplorerQuery all = new MemoryExplorerQuery("", null, zone);
            MemoryExplorerRepository.Page p = repo.load(all, null, MemoryExplorerRepository.Move.SEARCH);
            assertEquals(454, p.total); assertEquals(1, p.position);
            p = repo.load(all, p, MemoryExplorerRepository.Move.LAST);
            assertEquals(454, p.position); assertEquals(0, p.row.timestamp);
            MemoryExplorerQuery filter = new MemoryExplorerQuery("Nouclau cobre", day, zone);
            p = repo.load(filter, null, MemoryExplorerRepository.Move.SEARCH);
            assertEquals(2, p.total); assertEquals(2, p.row.id);
            p = repo.load(filter, p, MemoryExplorerRepository.Move.NEXT);
            assertEquals(2, p.position); assertEquals(1, p.row.id);
            assertTrue(MemoryProvenance.hasTag(p.row, "pcloud"));
            p = repo.load(filter, p, MemoryExplorerRepository.Move.NEXT);
            assertTrue(p.boundary); assertEquals(1, p.row.id);
            insert(db, "Nouclau cobre nuevo", date.from, "[]");
            p = repo.load(filter, p, MemoryExplorerRepository.Move.PREVIOUS);
            assertEquals(2, p.total); assertEquals(2, p.row.id);
            p = repo.load(filter, null, MemoryExplorerRepository.Move.SEARCH);
            assertEquals(3, p.total); assertTrue(p.row.id > 454);
            db.recuerdoDao().eliminarPorEtiqueta("ficcion");
            p = repo.load(filter, p, MemoryExplorerRepository.Move.NEXT);
            assertEquals(2, p.total); assertEquals(1, p.row.id);
            assertEquals(2, p.position);
        } finally { db.close(); }
    }
}
