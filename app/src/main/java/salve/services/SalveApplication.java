package salve.services;

import android.app.Application;
import salve.core.TTSManager;
import salve.data.util.CloudLogger;

public class SalveApplication extends Application {
    private static TTSManager ttsManager;
    private boolean mainProcess;

    /** Android 26/27 fallback reads the current process name, never another app. */
    private static String processName() {
        if (android.os.Build.VERSION.SDK_INT >= 28) return Application.getProcessName();
        try (java.io.InputStream in = new java.io.FileInputStream("/proc/self/cmdline")) {
            java.io.ByteArrayOutputStream name = new java.io.ByteArrayOutputStream();
            for (int c; name.size() < 256 && (c = in.read()) > 0;) name.write(c);
            return name.toString("UTF-8");
        } catch (java.io.IOException unavailable) { return null; }
    }

    /**
     * Antes que cualquier proveedor, tarea o pantalla: si hay una restauración de la memoria de Salve
     * preparada, se coloca ahora, cuando nadie tiene abierta memoria.db.
     */
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(base);
        mainProcess = salve.core.voice.NeuralTtsProcess.isMain(base.getPackageName(), processName());
        // Never restore memory or initialize app-level runtimes inside the native TTS worker.
        if (!mainProcess) return;
        try { salve.data.continuity.SalveContinuity.applyPending(this); }
        catch (RuntimeException failure) { android.util.Log.e("Salve/Continuity", "Restauración no aplicada", failure); }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        if (!mainProcess) return;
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
