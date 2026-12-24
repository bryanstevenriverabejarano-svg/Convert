package salve.presentation.ui;

import static org.junit.Assert.assertFalse;
import android.content.ComponentName;
import android.content.Context;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;

/**
 * Sustituye la antigua captura real por una comprobación de aislamiento del componente.
 * Nunca abre Vida, concede permisos, siembra datos ni captura la pantalla de un dispositivo.
 * La regresión visual está en VidaActivityTest, con un almacén sintético local Robolectric.
 */
public final class VidaScreenshotDeviceTest {
    @Test public void privateVidaScreenIsNotAnExternalEntryPoint() throws Exception {
        Context target = InstrumentationRegistry.getInstrumentation().getTargetContext();
        ComponentName component = new ComponentName(target, VidaActivity.class);
        assertFalse("Vida privada no debe exportarse",
                target.getPackageManager().getActivityInfo(component, 0).exported);
    }
}
