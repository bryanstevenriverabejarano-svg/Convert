package salve.devices;

import android.content.Context;
import salve.core.devicecontrol.SystemSetting;

/** Compatibility facade. Salve no longer requests or uses privileged system-setting access. */
public final class ShizukuBridge {
    private ShizukuBridge() { }

    /** Fail closed; the owner can make the requested change in Android Settings. */
    public static String apply(Context context, SystemSetting.Command command) {
        if (command == null) return "AJUSTE_RECHAZADO: sin orden.";
        return "AJUSTE_NO_CONFIRMADO: no he cambiado " + command.action.label
                + ". Abre Ajustes de Android y realiza el cambio tú. No usaré un puente privilegiado.";
    }

    /** Legacy callers cannot reclaim memory by closing another application's processes. */
    public static boolean freeMemory(Context context) { return false; }
}
