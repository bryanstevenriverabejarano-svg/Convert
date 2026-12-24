package salve.services;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.Log;
import java.util.ArrayList;
import java.util.Locale;
import salve.core.voice.VoiceSelectionPolicy;
import salve.core.voice.WakeWord;

/**
 * Palabra de activación «Salve». Mientras Bryan la tenga activada, escucha con el reconocimiento
 * <b>sin Internet</b> del propio móvil y, si una frase empieza llamándola («Salve…», «oye Salve…»),
 * abre la conversación por voz con lo que dijo detrás.
 *
 * <ul>
 *   <li>Solo funciona con reconocimiento local: si el móvil no lo tiene, no escucha (nunca envía
 *       audio continuo a Internet).</li>
 *   <li>Notificación fija con «Desactivar»; se para sola en modo ahorro de batería.</li>
 *   <li>Cede el micrófono mientras dura una conversación por voz y lo recupera después.</li>
 * </ul>
 */
public final class WakeWordService extends Service {
    private static final String TAG = "Salve/Palabra";
    private static final String CHANNEL = "salve_wake_word";
    private static final int NOTIFICATION = 4207;
    private static final String STOP = "salve.wake.STOP";
    private static final String PREFS = "salve_prefs";
    private static final String ENABLED = "wake_word_enabled";
    /** Si la conversación no llega a abrirse, vuelve a escuchar pasado este tiempo. */
    private static final long WAKE_GRACE_MS = 20_000L;

    private static volatile WakeWordService instance;
    private static volatile boolean conversationActive;
    private static volatile String authorized;
    private static volatile long ownerGeneration = -1;
    private static final String EXTRA_SESSION = "wake_session";

    private final Handler main = new Handler(Looper.getMainLooper());
    private SpeechRecognizer recognizer;
    private int failures;
    private boolean paused;
    private boolean foreground;
    private String session;
    private final Runnable gateCheck = new Runnable() {
        @Override public void run() {
            if (!current()) { release(); cancelNotices(WakeWordService.this); stopSelf(); return; }
            main.postDelayed(this, 500);
        }
    };

    // ── Control desde la app ────────────────────────────────────────────

    public static boolean isEnabled(Context context) {
        return context.getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(ENABLED, false);
    }

    /** Activar (llamar con la app en primer plano: Android no deja abrir el micrófono desde segundo plano). */
    public static String enable(Context context) {
        salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(context);
        if (!identity.privateAccess()) return "Solo el propietario verificado puede activar la escucha.";
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            return "Necesito permiso de micrófono. Abre «Hablar con Salve» una vez para concederlo y vuelve a pedírmelo.";
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context))
            return "Este móvil no tiene reconocimiento de voz sin Internet, y no voy a enviar audio continuo a la red. No puedo activar la palabra «Salve».";
        if (authorized != null && instance != null)
            return "La función ya está solicitada. Consulta su estado en la notificación.";
        String id = java.util.UUID.randomUUID().toString();
        ownerGeneration = identity.session().generation();
        authorized = id;
        context.getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(ENABLED, true).apply();
        try {
            context.startForegroundService(new Intent(context, WakeWordService.class).putExtra(EXTRA_SESSION, id));
            return "Solicité activar la palabra Salve. La notificación indicará si Android permite escuchar "
                    + "localmente. Una detección solo mostrará un aviso; inicia la conversación con un toque en el móvil.";
        } catch (RuntimeException refused) {
            authorized = null;
            context.getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(ENABLED, false).apply();
            return "Android no permitió iniciar la escucha.";
        }
    }

    public static String disable(Context context) {
        ownerGeneration = -1;
        authorized = null; // revoke before asynchronous Android teardown
        context.getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(ENABLED, false).apply();
        WakeWordService service = instance;
        if (service != null) {
            service.main.removeCallbacksAndMessages(null);
            service.main.post(service::release);
        }
        cancelNotices(context);
        try { context.stopService(new Intent(context, WakeWordService.class)); }
        catch (RuntimeException ignored) { }
        return "Desactivé la función e invalidé las peticiones pendientes.";
    }

    private static void cancelNotices(Context context) {
        NotificationManager notifications = context.getSystemService(NotificationManager.class);
        if (notifications != null) try { notifications.cancel(NOTIFICATION + 1); } catch (RuntimeException ignored) { }
    }

    /** Opening the app is not a new authorization for the microphone. */
    public static void ensureRunning(Context context) { }

    /** La conversación por voz necesita el micrófono: se lo cedemos. */
    public static void pauseForConversation() {
        conversationActive = true;
        WakeWordService service = instance;
        if (service != null) service.main.post(service::release);
    }

    public static void resumeAfterConversation() {
        conversationActive = false;
        WakeWordService service = instance;
        if (service != null) {
            if (service.current()) service.main.postDelayed(service::listen, 800);
        }
    }

    // ── Servicio ────────────────────────────────────────────────────────

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        showNotification("Iniciando escucha local…");
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && STOP.equals(intent.getAction())) {
            String requested = intent.getStringExtra(EXTRA_SESSION);
            if (requested != null && requested.equals(authorized)) { disable(this); stopSelf(); }
            else if (authorized == null) stopSelf(startId);
            return START_NOT_STICKY;
        }
        String requested = intent == null ? null : intent.getStringExtra(EXTRA_SESSION);
        if (requested == null || !requested.equals(authorized) || !isEnabled(this) || !foreground) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        session = requested;
        main.removeCallbacks(gateCheck);
        main.post(gateCheck);
        listen();
        return START_NOT_STICKY;
    }

    private boolean current() {
        salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(this);
        return identity.privateAccess() && ownerGeneration == identity.session().generation()
                && instance == this && session != null && session.equals(authorized) && isEnabled(this)
                && foreground && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    @Override public void onDestroy() {
        main.removeCallbacksAndMessages(null);
        release();
        cancelNotices(this);
        if (instance == this) {
            instance = null;
            if (session != null && session.equals(authorized)) {
                authorized = null;
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(ENABLED, false).apply();
            }
        }
        foreground = false;
        super.onDestroy();
    }

    private void listen() {
        if (!current()) { release(); stopSelf(); return; }
        if (recognizer != null || conversationActive) return;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
                || Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            showNotification("No puedo escuchar sin Internet en este móvil; palabra «Salve» desactivada.");
            stopSelf();
            return;
        }
        PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
        if (power != null && power.isPowerSaveMode()) {
            if (!paused) showNotification("En pausa por ahorro de batería. Vuelvo cuando lo quites.");
            paused = true;
            main.postDelayed(this::listen, 60_000L);
            return;
        }
        if (paused) { paused = false; showNotification("Esperando que digas «Salve»… (sin Internet)"); }
        try {
            final SpeechRecognizer capture = SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
            recognizer = capture;
            capture.setRecognitionListener(new RecognitionListener() {
                private boolean current() { return recognizer == capture && WakeWordService.this.current() && !conversationActive; }
                @Override public void onReadyForSpeech(Bundle params) { if (current()) showNotification("Escuchando la palabra Salve (local)."); }
                @Override public void onBeginningOfSpeech() { }
                @Override public void onRmsChanged(float rmsdB) { }
                @Override public void onBufferReceived(byte[] buffer) { }
                @Override public void onEndOfSpeech() { }
                @Override public void onPartialResults(Bundle partialResults) { }
                @Override public void onEvent(int eventType, Bundle params) { }
                @Override public void onResults(Bundle results) {
                    if (!current()) return;
                    failures = 0;
                    ArrayList<String> heard = results == null ? null : results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (heard != null) for (String phrase : heard) {
                        WakeWord.Hit hit = WakeWord.detect(phrase);
                        if (hit != null) { wake(hit.request); return; }
                    }
                    restart(250L);
                }
                @Override public void onError(int error) {
                    if (!current()) return;
                    switch (error) {
                        case SpeechRecognizer.ERROR_NO_MATCH:
                        case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                            failures = 0;
                            restart(250L);
                            return;
                        case SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE:
                        case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED:
                            showNotification("Falta el paquete de voz en español sin Internet. Instálalo en Ajustes de Android y vuelve a activarme.");
                            release();
                            stopSelf();
                            return;
                        case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                                release();
                                stopSelf();
                                return;
                            }
                            // El permiso sigue concedido: Android cortó el micro un momento (otra app en
                            // primer plano, multimedia…). Antes esto apagaba la escucha para siempre.
                            failures = Math.min(failures + 1, 5);
                            restart(Math.min(30_000L, 1000L << failures));
                            return;
                        default:
                            // Ocupado (otra app usa el micrófono) u otro fallo: espera creciente, hasta 30 s.
                            failures = Math.min(failures + 1, 5);
                            restart(Math.min(30_000L, 1000L << failures));
                    }
                }
            });
            String language = VoiceSelectionPolicy.speakerLanguageTag(Locale.getDefault(), "es-ES");
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
                    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
            capture.startListening(intent);
        } catch (RuntimeException unavailable) {
            Log.w(TAG, "No se pudo escuchar", unavailable);
            release();
            failures = Math.min(failures + 1, 5);
            main.postDelayed(this::listen, Math.min(30_000L, 1000L << failures));
        }
    }

    private void restart(long delayMs) {
        release();
        if (current()) main.postDelayed(this::listen, delayMs);
    }

    private void release() {
        SpeechRecognizer old = recognizer;
        recognizer = null;
        if (old != null) {
            try { old.cancel(); } catch (RuntimeException ignored) { }
            try { old.destroy(); } catch (RuntimeException ignored) { }
        }
    }

    /** A recognized word never conveys consent to open another capture or execute its trailing text. */
    private void wake(String ignored) {
        if (!current()) return;
        release();
        NotificationManager notifications = getSystemService(NotificationManager.class);
        if (notifications != null && current()) {
            Intent open = new Intent(this, salve.presentation.ui.MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent tap = PendingIntent.getActivity(this, 1, open,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            try {
                notifications.notify(NOTIFICATION + 1, new Notification.Builder(this, CHANNEL)
                        .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                        .setContentTitle("Posible detección de Salve")
                        .setContentText("Abre la aplicación y toca Hablar si quieres iniciar una conversación.")
                        .setContentIntent(tap).setTimeoutAfter(WAKE_GRACE_MS).setAutoCancel(true).build());
            } catch (RuntimeException ignoredFailure) { }
        }
        main.postDelayed(() -> { if (current() && !conversationActive) listen(); }, WAKE_GRACE_MS);
    }

    private void showNotification(String text) {
        NotificationManager notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(CHANNEL, "Palabra «Salve»", NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this, 0, new Intent(this, WakeWordService.class).setAction(STOP).putExtra(EXTRA_SESSION, authorized)
                        .setData(android.net.Uri.parse("salve://wake/stop/" + authorized)),
                PendingIntent.FLAG_IMMUTABLE);
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, salve.presentation.ui.MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification notification = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("Palabra Salve — estado local")
                .setContentText(text).setContentIntent(open).setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "Desactivar", stop).build()).build();
        if (foreground) {
            // Ya es servicio en primer plano: solo se cambia el texto. Volver a llamar a startForeground
            // desde segundo plano puede fallar en Android 14 y antes apagaba la escucha.
            try { notifications.notify(NOTIFICATION, notification); } catch (RuntimeException ignored) { }
            return;
        }
        try {
            if (Build.VERSION.SDK_INT >= 30) startForeground(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            else startForeground(NOTIFICATION, notification);
            foreground = true;
        } catch (RuntimeException notAllowed) {
            Log.w(TAG, "Android no permitió el servicio de micrófono ahora", notAllowed);
            authorized = null;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(ENABLED, false).apply();
            stopSelf();
        }
    }
}
