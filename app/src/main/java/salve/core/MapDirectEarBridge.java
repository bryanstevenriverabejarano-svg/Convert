package salve.core;

import android.content.Context;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import salve.core.identity.IdentityManager;
import salve.core.voice.DirectAudioReadiness;
import salve.core.voice.EarMode;

/** Narrow, local-only perception lease for the memory map. No chat dispatch, memory lookup,
 * reasoning turn or TTS call. Reuse the current motor; never create or switch a model. */
public final class MapDirectEarBridge implements AutoCloseable {
    private static final AtomicReference<MapDirectEarBridge> ACTIVE = new AtomicReference<>();
    private final Context app;
    private final MotorConversacional motor;
    private final long owner;
    private final DirectAudioReadiness.Request request;

    private MapDirectEarBridge(Context app, MotorConversacional motor, long owner) {
        this.app = app; this.motor = motor; this.owner = owner;
        request = motor.earRequest();
    }

    /** The caller must be a foreground explicit user gesture. The verified session is rechecked here. */
    public static MapDirectEarBridge open(Context context, long owner) {
        if (context == null || owner <= 0 || ACTIVE.get() != null) return null;
        Context app = context.getApplicationContext();
        IdentityManager identity = IdentityManager.get(app);
        MotorConversacional motor = MotorConversacional.current();
        if (!identity.privateAccess() || !verified(identity, owner) || motor == null
                || !motor.earModeUsable() || !motor.bf16EarRequired() || !quiet(motor)) return null;
        MapDirectEarBridge lease = new MapDirectEarBridge(app, motor, owner);
        return ACTIVE.compareAndSet(null, lease) ? lease : null;
    }

    private static boolean verified(IdentityManager identity, long owner) {
        return owner > 0 && identity.session().memoryVerificationStamp(System.currentTimeMillis()) == owner;
    }

    /** Do not disturb ongoing playback or borrow a new/unrelated engine. */
    private static boolean quiet(MotorConversacional motor) {
        try {
            TextToSpeech speech = motor.tts;
            return !motor.closed && (speech == null || !speech.isSpeaking());
        } catch (RuntimeException unavailable) { return false; }
    }

    public boolean allowed() {
        try {
            return ACTIVE.get() == this && MotorConversacional.current() == motor && quiet(motor)
                    && verified(IdentityManager.get(app), owner)
                    && motor.earModeUsable() && motor.bf16EarRequired();
        } catch (RuntimeException unavailable) { return false; }
    }

    public boolean preparationExpired() { return request.expired(SystemClock.elapsedRealtime()); }

    /** Worker-only; pinned BF16 preflight and existing RAM/thermal checks; no microphone yet. */
    public boolean prepare(BooleanSupplier stopped) {
        if (!allowed() || stopped.getAsBoolean() || preparationExpired()) return false;
        ModelResult prepared = motor.prepareEarRequest(request, () -> stopped.getAsBoolean() || !allowed());
        return prepared.isSuccess() && !stopped.getAsBoolean() && !preparationExpired() && ready();
    }

    /** Nonblocking recheck at recording admission, including actual text backend. */
    public boolean ready() {
        try { return allowed() && motor.earRequestReady(request) && GgufLlm.usesNpu(); }
        catch (RuntimeException unavailable) { return false; }
    }

    /** Worker-only, using the existing Silero gate + isolated EarMode prompt and pinned audio route. */
    public EarMode.Heard decode(byte[] wav, BooleanSupplier stopped) {
        if (wav == null || wav.length <= 44 || !ready() || stopped.getAsBoolean()) return null;
        EarMode.Heard heard = motor.hearPrepared(wav, request, () -> stopped.getAsBoolean() || !allowed());
        return stopped.getAsBoolean() || !allowed() ? null : heard;
    }

    /** Call only when the preparation or capture/decoding thread really terminated. */
    @Override public void close() { ACTIVE.compareAndSet(this, null); }
}
