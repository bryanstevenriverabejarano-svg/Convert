package salve.core.voice;

import java.text.Normalizer;
import java.util.Locale;
import salve.core.text.FastText;

/** Bounded foreground conversation turns. No microphone, audio, clock or model side effects. */
public final class VoiceConversationLoop {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[¿¡]");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("[¿?¡!.,;:]");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("(?:salve )?(?:deja de escuchar(?:me)?|ya no te necesito|puedes dejar de escuchar(?:me)?)");

    public static final long SESSION_LIMIT_MS = 10 * 60 * 1000L;
    // The recognizer normally reports speech end earlier; this bounds a stalled/long capture.
    public static final long CAPTURE_TIMEOUT_MS = 60 * 1000L;
    public static final long RESPONSE_TIMEOUT_MS = 120 * 1000L;
    public static final long SPEECH_TIMEOUT_MS = 120 * 1000L;
    public static final long ECHO_GUARD_MS = 300L;
    public static final int MAX_SILENCE_RETRIES = 2;
    public static final int MAX_TRANSIENT_RETRIES = 1;
    /** Quick restart when Android finalizes an unfinished clause; no concurrent recognizers. */
    public static final long FRAGMENT_REARM_MS = 350L;
    public static final int MAX_HELD_FRAGMENTS = 2;
    public static final int MAX_HELD_CHARACTERS = 360;
    public static final int MAX_TRANSCRIPT_CHARACTERS = 4000;
    /** Manos libres: sesión larga y paciencia con el silencio, para hablar sin mirar ni tocar la pantalla. */
    public static final long HANDS_FREE_SESSION_LIMIT_MS = 30 * 60 * 1000L;
    public static final long HANDS_FREE_SILENCE_PATIENCE_MS = 3 * 60 * 1000L;

    public enum State { STOPPED, LISTENING, THINKING, SPEAKING, COOLDOWN }
    public enum Action { NONE, LISTEN, SUBMIT, CONTINUE, WAIT, STOP }
    public enum RecognitionFailure { SILENCE, TRANSIENT, PERMISSION, UNAVAILABLE }
    public enum StopReason {
        USER, SESSION_LIMIT, NO_SPEECH, RECOGNIZER_ERROR, MICROPHONE_PERMISSION,
        RECOGNIZER_UNAVAILABLE, RESPONSE_TIMEOUT, RESPONSE_ERROR, SPEECH_TIMEOUT, AUDIO_UNAVAILABLE,
        AUDIO_ERROR, AUDIO_FOCUS, LIFECYCLE
    }

    public static final class Step {
        public final Action action;
        public final long token;
        public final String text;
        public final StopReason reason;

        private Step(Action action, long token, String text, StopReason reason) {
            this.action = action;
            this.token = token;
            this.text = text;
            this.reason = reason;
        }
    }

    private final boolean handsFree;
    /** Desde cuándo no se oye nada en manos libres; -1 si se acaba de oír a Bryan. */
    private long silentSince = -1L;

    /** Modo clásico: pocos reintentos de silencio y sesión de 10 minutos. */
    public VoiceConversationLoop() { this(false); }

    /**
     * @param handsFree sigue escuchando tras cada respuesta hasta que Bryan se despide o pasan
     *                  {@link #HANDS_FREE_SILENCE_PATIENCE_MS} sin oírle; sesión de hasta 30 minutos.
     */
    public VoiceConversationLoop(boolean handsFree) { this.handsFree = handsFree; }

    public boolean isHandsFree() { return handsFree; }

    private State state = State.STOPPED;
    private long tokenSequence;
    private long activeToken;
    private long sessionDeadline;
    private long lastNow = -1L;
    private long phaseDeadline;
    private int silenceRetries;
    private int transientRetries;
    private StopReason stopReason = StopReason.USER;
    /** Only one foreground conversation owns these provisional words. Never persisted to memory. */
    private String heldSpeech = "";
    private int heldFragments;

    public State state() { return state; }
    public long token() { return activeToken; }
    public StopReason stopReason() { return stopReason; }
    public boolean isActive() { return state != State.STOPPED; }
    public boolean owns(long token) { return isActive() && activeToken == token; }
    public boolean hasHeldSpeech() { return !heldSpeech.isEmpty(); }

    /** The adapter uses one timer for the nearest phase/session deadline. */
    public long nextDeadlineMillis() {
        return isActive() ? Math.min(sessionDeadline, phaseDeadline) : Long.MAX_VALUE;
    }

    public Step start(long now) {
        if (isActive() || !advanceClock(now)) return none();
        sessionDeadline = now + (handsFree ? HANDS_FREE_SESSION_LIMIT_MS : SESSION_LIMIT_MS);
        silenceRetries = transientRetries = 0;
        silentSince = -1L;
        clearHeldSpeech();
        return listen(now);
    }

    public Step recognized(long token, String transcript, long now) {
        if (!accepts(token, State.LISTENING)) return none();
        if (!advanceClock(now)) return stop(StopReason.LIFECYCLE);
        if (now >= sessionDeadline) return stop(StopReason.SESSION_LIMIT);
        if (now >= phaseDeadline) return recognitionFailed(token, RecognitionFailure.SILENCE, now);
        if (transcript != null && transcript.length() > MAX_TRANSCRIPT_CHARACTERS)
            return stop(StopReason.RESPONSE_ERROR);
        String text = transcript == null ? "" : transcript.trim();
        if (text.isEmpty()) return recognitionFailed(token, RecognitionFailure.SILENCE, now);
        // "Adiós, Salve" must stop even when a preceding clause was held.
        if (isStopCommand(text)) return stop(StopReason.USER);
        silenceRetries = transientRetries = 0;
        silentSince = -1L;
        String combined = heldSpeech.isEmpty() ? text : heldSpeech + " " + text;
        if (combined.length() > MAX_TRANSCRIPT_CHARACTERS) return stop(StopReason.RESPONSE_ERROR);
        if (heldFragments < MAX_HELD_FRAGMENTS
                && combined.length() <= MAX_HELD_CHARACTERS
                && looksIncomplete(combined)) {
            heldSpeech = combined;
            heldFragments++;
            state = State.COOLDOWN;
            phaseDeadline = now + FRAGMENT_REARM_MS;
            return step(Action.CONTINUE, combined, null);
        }
        clearHeldSpeech();
        return submit(combined, now);
    }

    /** Explicitly restart the existing Android recognizer after an unfinished fragment. */
    private Step submit(String text, long now) {
        state = State.THINKING;
        phaseDeadline = now + RESPONSE_TIMEOUT_MS;
        return step(Action.SUBMIT, text, null);
    }

    private Step submitHeldSpeech(long now) {
        String text = heldSpeech;
        clearHeldSpeech();
        silenceRetries = transientRetries = 0;
        silentSince = -1L;
        return submit(text, now);
    }

    private void clearHeldSpeech() {
        heldSpeech = "";
        heldFragments = 0;
    }

    /**
     * Conservative local heuristic, not semantic VAD. Only likely dangling phrases are
     * rearmed; other sentences are immediately submitted through the existing motor.
     */
    static boolean looksIncomplete(String transcript) {
        if (transcript == null) return false;
        String t = transcript.trim();
        if (t.isEmpty()) return false;
        if (t.endsWith("…") || t.endsWith("...") || t.endsWith(",") || t.endsWith(":")
                || t.endsWith(";") || t.endsWith("—") || t.endsWith("-")) return true;
        if (t.endsWith(".") || t.endsWith("?") || t.endsWith("!") || t.endsWith("؟")) return false;
        String normalized = REGEX_1.matcher(FastText.stripMarks(Normalizer.normalize(t.toLowerCase(Locale.ROOT), Normalizer.Form.NFD))).replaceAll("").trim();
        return normalized.matches("(?s).*(?:^|\\s)(?:y|o|pero|porque|aunque|que|como|cuando|si|"
                + "para|por|con|sin|de|del|a|en|el|la|los|las|un|una|al|mi|tu|su|"
                + "quiero|necesito)");
    }

    public Step recognitionFailed(long token, RecognitionFailure failure, long now) {
        if (!accepts(token, State.LISTENING)) return none();
        if (!advanceClock(now)) return stop(StopReason.LIFECYCLE);
        if (now >= sessionDeadline) return stop(StopReason.SESSION_LIMIT);
        switch (failure) {
            case SILENCE:
                // The recognizer found no following words: do not discard the last clause.
                if (hasHeldSpeech()) return submitHeldSpeech(now);
                if (handsFree) {
                    if (silentSince < 0) silentSince = now;
                    if (now - silentSince >= HANDS_FREE_SILENCE_PATIENCE_MS) return stop(StopReason.NO_SPEECH);
                    return waitUntil(now + 500L);
                }
                if (silenceRetries++ >= MAX_SILENCE_RETRIES) return stop(StopReason.NO_SPEECH);
                return waitUntil(now + 500L);
            case TRANSIENT:
                if (transientRetries++ >= MAX_TRANSIENT_RETRIES) return stop(StopReason.RECOGNIZER_ERROR);
                return waitUntil(now + 1500L);
            case PERMISSION: return stop(StopReason.MICROPHONE_PERMISSION);
            default: return stop(StopReason.RECOGNIZER_UNAVAILABLE);
        }
    }

    /** A reply without playable audio ends this voice session, while the adapter keeps its text. */
    public Step replied(long token, boolean audioQueued, long now) {
        if (!acceptsResponse(token)) return none();
        if (!advanceClock(now)) return stop(StopReason.LIFECYCLE);
        if (now >= sessionDeadline) return stop(StopReason.SESSION_LIMIT);
        if (now >= phaseDeadline) return stop(state == State.THINKING
                ? StopReason.RESPONSE_TIMEOUT : StopReason.SPEECH_TIMEOUT);
        if (!audioQueued) return stop(StopReason.AUDIO_UNAVAILABLE);
        if (state != State.SPEAKING) {
            state = State.SPEAKING;
            phaseDeadline = now + SPEECH_TIMEOUT_MS;
        }
        return step(Action.WAIT, "", null);
    }

    /** TTS engines may report start before the main-thread reply event reaches the adapter. */
    public Step speechStarted(long token, long now) {
        return replied(token, true, now);
    }

    public Step speechFinished(long token, boolean completed, long now) {
        if (!acceptsResponse(token)) return none();
        if (!advanceClock(now)) return stop(StopReason.LIFECYCLE);
        if (now >= sessionDeadline) return stop(StopReason.SESSION_LIMIT);
        if (now >= phaseDeadline) return stop(state == State.THINKING
                ? StopReason.RESPONSE_TIMEOUT : StopReason.SPEECH_TIMEOUT);
        if (!completed) return stop(StopReason.AUDIO_ERROR);
        return waitUntil(now + ECHO_GUARD_MS);
    }

    /** Invalidate immediately, then leave time for the stopped speaker's acoustic tail. */
    public Step interrupt(long now) {
        if (!isActive() || state == State.LISTENING) return none();
        if (!advanceClock(now)) return stop(StopReason.LIFECYCLE);
        if (now >= sessionDeadline) return stop(StopReason.SESSION_LIMIT);
        silenceRetries = transientRetries = 0;
        clearHeldSpeech();
        activeToken = ++tokenSequence;
        return waitUntil(now + ECHO_GUARD_MS);
    }

    public Step tick(long now) {
        if (!isActive()) return none();
        if (!advanceClock(now)) return stop(StopReason.LIFECYCLE);
        if (now >= sessionDeadline) return stop(StopReason.SESSION_LIMIT);
        if (now < phaseDeadline) return none();
        switch (state) {
            case LISTENING: return recognitionFailed(activeToken, RecognitionFailure.SILENCE, now);
            case THINKING: return stop(StopReason.RESPONSE_TIMEOUT);
            case SPEAKING: return stop(StopReason.SPEECH_TIMEOUT);
            case COOLDOWN: return listen(now);
            default: return none();
        }
    }

    public Step stop(StopReason reason) {
        if (!isActive()) return none();
        state = State.STOPPED;
        clearHeldSpeech();
        activeToken = ++tokenSequence;
        stopReason = reason;
        return step(Action.STOP, "", reason);
    }

    private Step listen(long now) {
        state = State.LISTENING;
        activeToken = ++tokenSequence;
        phaseDeadline = now + CAPTURE_TIMEOUT_MS;
        return step(Action.LISTEN, "", null);
    }

    private Step waitUntil(long deadline) {
        state = State.COOLDOWN;
        phaseDeadline = deadline;
        return step(Action.WAIT, "", null);
    }

    private boolean advanceClock(long now) {
        // The adapter uses elapsed realtime. A malformed clock must never open or extend capture.
        if (now < 0 || now < lastNow || now > Long.MAX_VALUE - HANDS_FREE_SESSION_LIMIT_MS) return false;
        lastNow = now;
        return true;
    }

    private boolean accepts(long token, State expected) {
        return owns(token) && state == expected;
    }

    private boolean acceptsResponse(long token) {
        return owns(token) && (state == State.THINKING || state == State.SPEAKING);
    }

    private Step none() { return step(Action.NONE, "", null); }
    private Step step(Action action, String text, StopReason reason) {
        return new Step(action, activeToken, text, reason);
    }

    public static boolean isStopCommand(String text) {
        if (text == null) return false;
        String clean = FastText.collapseSpaces(REGEX_2.matcher(FastText.stripMarks(Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD))).replaceAll("")
                .trim());
        // Despedidas dirigidas a ella («adiós, Salve»); «adiós» a secas puede ser parte de lo que cuenta.
        if (clean.matches("(?:adios|hasta luego|hasta manana|chao|chau|nos vemos|buenas noches|eso es todo|ya esta|para|basta)"
                + "(?: ya)?(?: gracias)? salve(?: gracias)?")) return true;
        if (REGEX_3.matcher(clean).matches()) return true;
        return clean.equals("termina modo voz") || clean.equals("termina el modo voz")
                || clean.equals("termina el modo de voz") || clean.equals("salir del modo voz")
                || clean.equals("salir del modo de voz") || clean.equals("cierra el modo voz")
                || clean.equals("cierra el modo de voz") || clean.equals("sal del modo voz")
                || clean.equals("sal del modo de voz");
    }
}
