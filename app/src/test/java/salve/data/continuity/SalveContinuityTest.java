package salve.data.continuity;

import android.app.Application;
import android.content.Context;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Legacy state must remain inert; test-only local fixtures never represent real memories. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28, application = Application.class)
public class SalveContinuityTest {
    @Test public void oldPendingFilesAreNeverAppliedOrDestroyed() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        File real = context.getDatabasePath("memoria.db");
        real.getParentFile().mkdirs();
        byte[] original = "original local".getBytes(StandardCharsets.UTF_8);
        Files.write(real.toPath(), original);
        File previous = new File(context.getNoBackupFilesDir(), "continuity/previous");
        previous.mkdirs();
        File before = new File(previous, "original.txt");
        Files.write(before.toPath(), original);
        File pending = new File(context.getNoBackupFilesDir(), "continuity/pending");
        pending.mkdirs();
        File marker = new File(pending, "READY");
        Files.write(marker.toPath(), "db/memoria.db\n".getBytes(StandardCharsets.UTF_8));

        new SalveContinuity(context).prefs().edit().putBoolean("auto", true).commit();
        SalveContinuity.applyPending(context);
        assertTrue(SalveContinuity.pending(context));
        assertArrayEquals(original, Files.readAllBytes(real.toPath()));
        assertArrayEquals(original, Files.readAllBytes(before.toPath()));
        assertTrue(marker.isFile());
        assertFalse(new SalveContinuity(context).prefs().getBoolean("auto", true));
    }

    @Test public void allLegacyEntrypointsFailBeforeReadingOrSending() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        SalveContinuity continuity = new SalveContinuity(context);
        assertFalse(SalveContinuity.supported());
        assertThrows(IllegalStateException.class, continuity::collect);
        char[] pass = "sintetica".toCharArray();
        assertThrows(IllegalStateException.class, () -> continuity.backup(null, pass, () -> false));
        assertArrayEquals(new char[pass.length], pass);
        char[] old = "sintetica".toCharArray();
        assertThrows(IllegalStateException.class, () -> continuity.stageRestore(null, old, () -> false));
        assertArrayEquals(new char[old.length], old);
        char[] auto = "sintetica".toCharArray();
        assertThrows(IllegalStateException.class, () -> continuity.enableAuto(null, auto));
        assertArrayEquals(new char[auto.length], auto);
        assertThrows(java.io.IOException.class, () -> SalveContinuity.stage(context, null));
    }
}
