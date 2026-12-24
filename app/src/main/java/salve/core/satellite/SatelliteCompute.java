package salve.core.satellite;
import android.content.Context;
import com.google.gson.JsonObject;
/** Legacy interface remains suspended: no remote work without individual authorization. */
@Deprecated public final class SatelliteCompute {
    private SatelliteCompute(){}
    public static JsonObject execute(Context context,SatelliteProtocol.Assignment task){
        return SatelliteProtocol.simpleOutput("permiso_requerido","Protocolo satélite suspendido; no se realizó ninguna acción.");
    }
}
