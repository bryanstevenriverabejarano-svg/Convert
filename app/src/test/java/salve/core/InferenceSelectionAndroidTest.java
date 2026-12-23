package salve.core;
import android.content.Context;
import android.content.SharedPreferences;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import salve.core.compute.ComputeNodeStore;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=28,application=android.app.Application.class)
public class InferenceSelectionAndroidTest {
    @Test public void oldDownloadCannotCommitAfterNewChoice() {
        Context c=RuntimeEnvironment.getApplication();
        SharedPreferences p=c.getSharedPreferences("salve_prefs",Context.MODE_PRIVATE);
        p.edit().clear().commit();
        String a=ModelSelectionIntent.reserve(c), b=ModelSelectionIntent.reserve(c);
        assertFalse(ModelSelectionIntent.commit(c,a,p.edit().putString("llm_model_path","old")));
        assertNull(p.getString("llm_model_path",null));
        assertTrue(ModelSelectionIntent.commit(c,b,p.edit().putString("llm_model_path","new")));
        assertEquals("new",p.getString("llm_model_path",null));
        assertTrue(ModelSelectionIntent.activeIntentCurrent(c));
    }
    @Test public void unreadableRegistryCannotBeReplacedByEmptyRegistry() {
        Context c=RuntimeEnvironment.getApplication();
        SharedPreferences p=c.getSharedPreferences("salve_compute_nodes",Context.MODE_PRIVATE);
        p.edit().clear().putString("registry","corrupted-synthetic").putString("iv","bad").putLong("revision",7).commit();
        ComputeNodeStore store=new ComputeNodeStore(c);
        assertFalse(store.registryReadable());
        assertThrows(IllegalStateException.class,()->store.add("Node","https://example.org","x".repeat(32)));
        assertThrows(IllegalStateException.class,()->store.remove("synthetic"));
        assertEquals("corrupted-synthetic",p.getString("registry",""));
        assertEquals(7,store.revision());
    }
}
