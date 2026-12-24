package salve.devices;

import org.junit.Test;
import salve.core.devicecontrol.SystemSetting;
import static org.junit.Assert.*;

public class ShizukuBridgeDisabledTest {
    @Test public void requestNeverClaimsChangeOrUsesContextAndMemoryReclaimIsDisabled() {
        SystemSetting.Command command = SystemSetting.parse("enciende el wifi");
        assertNotNull(command);
        String result = ShizukuBridge.apply(null, command);
        assertTrue(result.startsWith("AJUSTE_NO_CONFIRMADO:"));
        assertTrue(result.contains("Ajustes de Android"));
        assertFalse(ShizukuBridge.freeMemory(null));
        assertTrue(ShizukuBridge.apply(null, null).startsWith("AJUSTE_RECHAZADO:"));
    }
}
