package salve.core.identity;

import android.content.Context;
import android.content.BroadcastReceiver;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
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
    private static final int GRACE_AUTHENTICATORS =
            BiometricManager.Authenticators.BIOMETRIC_STRONG | BiometricManager.Authenticators.DEVICE_CREDENTIAL;
    private static final long START_DELAY_MS = 1500;

    private static volatile IdentityManager instance;

    private final Context app;
    private final SessionIdentity session = new SessionIdentity();
    private final Handler main = new Handler(Looper.getMainLooper());
    private WeakReference<FragmentActivity> activity = new WeakReference<>(null);
    private volatile boolean prompting;
    private volatile boolean askedThisResume;
    private final ConversationPromptGraceStore promptGrace;
    private final boolean graceRevocationReceiverReady;
    private final BroadcastReceiver graceRevocationReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            // Screen-off is deliberately conservative; an observed lock ends the comfort window.
            revokeConversationPromptGrace();
        }
    };

    private IdentityManager(Context context) {
        app = context.getApplicationContext();
        session.restore(prefs().getLong(KEY_VERIFIED_AT, 0L), System.currentTimeMillis());
        promptGrace = new ConversationPromptGraceStore(app);
        boolean receiverReady = false;
        try {
            IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            filter.addAction("android.intent.action.USER_SWITCHED");
            ContextCompat.registerReceiver(app, graceRevocationReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
            receiverReady = true;
        } catch (RuntimeException unavailable) { /* cannot guarantee observed lock revocation */ }
        graceRevocationReceiverReady = receiverReady;
        if (!receiverReady) promptGrace.revoke();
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
        session.expire(System.currentTimeMillis());
        return session;
    }

    public boolean biometricAvailable() {
        try {
            return BiometricManager.from(app).canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    public boolean privateAccess() {
        return session().privateAccess(biometricAvailable(), System.currentTimeMillis());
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
    public void verifyOnStartIfIdle(java.util.function.BooleanSupplier busy) {
        if (askedThisResume || !biometricAvailable()) return;
        if (session().state() == SessionIdentity.State.VERIFIED_CREATOR
                || conversationPromptGraceRemaining() > 0) return;
        askedThisResume = true;
        final WeakReference<FragmentActivity> scheduledHost = activity;
        main.postDelayed(() -> {
            // A previous resume must not launch its prompt over a new activity/session.
            if (activity != scheduledHost || activity.get() == null
                    || session().state() == SessionIdentity.State.VERIFIED_CREATOR
                    || conversationPromptGraceRemaining() > 0) return;
            if (busy != null && busy.getAsBoolean()) {
                Log.i(TAG, "Verificación aplazada: el sistema está ocupado.");
                return;
            }
            requestAuthentication("Salve quiere saber que eres tú", null, AUTHENTICATORS, true, scheduledHost);
        }, START_DELAY_MS);
    }

    /** Local convenience only. This is NOT a verification or private-access state. */
    public long conversationPromptGraceRemaining() {
        return graceRevocationReceiverReady ? promptGrace.remaining() : 0L;
    }

    public boolean conversationPromptGraceAvailable() {
        return conversationPromptReadiness().canChooseDuration();
    }

    /** Readiness explanations contain no credential values, biometric details, or private identity. */
    public OpeningPromptReadiness conversationPromptReadiness() {
        return OpeningPromptReadiness.evaluate(graceRevocationReceiverReady,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
                promptGrace.bootMarkerAvailable(), promptGrace.deviceReady(),
                authenticationAvailable(GRACE_AUTHENTICATORS));
    }

    /** Explicit separate OS proof, never grants or extends the owner's session or private access. */
    public void pauseOpeningPrompts(int hours, Consumer<Boolean> result) {
        if (hours < 1 || hours > 5 || !conversationPromptGraceAvailable()) {
            if (result != null) result.accept(false);
            return;
        }
        requestAuthentication("Aplazar únicamente los avisos automáticos de apertura", ok -> {
            boolean saved = ok && promptGrace.activate(hours);
            if (!saved) promptGrace.revoke();
            if (result != null) result.accept(saved);
        }, GRACE_AUTHENTICATORS, false, null);
    }

    public boolean revokeConversationPromptGrace() { return promptGrace.revoke(); }

    private boolean authenticationAvailable(int authenticators) {
        try {
            return BiometricManager.from(app).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS;
        } catch (RuntimeException unavailable) { return false; }
    }

    /** Pide huella, rostro o PIN. {@code result} recibe true si se verifica. */
    public void requestVerification(String subtitle, Consumer<Boolean> result) {
        requestAuthentication(subtitle, result, AUTHENTICATORS, true, null);
    }

    private void requestAuthentication(String subtitle, Consumer<Boolean> result, int authenticators,
                                       boolean ownerVerification, WeakReference<FragmentActivity> automaticHost) {
        main.post(() -> {
            FragmentActivity host = activity.get();
            if (automaticHost != null && (activity != automaticHost
                    || session().state() == SessionIdentity.State.VERIFIED_CREATOR || conversationPromptGraceRemaining() > 0)) return;
            if (host == null || host.isFinishing() || prompting || !authenticationAvailable(authenticators)) {
                if (result != null) result.accept(false);
                return;
            }
            prompting = true;
            BiometricPrompt prompt = new BiometricPrompt(host, ContextCompat.getMainExecutor(host),
                    new BiometricPrompt.AuthenticationCallback() {
                        @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) {
                            prompting = false;
                            if (ownerVerification) {
                                long now = System.currentTimeMillis();
                                session.onBiometricSuccess(now);
                                prefs().edit().putLong(KEY_VERIFIED_AT, now).apply();
                            }
                            if (result != null) result.accept(true);
                        }
                        @Override public void onAuthenticationError(int code, CharSequence message) {
                            prompting = false;
                            if (ownerVerification) session.onBiometricRejected(System.currentTimeMillis());
                            if (result != null) result.accept(false);
                        }
                        // onAuthenticationFailed: intento no reconocido; el diálogo sigue abierto.
                    });
            try {
                prompt.authenticate(new BiometricPrompt.PromptInfo.Builder()
                        .setTitle("¿Eres tú?")
                        .setSubtitle(subtitle == null ? "Verificación de Salve" : subtitle)
                        .setAllowedAuthenticators(authenticators)
                        .build());
            } catch (RuntimeException failure) {
                prompting = false;
                Log.w(TAG, "No se pudo mostrar la verificación: " + failure.getClass().getSimpleName());
                if (result != null) result.accept(false);
            }
        });
    }

    /** Olvida la verificación (por ejemplo, «no soy Bryan»). */
    public void clearVerification() {
        prefs().edit().remove(KEY_VERIFIED_AT).apply();
        revokeConversationPromptGrace();
    }

    private SharedPreferences prefs() {
        return app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
