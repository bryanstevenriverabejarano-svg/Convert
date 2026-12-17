package salve.core.satellite;

import android.content.Context;

/** Interfaz heredada, suspendida: no hay autorización individual del protocolo satélite. */
@Deprecated
public final class SatelliteLink {
    public SatelliteLink(Context context) { }
    public boolean register() { return false; }
    public SatelliteProtocol.Assignment heartbeat(boolean available) { return null; }
    public boolean serveOnce() { return false; }
}
