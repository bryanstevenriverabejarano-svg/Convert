package salve.data.sync;

import android.app.Application;
import android.content.Context;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import salve.data.db.MemoriaDatabase;
import salve.data.db.MemorySyncStateEntity;
import static org.junit.Assert.*;

/** Exercises actual Room SQL and reload without a pCloud account or network. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28, application = Application.class)
public class RemoteRestoreReceiptsRoomTest {
    private static final String DB = "restore-receipt-window-test";
    private Context context;
    private MemoriaDatabase db;

    @Before public void setup() {
        context = RuntimeEnvironment.getApplication();
        context.deleteDatabase(DB);
        open();
    }

    private void open() {
        db = MemoriaDatabase.builder(context, DB).allowMainThreadQueries().build();
    }

    @After public void cleanup() {
        if (db != null) db.close();
        context.deleteDatabase(DB);
    }

    @Test public void actualRoomPagesDistinguishAbsentRejectedAndVerifiedAfterReopen() {
        List<String> paths = new ArrayList<>();
        for (int i = 301; i > 0; i--) paths.add("/Salve/events/" + i + "-1.json");
        db.runInTransaction(() -> {
            for (int i = 0; i < paths.size(); i++) {
                if (i == 300 || i == 127) continue;
                db.memorySyncStateDao().put(MemorySyncStateEntity.of("remote:" + paths.get(i), 301L - i, i == 128));
            }
            // The profile namespace is independent of remote event receipts.
            db.memorySyncStateDao().put(MemorySyncStateEntity.of("profile:name", 900, true));
        });
        db.close();
        open();
        AtomicInteger queries = new AtomicInteger();
        RemoteRestoreReceipts receipts = new RemoteRestoreReceipts(paths, keys -> {
            assertTrue(keys.size() <= RemoteRestoreReceipts.WINDOW);
            queries.incrementAndGet();
            return db.memorySyncStateDao().getMany(keys);
        });
        int missing = 0, rejected = 0, verified = 0;
        for (int i = 0; i < paths.size(); i++) {
            MemorySyncStateEntity receipt = receipts.at(i);
            if (receipt == null) missing++;
            else if (receipt.deleted) rejected++;
            else verified++;
        }
        assertEquals(2, missing);
        assertEquals(1, rejected);
        assertEquals(298, verified);
        assertEquals(3, queries.get());
        assertTrue(db.memorySyncStateDao().get("profile:name").deleted);
    }
}
