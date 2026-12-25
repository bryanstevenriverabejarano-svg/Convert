package salve.core.identity;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;

import java.lang.ref.WeakReference;
import java.util.function.Consumer;

/**
 * Gestiona la certeza sobre quién habla con Salve.
 *
 * <p>Usa el {@code BiometricPrompt} del sistema: Android elige rostro o huella según lo que haya
 * registrado y permite el PIN como alternativa. Eso prueba que quien lo usa es el dueño del
 * teléfono, que en este dispositivo se presume Bryan. No se analizan caras con modelos propios:
 * no satura la memoria ni compite con el modelo de lenguaje.</p>
 *
 * <p>La verificación automática al abrir la app solo se lanza cuando no hay un turno de
 * conversación en curso y tras dejar que la interfaz se asiente; si el sistema está ocupado, se
 * aplaza hasta que haga falta (por ejemplo, al pedir algo privado).</p>
 */
public final class IdentityManager {
    private static final String TAG = "Salve/Identity";
    private static final String PREFS = "salve_identity";
    private static final String KEY_VERIFIED_AT = "verified_at";
    private static final int AUTHENTICATORS =
            BiometricManager.Authenticators.BIOMETRIC_WEAK | BiometricManager.Authenticators.DEVICE_CREDENTIAL;
    private static final long START_DELAY_MS = 1500;

    private static volatile IdentityManager instance;

    private final Context app;
    private final ManualCaptureSession<FragmentActivity> manualCapture = new ManualCaptureSession<>();
    private final SessionIdentity session = new SessionIdentity(this::revokeCaptureOnIdentityChange);
    private final Handler main = new Handler(Looper.getMainLooper());
    private WeakReference<FragmentActivity> activity = new WeakReference<>(null);
    private volatile boolean prompting;
    private volatile boolean askedThisResume;

    private IdentityManager(Context context) {
        app = context.getApplicationContext();
        // Never restore a wall-clock authentication grant after process death or reboot.
        prefs().edit().remove(KEY_VERIFIED_AT).apply();
    }

    public static IdentityManager get(Context context) {
        if (instance == null) {
            synchronized (IdentityManager.class) {
                if (instance == null) instance = new IdentityManager(context);
            }
        }
        return instance;
    }

    public SessionIdentity session() {
        session.expire(now());
        return session;
    }

    public static long now() { return android.os.SystemClock.elapsedRealtime(); }

    private void secureCaptureHost(FragmentActivity host) {
        if (host == null) return;
        try { host.runOnUiThread(() -> {
            try { host.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE); }
            catch (RuntimeException unavailable) { /* revoked regardless */ }
        }); } catch (RuntimeException unavailable) { /* revoked regardless */ }
    }
    private void revokeCaptureOnIdentityChange() { secureCaptureHost(manualCapture.revokeIdentity()); }
    public void revokeManualCapture() { secureCaptureHost(manualCapture.revokeLifecycle()); }
    public boolean manualCaptureAuthorized(FragmentActivity host) {
        if (host == null || host.isFinishing() || host.isDestroyed() || prompting || activity.get() != host) return false;
        synchronized (session) {
            long time = now(); session.expire(time);
            return manualCapture.allows(host, session.generation(), session.state() == SessionIdentity.State.VERIFIED_CREATOR && session.privateAccess(true, time));
        }
    }

    private int authenticationStatus() {
        try { return BiometricManager.from(app).canAuthenticate(AUTHENTICATORS); }
        catch (RuntimeException unavailable) { return BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE; }
    }
    public boolean biometricAvailable() { return authenticationStatus() == BiometricManager.BIOMETRIC_SUCCESS; }

    /** An unavailable sensor is not evidence that the owner's verification is disabled. */
    public boolean verificationRequired() {
        int status = authenticationStatus();
        if (status != BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED
                && status != BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE) return true;
        android.app.KeyguardManager keyguard = (android.app.KeyguardManager) app.getSystemService(Context.KEYGUARD_SERVICE);
        return keyguard == null || keyguard.isDeviceSecure();
    }
    public boolean privateAccess() {
        return session().privateAccess(verificationRequired(), now());
    }
    public boolean needsPrivateCheckpoint() {
        return session().needsPrivateCheckpoint(verificationRequired(), now());
    }

    /** La actividad visible; se guarda débilmente para no retenerla. */
    public void attach(FragmentActivity current) {
        activity = new WeakReference<>(current);
        askedThisResume = false;
    }

    public void detach(FragmentActivity current) {
        if (activity.get() == current) activity = new WeakReference<>(null);
    }

    /**
     * Al volver a la app: si no hay verificación vigente y el sistema está libre, pide la
     * verificación una vez. {@code busy} debe ser true mientras haya un turno o una carga de modelo.
     */
    public void verifyOnStartIfIdle(java.util.function.BooleanSupplier busy) { verifyOnStartIfIdle(busy, false); }
    public void verifyOnStartIfIdle(java.util.function.BooleanSupplier busy, boolean requireCaptureHost) {
        if (askedThisResume || !biometricAvailable()) return;
        if (session().state() == SessionIdentity.State.VERIFIED_CREATOR && (!requireCaptureHost || manualCaptureAuthorized(activity.get()))) return;
        askedThisResume = true;
        main.postDelayed(() -> {
            if (busy != null && busy.getAsBoolean()) {
                Log.i(TAG, "Verificación aplazada: el sistema está ocupado.");
                return;
            }
            requestVerification("Salve quiere saber que eres tú", null);
        }, START_DELAY_MS);
    }

    /** Pide huella, rostro o PIN. {@code result} recibe true si se verifica. */
    public void requestVerification(String subtitle, Consumer<Boolean> result) {
        final long requestedGeneration = session().generation();
        main.post(() -> {
            FragmentActivity host = activity.get();
            if (host == null || host.isFinishing() || prompting || !biometricAvailable() || session.generation() != requestedGeneration) {
                if (result != null) result.accept(false);
                return;
            }
            prompting = true;
            revokeCaptureOnIdentityChange();
            final long captureEpoch = manualCapture.epoch();
            BiometricPrompt prompt = new BiometricPrompt(host, ContextCompat.getMainExecutor(host),
                    new BiometricPrompt.AuthenticationCallback() {
                        @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) {
                            prompting = false;
                            boolean accepted = session.onBiometricSuccess(now(), requestedGeneration);
                            if (accepted && activity.get() == host && !host.isFinishing() && !host.isDestroyed())
                                manualCapture.grant(host, requestedGeneration + 1, captureEpoch);
                            if (result != null) result.accept(accepted);
                        }
                        @Override public void onAuthenticationError(int code, CharSequence message) {
                            prompting = false;
                            if (session.generation() == requestedGeneration) session.onBiometricRejected(now());
                            if (result != null) result.accept(false);
                        }
                        // onAuthenticationFailed: intento no reconocido; el diálogo sigue abierto.
                    });
            try {
                prompt.authenticate(new BiometricPrompt.PromptInfo.Builder()
                        .setTitle("¿Eres tú?")
                        .setSubtitle(subtitle == null ? "Verificación de Salve" : subtitle)
                        .setAllowedAuthenticators(AUTHENTICATORS)
                        .build());
            } catch (RuntimeException failure) {
                prompting = false;
                Log.w(TAG, "No se pudo mostrar la verificación: " + failure.getClass().getSimpleName());
                if (result != null) result.accept(false);
            }
        });
    }

    /** Review an immutable local draft; no data is sent anywhere from this dialog. */
    public void reviewLocal(String title, String content, Consumer<Boolean> result) {
        final long generation = session().generation();
        main.post(() -> {
            FragmentActivity host = activity.get();
            if (host == null || host.isFinishing() || !privateAccess() || generation != session.generation()
                    || content == null || content.length() > 100_000) {
                if (result != null) result.accept(false); return;
            }
            java.util.concurrent.atomic.AtomicBoolean delivered = new java.util.concurrent.atomic.AtomicBoolean();
            java.util.function.Consumer<Boolean> finish = accepted -> {
                if (delivered.compareAndSet(false, true) && result != null)
                    result.accept(accepted && privateAccess() && generation == session.generation());
            };
            android.widget.TextView text = new android.widget.TextView(host);
            text.setText(content); text.setTextIsSelectable(true);
            int pad = (int)(16 * host.getResources().getDisplayMetrics().density);
            text.setPadding(pad,pad,pad,pad);
            android.widget.ScrollView scroll = new android.widget.ScrollView(host); scroll.addView(text);
            androidx.appcompat.app.AlertDialog.Builder builder = new androidx.appcompat.app.AlertDialog.Builder(host)
                    .setTitle(title).setView(scroll).setNegativeButton("Cerrar / cancelar", (d,w) -> finish.accept(false))
                    .setOnCancelListener(d -> finish.accept(false));
            if (result != null) builder.setPositiveButton("Confirmar", (d,w) -> finish.accept(true));
            try {
                androidx.appcompat.app.AlertDialog dialog = builder.create();
                dialog.setOnDismissListener(d -> finish.accept(false));
                if (dialog.getWindow() != null) dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
                dialog.show();
            } catch (RuntimeException unavailable) { finish.accept(false); }
        });
    }

    /** Olvida la verificación (por ejemplo, «no soy Bryan»). */
    public void clearVerification() {
        revokeManualCapture();
        prefs().edit().remove(KEY_VERIFIED_AT).apply();
    }

    private SharedPreferences prefs() {
        return app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
