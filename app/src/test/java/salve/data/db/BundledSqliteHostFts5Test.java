package salve.data.db;

import androidx.sqlite.SQLiteConnection;
import androidx.sqlite.SQLiteStatement;
import androidx.sqlite.driver.bundled.BundledSQLiteDriver;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import android.app.Application;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28, application = Application.class)
public final class BundledSqliteHostFts5Test {
    @Test public void actualHostDriverExecutesFts5WithoutAndroidNativeAbi() {
        try (SQLiteConnection db = new BundledSQLiteDriver().open(":memory:")) {
            try (SQLiteStatement create = db.prepare("CREATE VIRTUAL TABLE sample USING fts5(text)")) { create.step(); }
            try (SQLiteStatement write = db.prepare("INSERT INTO sample(text) VALUES ('memoria asociativa')")) { write.step(); }
            try (SQLiteStatement read = db.prepare("SELECT text FROM sample WHERE sample MATCH 'asociativa'")) {
                assertTrue(read.step());
                assertEquals("memoria asociativa", read.getText(0));
                assertFalse(read.step());
            }
        }
    }
}
