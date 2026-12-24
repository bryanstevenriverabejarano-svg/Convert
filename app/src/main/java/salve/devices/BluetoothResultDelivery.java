package salve.devices;

import java.util.function.BooleanSupplier;

/** Final publication boundary for a selected, read-only inspection. No Bluetooth operations. */
final class BluetoothResultDelivery {
    private BluetoothResultDelivery() { }

    static boolean complete(BooleanSupplier authorizedBeforeRelease, Runnable release,
                            BooleanSupplier authorizedAfterRelease, Runnable publish) {
        boolean allowed;
        try { allowed = authorizedBeforeRelease.getAsBoolean(); }
        finally { release.run(); }
        if (!allowed || !authorizedAfterRelease.getAsBoolean()) return false;
        publish.run();
        return true;
    }
}
