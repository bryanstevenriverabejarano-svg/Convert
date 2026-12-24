package salve.services;

import android.app.Application;
import salve.core.TTSManager;
import salve.data.util.CloudLogger;

public class SalveApplication extends Application {
    private static TTSManager ttsManager;

    /**
     * Antes que cualquier proveedor, tarea o pantalla: revoca una restauración integral antigua.
     * Los archivos históricos no se borran ni se reemplaza memoria.db.
     */
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(base);
        try { salve.data.continuity.SalveContinuity.applyPending(this); }
        catch (RuntimeException failure) { android.util.Log.w("Salve/Continuity", "No se comprobó la revocación del estado integral antiguo"); }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        // Lo primero: si algo la tumba, que quede escrito por qué.
        CrashReport.install(this);
        CloudLogger.initialize(this);
        ttsManager = new TTSManager(this);
        // Sólo escucha el estado de proyección mientras el proceso vive; nunca enciende el micrófono.
        salve.core.driving.DrivingModeManager.get(this).start();
        salve.core.tasks.ResearchTaskRuntime.CONTROLS.execute(() -> {
            CrashReport.recordPrevious(this);
            try {
                salve.core.tasks.ResearchTaskRuntime.get(this).recover();
                salve.core.agent.AgentRuntime.get(this).recover();
            }
            catch (RuntimeException unavailable) {
                android.util.Log.w("Salve/Tasks", "El diario no está disponible; no se modifica ni se borra.");
            }
        });
    }

    public static TTSManager getTTS() {
        return ttsManager;
    }
}
