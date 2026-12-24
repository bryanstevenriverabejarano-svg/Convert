package salve.car;

import static org.junit.Assert.*;
import org.junit.Test;

/** Solo Android Auto y la propia Salve pueden conectar; metadatos nunca contienen la última frase. */
public class CarMediaPolicyTest {
    @Test public void androidAutoAndSalveCanConnect() {
        assertTrue(CarMediaPolicy.allowed("com.google.android.projection.gearhead", "com.salve.app"));
        assertTrue(CarMediaPolicy.allowed("com.salve.app", "com.salve.app"));
    }

    @Test public void otherAppsCannot() {
        assertFalse(CarMediaPolicy.allowed("com.spotify.music", "com.salve.app"));
        assertFalse(CarMediaPolicy.allowed("com.android.systemui", "com.salve.app"));
        assertFalse(CarMediaPolicy.allowed(null, "com.salve.app"));
    }


    @Test public void missingPackageIdentityIsDenied() {
        assertFalse(CarMediaPolicy.allowed("", ""));
        assertFalse(CarMediaPolicy.allowed("com.google.android.projection.gearhead", null));
    }

}
