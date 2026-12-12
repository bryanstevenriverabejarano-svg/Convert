package salve.devices;

import java.util.UUID;
import org.junit.Test;
import static org.junit.Assert.*;

public class BluetoothInspectorTest {
    @Test public void parsesSignedTemperatureAndRejectsMissingOrImpossibleValues() {
        UUID t = UUID.fromString("00002a6e-0000-1000-8000-00805f9b34fb");
        UUID h = UUID.fromString("00002a6f-0000-1000-8000-00805f9b34fb");
        assertEquals("Temperatura: -1.00 °C", BluetoothInspector.decode(t, new byte[]{-100, -1}));
        assertEquals("Humedad: 100.00 %", BluetoothInspector.decode(h, new byte[]{16, 39}));
        assertNull(BluetoothInspector.decode(h, new byte[]{17, 39}));
        assertNull(BluetoothInspector.decode(t, new byte[]{0, -128}));
        assertNull(BluetoothInspector.decode(h, new byte[]{0}));
    }
}
