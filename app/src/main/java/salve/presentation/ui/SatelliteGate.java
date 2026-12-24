package salve.presentation.ui;

import android.app.Activity;

/**
 * Los satélites experimentales quedan suspendidos hasta contar con identidad por dispositivo,
 * consentimiento local y revocación. Abrir Salve no descubre ni incorpora equipos de la red.
 */
final class SatelliteGate {
    private SatelliteGate() { }

    static void onStart(Activity host) {
        if (host == null || host.isFinishing()) return;
        // Cancela también trabajos heredados de versiones anteriores. No modifica recuerdos,
        // modelos, ajustes de nodos de cómputo autorizados ni el rol de la instalación.
        salve.work.SatelliteWorker.cancel(host.getApplicationContext());
    }
}
