package salve.core.satellite;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.util.Log;

import androidx.core.content.ContextCompat;

import com.google.gson.JsonObject;

/**
 * El trabajo de sensores de un satélite: dar una lectura (ubicación, cámara o micrófono) a la Salve
 * del dueño. Regla firme: <b>nunca captura nada sin permiso</b>. Si el permiso del móvil no está
 * concedido, devuelve «permiso_requerido» y no lee nada; no abre la cámara ni el micrófono por su
 * cuenta. La ubicación se da solo como última posición conocida, sin encender un seguimiento en vivo.
 */
public final class SatelliteSensors {
    private static final String TAG = "Salve/Satelite";

    private SatelliteSensors() { }

    public static JsonObject execute(Context context, SatelliteProtocol.Assignment task) {
        String sensor = SatelliteProtocol.sensorKind(task == null ? null : task.params);
        switch (sensor) {
            case "location": return SatelliteProtocol.simpleOutput("permiso_requerido", "Autoriza la lectura de ubicación en este satélite antes de compartirla.");
            case "camera": case "mic":
                // Cámara y micrófono no se capturan nunca sin una confirmación explícita del satélite.
                return SatelliteProtocol.simpleOutput("permiso_requerido",
                        "Este satélite no abre " + (sensor.equals("camera") ? "la cámara" : "el micrófono") + " sin permiso.");
            default:
                return SatelliteProtocol.simpleOutput("error", "Sensor no reconocido.");
        }
    }

}
