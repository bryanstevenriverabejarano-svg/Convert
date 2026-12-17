package salve.core.satellite;

import android.content.Context;

/** Desactivado: un anuncio mDNS no constituye autenticación ni permiso de emparejamiento. */
@Deprecated
public final class SatelliteAutoJoin {
    public SatelliteAutoJoin(Context context) { }
    public void startIfPending() { /* No se descubre ni se guarda ningún dispositivo. */ }
    public void stop() { }
}
