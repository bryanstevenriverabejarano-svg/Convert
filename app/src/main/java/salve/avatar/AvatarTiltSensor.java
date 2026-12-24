package salve.avatar;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.util.Log;

/**
 * Giroscopio para el relieve 3D: encendido solo mientras alguna vista muestra a Salve.
 * No guarda lecturas ni las envía a ningún sitio: cada muestra mueve su punto de vista y se descarta.
 * Sin giroscopio (o si Android no lo entrega) la figura queda de frente, como antes.
 */
final class AvatarTiltSensor implements SensorEventListener {
    private static final AvatarTiltSensor INSTANCE = new AvatarTiltSensor();
    private final AstralParallax parallax = new AstralParallax();
    private SensorManager manager;
    private int users;
    private long lastNanos;

    private AvatarTiltSensor() { }

    /** Sensor access is suspended: ordinary rendering is not consent. */
    static synchronized void acquire(Context context) { }
    
    static synchronized void release() {
        INSTANCE.users=0;
        if (INSTANCE.manager != null) {
            try { INSTANCE.manager.unregisterListener(INSTANCE); }
            catch (RuntimeException error) { Log.w("SalveRelieve", "No se pudo soltar el giroscopio"); }
        }
        INSTANCE.manager = null;
        INSTANCE.parallax.reset();
        AstralBody.get().lookFrom(0, 0);
    }

    @Override public void onSensorChanged(SensorEvent event) { /* Suspended; ignore late samples. */ }
    
    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }
}
