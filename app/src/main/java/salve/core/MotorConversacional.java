package salve.core;

import android.content.Context;
import salve.core.mind.SelfActionLog;
import salve.core.mind.SkillLab;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Log;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.LinkedHashMap;
import java.util.Map;
import salve.core.cognition.CognitiveReply;
import salve.core.cognition.CognitivePrompt;
import salve.core.cognition.CognitiveTurn;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

import salve.core.cognitive.HipocampoSemantico;
import salve.core.cognitive.ReasoningEngine;
import salve.core.conversation.ConversationAnalysis;
import salve.core.conversation.ConversationRequestAnalyzer;
import salve.core.cognition.TurnObjective;
import salve.core.conversation.ConversationSession;
import salve.core.conversation.ReasoningPlan;
import salve.core.conversation.ReasoningPlanner;
import salve.core.conversation.ResponseLimiter;
import salve.core.evaluation.ConversationQualityEvaluator;
import salve.core.evaluation.TurnQualityAssessment;
import salve.core.memory.ConversationMemoryGrounding;
import salve.core.conversation.DeviceClockContext;
import salve.core.memory.MemoryWritePolicy;
import salve.core.memory.LessonVocabulary;
import salve.core.conversation.TurnFocus;
import salve.core.memory.MemoryProfileFact;
import salve.core.memory.MemoryForgetRequest;
import salve.core.memory.PendingMemoryDeletion;
import salve.core.tools.PendingToolAction;
import salve.core.voice.VoiceResponsePolicy;
import salve.core.voice.VoiceTurnGate;
import salve.core.voice.VoiceProfile;
import salve.core.voice.VoiceProfileStore;
import salve.core.voice.VoiceSelectionPolicy;
import salve.core.conversation.AuthorReviewerCodeCoordinator;
import salve.core.conversation.ConversationModelRouter;
import salve.core.visual.VisualMemoryRecord;
import salve.core.visual.VisualMemoryRepository;
import salve.avatar.AvatarMotionController;
import salve.avatar.AvatarMotionProtocol;
import salve.presentation.ui.GaleriaVisualActivity;
import salve.services.SalveAccessibilityService;
import salve.services.SistemaSensorial;
import salve.services.VideoAnalysisManager;
import salve.core.text.FastText;

/**
 * MotorConversacional v6 — Con Escudos Anti-Bucle y Auto-Programación
 * 
 * Integra razonamiento puro mediante Vectores, Grafos Causales,
 * Asimilación de la Red y Escudos de seguridad para evitar degradación.
 */
public class MotorConversacional {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("^salve ");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("(?:juega|ponte a jugar|vete a jugar)(?: un rato| un poco)?(?: tu sola| sola| por tu cuenta)?");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("[^a-z0-9 ]");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile("(salve )?(analiza(la)?|mira(la)?|revisa(la)?|procesa(la)?|usa gemini|usa la nube)( la foto| esta foto| esa foto)?( en| con| para| desde)? ?(la nube|gemini|esta foto|la foto)?( por favor)?");
    private static final java.util.regex.Pattern REGEX_5 = java.util.regex.Pattern.compile(".*\\b(nube|gemini)\\b.*");
    private static final java.util.regex.Pattern REGEX_6 = java.util.regex.Pattern.compile("[^a-záéíóúñ]");
    private static final java.util.regex.Pattern REGEX_7 = java.util.regex.Pattern.compile("[.,!?¿¡\"]");


    static final String TAG = "Salve/MotorConv";

    final Context context;
    final MemoriaEmocional memoria;
    private final DiarioSecreto diario;
    final IntentRecognizer intentRecognizer;
    private final ModuloInterpretacionSemantica moduloInterpretacion;
    final SalveLLM llm;
    private volatile String lastConversationProvider;
    private volatile String lastDisplayedModelOrigin;
    volatile ModelResult lastConversationResult;
    String cognitiveCore;
    final GeminiService gemini;
    final MemoriaProcedimental cerebelo;
    private final CortexSeguridad cortexSeguridad;

    private HipocampoSemantico hipocampo;
    private SistemaSensorial sensores;
     boolean conversationForeground;
    private ReasoningEngine motorRazonamiento;
    salve.core.reasoning.CausalMemory memoriaCausal;

    boolean jugandoAjedrez = false;
    GestorAjedrez gestorAjedrez;

    private int mensajesEnSesion = 0;
    private final SharedPreferences preferencias;
    TextToSpeech tts;
    private volatile boolean usingNeuralVoice;
    /** Su motor falló al arrancar en esta sesión: no se reintenta hasta reabrir la app. */
    volatile boolean neuralVoiceBroken;
    private final Runnable neuralVoiceChanged = () -> new android.os.Handler(android.os.Looper.getMainLooper()).post(this::cambiarMotorDeVoz);

    /** Crea el TextToSpeech de Salve: su voz neuronal si está lista y activada; si no, la de Android. */
    private synchronized void crearVoz() {
        final TextToSpeech[] created = new TextToSpeech[1];
        TextToSpeech.OnInitListener ready = status -> new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            if (closed || this.tts == null || this.tts != created[0]) return;
            if (status == TextToSpeech.SUCCESS) {
                this.tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) {
                        salve.core.voice.VoicePlaybackJournal.event(id, "TTS_STARTED", 0);
                        dispatchSpeechEvent(id, () -> AvatarMotionController.get().speechStart(avatarSession, id), 1);
                    }
                    @Override public void onRangeStart(String id, int start, int end, int frame) {
                        dispatchSpeechEvent(id, () -> AvatarMotionController.get().speechRange(avatarSession, id, start, end), 0);
                    }
                    @Override public void onDone(String id) {
                        salve.core.voice.VoicePlaybackJournal.event(id, "TTS_DONE", 0);
                        salve.core.voice.VoicePlaybackJournal.finish(id, "COMPLETADA");
                        finishSpeech(id, true, salve.core.voice.VoiceDiagnosticLog.Event.TTS_DONE, 0);
                    }
                    @Override public void onError(String id) {
                        salve.core.voice.VoicePlaybackJournal.event(id, "TTS_ERROR", 0);
                        salve.core.voice.VoicePlaybackJournal.finish(id, "ERROR");
                        finishSpeech(id, false, salve.core.voice.VoiceDiagnosticLog.Event.TTS_ERROR, 0);
                        failNeuralVoice(created[0]);
                    }
                    @Override public void onError(String id, int errorCode) {
                        salve.core.voice.VoicePlaybackJournal.event(id, "TTS_ERROR_CODE", errorCode);
                        salve.core.voice.VoicePlaybackJournal.finish(id, "ERROR");
                        finishSpeech(id, false, salve.core.voice.VoiceDiagnosticLog.Event.TTS_ERROR_CODE, errorCode);
                        failNeuralVoice(created[0]);
                    }
                    @Override public void onStop(String id, boolean interrupted) {
                        salve.core.voice.VoicePlaybackJournal.event(id, "TTS_STOPPED", interrupted ? 1 : 0);
                        salve.core.voice.VoicePlaybackJournal.finish(id, "INTERRUMPIDA");
                        finishSpeech(id, false, salve.core.voice.VoiceDiagnosticLog.Event.TTS_STOPPED, interrupted ? 1 : 0);
                    }
                });
                applyConfiguredVoice();
            } else if (usingNeuralVoice) {
                // Su motor no arrancó: en esta sesión vuelve a la voz de Android para no quedarse muda.
                Log.w(TAG, "La voz neuronal no arrancó; uso la voz de Android");
                neuralVoiceBroken = true;
                cambiarMotorDeVoz();
            }
        });
        // Con la voz neuronal lista, Salve habla con su propio motor; si no, con el de Android.
        boolean neural = !neuralVoiceBroken && salve.core.voice.NeuralVoice.active(context);
        created[0] = neural ? new TextToSpeech(context, ready, context.getPackageName()) : new TextToSpeech(context, ready);
        // AudioAttributes belong to this TextToSpeech instance, not the previous engine.
        speechRouteUsage = null;
        this.tts = created[0];
        usingNeuralVoice = neural;
    }

    /** Never replay failed speech: keep the chat, and use the existing configured voice policy next time. */
    private void failNeuralVoice(TextToSpeech failed) {
        toolHandler.post(() -> {
            synchronized (MotorConversacional.this) {
                if (closed || failed == null || tts != failed || !usingNeuralVoice || neuralVoiceBroken) return;
                neuralVoiceBroken = true;
                Log.w(TAG, "La síntesis neuronal falló; no se reenvía el texto. Se revisa la voz configurada.");
                cambiarMotorDeVoz();
            }
        });
    }

    /** Cambia de motor si hace falta (voz neuronal descargada, activada o desactivada). */
    private synchronized void cambiarMotorDeVoz() {
        boolean wanted = !neuralVoiceBroken && salve.core.voice.NeuralVoice.active(context);
        if (closed || wanted == usingNeuralVoice) return;
        TextToSpeech old = tts;
        tts = null;
        ttsReady = false;
        if (old != null) { try { old.stop(); old.shutdown(); } catch (RuntimeException ignored) { } }
        crearVoz();
    }
    private volatile boolean ttsReady;
    private final VoiceProfileStore voiceProfiles;
    final salve.avatar.AvatarDesignTool avatarDesignTool;
    private volatile VoiceProfile voiceProfile;
    private volatile String activeVoiceDescription = "Voz: esperando el motor de Android";
    private volatile boolean listening;
    volatile boolean closed;
    // Only the visible conversation opts in; background workers do not drive the character.
    volatile AvatarMotionController.Session avatarSession;
    final ThreadLocal<Long> avatarTurn = new ThreadLocal<>();
    final ThreadLocal<Long> voiceTurn = new ThreadLocal<>();
    private final VoiceTurnGate voiceTurnGate = new VoiceTurnGate();
    private long utteranceSequence;
    private volatile String activeUtterance;
    private Runnable typedSpeechProbe;
    private final salve.core.voice.LiveVoiceChannel liveVoiceChannel = new salve.core.voice.LiveVoiceChannel();
    final ThreadLocal<salve.core.voice.LiveVoiceChannel.Ticket> liveVoiceTurn = new ThreadLocal<>();
    private final ThreadLocal<salve.core.voice.VoiceReplyBatch<PendingVoiceResponse>> liveVoiceBatch = new ThreadLocal<>();
    private final ThreadLocal<String> mathRecoveryAudit = new ThreadLocal<>();
    String currentMathRecoveryAudit(){return mathRecoveryAudit.get();}
    private final ThreadLocal<String> pendingPublicImageKey = new ThreadLocal<>();
    void setPublicImagePreviewTag(String key) {
        if (salve.core.research.TransientPublicImagePreview.validKey(key)) pendingPublicImageKey.set(key);
    }
    private static String appendPublicImage(String message, String key) {
        String tag=salve.core.research.PublicImagePreviewProtocol.tag(key);
        return tag.isEmpty()?message:message+"\n\n"+tag;
    }

    private final ThreadLocal<Boolean> silentVoiceReplies = new ThreadLocal<>();
    private final salve.core.voice.ChatReadAloud chatReadAloud = new salve.core.voice.ChatReadAloud();

    public boolean readsTypedReplies() { return chatReadAloud.enabled(); }
    public synchronized void setReadsTypedReplies(boolean enabled) {
        chatReadAloud.setEnabled(enabled);
        if (!enabled && !liveVoiceChannel.isActive()) stopVoicePlayback();
    }
    private boolean mayReadChatReply() {
        return chatReadAloud.allows(liveVoiceTurn.get() != null);
    }
    private salve.core.voice.LiveVoiceChannel.Ticket activeUtteranceOwner;

    private static final class PendingVoiceResponse {
        final String text, publicImageKey;
        final AvatarMotionProtocol.Result motion;
        final boolean record, publish, privateResponse;
        PendingVoiceResponse(String text, AvatarMotionProtocol.Result motion, boolean record,
                             boolean publish, boolean privateResponse, String publicImageKey) {
            this.text = text; this.motion = motion; this.record = record; this.publicImageKey=publicImageKey;
            this.publish = publish; this.privateResponse = privateResponse;
        }
    }

    /** Preserve ownership across a task without leaking it into the next task on that thread. */
     void withVoiceContext(salve.core.voice.LiveVoiceChannel.Ticket owner,
                                  salve.core.voice.VoiceReplyBatch<PendingVoiceResponse> batch,
                                  Runnable action) {
        withVoiceContext(owner, batch, false, action);
    }

     void withVoiceContext(salve.core.voice.LiveVoiceChannel.Ticket owner,
                                  salve.core.voice.VoiceReplyBatch<PendingVoiceResponse> batch,
                                  boolean silent, Runnable action) {
        salve.core.voice.LiveVoiceChannel.Ticket previousOwner = liveVoiceTurn.get();
        salve.core.voice.VoiceReplyBatch<PendingVoiceResponse> previousBatch = liveVoiceBatch.get();
        Boolean previousSilent = silentVoiceReplies.get();
        Long previousVoice = voiceTurn.get(), previousAvatar = avatarTurn.get();
        if (owner == null) liveVoiceTurn.remove(); else liveVoiceTurn.set(owner);
        if (batch == null) liveVoiceBatch.remove(); else liveVoiceBatch.set(batch);
        if (silent) silentVoiceReplies.set(true); else silentVoiceReplies.remove();
        voiceTurn.remove();
        avatarTurn.remove();
        try { action.run(); }
        finally {
            if (previousOwner == null) liveVoiceTurn.remove(); else liveVoiceTurn.set(previousOwner);
            if (previousBatch == null) liveVoiceBatch.remove(); else liveVoiceBatch.set(previousBatch);
            if (previousSilent == null) silentVoiceReplies.remove(); else silentVoiceReplies.set(previousSilent);
            if (previousVoice == null) voiceTurn.remove(); else voiceTurn.set(previousVoice);
            if (previousAvatar == null) avatarTurn.remove(); else avatarTurn.set(previousAvatar);
        }
    }

    /** One registration, one release, including a rejected post or an unhandled tool proposal. */
    final class VoiceContinuation {
        private final salve.core.voice.LiveVoiceChannel.Ticket owner = liveVoiceTurn.get();
        private final salve.core.voice.VoiceReplyBatch<PendingVoiceResponse> batch = liveVoiceBatch.get();
        private final boolean silent = Boolean.TRUE.equals(silentVoiceReplies.get());
        private final boolean spokenInput = chatReadAloud.isExplicitVoiceInput();
        private final boolean retained = batch != null && batch.retain();
        private final java.util.concurrent.atomic.AtomicBoolean completed = new java.util.concurrent.atomic.AtomicBoolean();

        void run(Runnable action) {
            if (!completed.compareAndSet(false, true)) return;
            try {
                chatReadAloud.withInput(spokenInput, () -> withVoiceContext(owner, batch, silent, () -> {
                    if (closed || (owner != null && !liveVoiceChannel.owns(owner))
                            || (batch != null && !retained)) return;
                    try { action.run(); }
                    catch (RuntimeException error) {
                        if (owner == null) throw error;
                        hablar("No pude completar esta parte de la petición. Puedes volver a intentarlo.");
                    }
                }));
            } finally { if (retained) batch.complete(); }
        }

        void abandon() {
            if (completed.compareAndSet(false, true) && retained) batch.complete();
        }
    }


    private <T> void enqueueConversationTask(ColamensajesCognitivos.Prioridad priority, String label,
                                            java.util.concurrent.Callable<T> action) {
        VoiceContinuation continuation = new VoiceContinuation();
        try {
            ColamensajesCognitivos.getInstance().enviarAsincronico(priority, label, () -> {
                continuation.run(() -> {
                    try { action.call(); }
                    catch (Exception error) {
                        hablar("No pude completar esa tarea. Revisa el resultado antes de volver a intentarlo.");
                    }
                });
                return null;
            });
        } catch (RuntimeException rejected) {
            continuation.abandon();
            throw rejected;
        }
    }

     <T> void startConversationCallback(java.util.function.Consumer<java.util.function.Consumer<T>> start,
                                                java.util.function.Consumer<T> result) {
        VoiceContinuation continuation = new VoiceContinuation();
        if (!isVoiceContextCurrent()) { continuation.abandon(); return; }
        try { start.accept(value -> continuation.run(() -> result.accept(value))); }
        catch (RuntimeException unavailable) {
            continuation.run(() -> hablar("No pude iniciar esa herramienta. Puedes volver a intentarlo."));
        }
    }

     void publishConversationWeb(String title, String html, GestorDespliegueWeb.WebDeployCallback result) {
        VoiceContinuation continuation = new VoiceContinuation();
        if (!isVoiceContextCurrent()) { continuation.abandon(); return; }
        try {
            new GestorDespliegueWeb().publicarHTML(title, html, new GestorDespliegueWeb.WebDeployCallback() {
                @Override public void onExito(String url) { continuation.run(() -> result.onExito(url)); }
                @Override public void onError(String error) { continuation.run(() -> result.onError(error)); }
            });
        } catch (RuntimeException unavailable) {
            continuation.run(() -> result.onError("No se pudo iniciar el despliegue."));
        }
    }

     boolean deferLegacyVoiceFlow() {
        if (liveVoiceTurn.get() == null) return false;
        hablar("Ese flujo todavía necesita el chat escrito para mostrar sus pasos y resultados. "
                + "No lo he iniciado desde el modo voz.");
        return true;
    }

     boolean isVoiceContextCurrent() {
        salve.core.voice.LiveVoiceChannel.Ticket owner = liveVoiceTurn.get();
        return !closed && (owner == null || liveVoiceChannel.owns(owner));
    }
    final ExecutorService conversationExecutor = Executors.newSingleThreadExecutor();
    final ConversationSession conversationSession;
    final salve.data.tasks.RoomConversationResearchStore conversationResearch;
    private String lastCheckpointWarning = "";
    final VisualMemoryRepository visualMemories;
    // Metadata only; a separate bitmap is opened and released for each inference.
    volatile VisualMemoryRecord activePhoto;
    private volatile java.util.function.Consumer<VisualMemoryRecord> photoListener;
    final salve.core.research.ResearchConversation researchConversation =
            new salve.core.research.ResearchConversation();
    private final DeviceClockContext deviceClock = new DeviceClockContext();
    private final salve.core.finance.PersonalBudgetService personalBudget;
    /** Módulo Vida: gym (Hevy), sueño, comidas y horario; solo en este móvil. */
    private final salve.core.vida.VidaService vida;
    final GoalAutonomyRuntime goalAutonomy;
    private volatile MindRuntime mindRuntime;
    /** Permiso explícito de Bryan para enviar la foto activa a Gemini una sola vez. */
    private volatile boolean cloudPhotoOnce;

    /** Mente persistente (modelo de sí misma, memoria semántica, sorpresa). Carga diferida fuera del constructor. */
     MindRuntime mind() {
        MindRuntime value = mindRuntime;
        if (value == null) mindRuntime = value = MindRuntime.get(context);
        return value;
    }
    MindRuntime existingMindForReplay() { return mindRuntime; }
    final AutonomousToolRuntime autonomousTools;
    volatile PendingToolAction pendingToolAction;
    final android.os.Handler toolHandler = new android.os.Handler(android.os.Looper.getMainLooper());
     java.util.function.Consumer<Boolean> routineStepCompletion;
     long routineStepVersion;
     long activeRoutineEpoch;
    final java.util.concurrent.atomic.AtomicLong routineCancellationEpoch = new java.util.concurrent.atomic.AtomicLong();
     PendingMemoryDeletion pendingMemoryDeletion;


    // Interfaz para enviar la respuesta de texto a la pantalla
    public interface SalveListener {
        void onHablar(String texto);
    }
    public interface VoiceConversationListener extends salve.core.voice.LiveVoiceChannel.Listener { }
     SalveListener listener;

    public void setListener(SalveListener listener) {
        this.listener = listener;
    }

    /** Texto que Salve está escribiendo ahora (null: ya no hay borrador). */
    public interface DraftListener { void onBorrador(String textoParcial); }
    private volatile DraftListener draftListener;
    public void setDraftListener(DraftListener listener) { this.draftListener = listener; }

    /** Lo que Salve está haciendo ahora mismo («Buscando referencias de «gorila»…»), para enseñarlo mientras piensa. */
    public interface ActivityListener { void onActividad(String estado); }
    private volatile ActivityListener activityListener;
    public void setActivityListener(ActivityListener listener) { this.activityListener = listener; }

    /** Páginas que leyó en la búsqueda de este turno: van al final de su respuesta para contrastarlas con Bryan. */
    final java.util.List<String[]> turnSources = new java.util.concurrent.CopyOnWriteArrayList<>();

     void estado(String what) {
        salve.core.trace.ExecutionTrace.note("ESTADO", what);
        salve.core.web.SearchLive.activity(what);
        ActivityListener l = activityListener;
        if (l != null && what != null) try { l.onActividad(what); } catch (RuntimeException ignored) { }
    }
    /** Frases leídas por flujo mientras se escribían → id de enunciado y turno del avatar. */
    private final java.util.Map<String, Long> streamUtterances = new java.util.concurrent.ConcurrentHashMap<>();
    /** La respuesta final ya se leyó en voz alta mientras se escribía: no se repite. */
    private final ThreadLocal<Boolean> spokenWhileWriting = new ThreadLocal<>();

    public synchronized void setAvatarSession(AvatarMotionController.Session session) {
        activeUtterance = null;
        if (avatarSession != null) AvatarMotionController.get().closeSession(avatarSession);
        avatarSession = session;
    }

    /** El motor vivo de este proceso, si lo hay: lo usa el sueño para que Salve se examine sola. */
    private static volatile java.lang.ref.WeakReference<MotorConversacional> current = new java.lang.ref.WeakReference<>(null);
    static MotorConversacional current() {
        MotorConversacional motor = current.get();
        return motor == null || motor.closed ? null : motor;
    }

    /** Public visual gallery: a foreground button asks the resident model to select a temporary cue.
     * Uses the existing serialized conversation executor and resident-only isolated scene admission.
     * No user text, memory, identity, network, download or change of model is needed. */
    public static void previewAvatarExpression(salve.avatar.AvatarGrowthTimeline.Stage stage,
            java.util.function.BooleanSupplier uiCurrent,
            java.util.function.Consumer<salve.core.scene.AvatarExpressionChoice.Choice> completed) {
        previewAvatarExpression(stage,salve.core.scene.AvatarExpressionChoice.Situation.FREE,uiCurrent,completed);
    }
    public static void previewAvatarExpression(salve.avatar.AvatarGrowthTimeline.Stage stage,
            salve.core.scene.AvatarExpressionChoice.Situation situation,
            java.util.function.BooleanSupplier uiCurrent,
            java.util.function.Consumer<salve.core.scene.AvatarExpressionChoice.Choice> completed) {
        MotorConversacional motor=current();
        if(motor==null||motor.llm==null){completed.accept(salve.core.scene.AvatarExpressionChoice.Choice.failure(salve.core.scene.CoverScene.Status.MODEL_NOT_RESIDENT));return;}
        java.util.function.BooleanSupplier current=()->!motor.closed&&MotorConversacional.current()==motor&&uiCurrent.getAsBoolean();
        if(!current.getAsBoolean()){completed.accept(salve.core.scene.AvatarExpressionChoice.Choice.failure(salve.core.scene.CoverScene.Status.CANCELLED));return;}
        try{motor.conversationExecutor.execute(()->{
            if(!current.getAsBoolean()){completed.accept(salve.core.scene.AvatarExpressionChoice.Choice.failure(salve.core.scene.CoverScene.Status.CANCELLED));return;}
            motor.goalAutonomy.beginUserTurn();
            salve.core.scene.AvatarExpressionChoice.Choice choice;
            try{choice=salve.core.scene.AvatarExpressionChoice.propose(stage,situation,current,
                    (prompt,grammar)->motor.llm.generateResidentSceneText(prompt,grammar,current));}
            catch(RuntimeException ignored){choice=salve.core.scene.AvatarExpressionChoice.Choice.failure(salve.core.scene.CoverScene.Status.ERROR);}
            finally{motor.goalAutonomy.endUserTurn();}
            completed.accept(current.getAsBoolean()?choice:salve.core.scene.AvatarExpressionChoice.Choice.failure(salve.core.scene.CoverScene.Status.CANCELLED));
        });}catch(java.util.concurrent.RejectedExecutionException ignored){completed.accept(salve.core.scene.AvatarExpressionChoice.Choice.failure(salve.core.scene.CoverScene.Status.CANCELLED));}
    }

    public MotorConversacional(Context context, MemoriaEmocional memoria, DiarioSecreto diario) {
        this.context  = context;
        current = new java.lang.ref.WeakReference<>(this);
        this.conversationSession = new ConversationSession(new salve.core.conversation.FileConversationStore(
                new java.io.File(context.getNoBackupFilesDir(), "conversation/recent.bin")));
        this.conversationResearch = new salve.data.tasks.RoomConversationResearchStore(
                salve.data.db.MemoriaDatabase.getInstance(context),
                () -> salve.data.sync.CloudSyncManager.isEnabled(context));
        this.visualMemories = new VisualMemoryRepository(context);
        this.goalAutonomy = GoalAutonomyRuntime.get(context);
        this.autonomousTools = AutonomousToolRuntime.get(context);
        this.personalBudget = new salve.core.finance.PersonalBudgetService(new java.io.File(context.getNoBackupFilesDir(), "finance/personal-budget.json"));
        this.vida = salve.core.vida.VidaRuntime.get(context);
        this.voiceProfiles = new VoiceProfileStore(context);
        this.voiceProfile = voiceProfiles.load();
        this.avatarDesignTool = new salve.avatar.AvatarDesignTool(context.getApplicationContext());
        this.memoria  = memoria;
        this.diario   = diario;
        this.goalAutonomy.setIdentityEvidenceSupplier(() -> this.memoria == null ? ""
                : this.memoria.recuperarContextoConversacional(
                        "Salve identidad propósito capacidades configuración recuerdos aprendizajes experiencias sobre quién es")
                        .getContext());
        this.intentRecognizer     = new IntentRecognizer(context);
        this.moduloInterpretacion = new ModuloInterpretacionSemantica();
        this.cerebelo = new MemoriaProcedimental(context);
        this.gemini = GeminiService.getInstance(context);

        this.sensores = new SistemaSensorial(context);
        this.motorRazonamiento = new ReasoningEngine();
        // Memoria causal: lo que Bryan explica («X porque Y», «si X, Y») alimenta el motor de razonamiento.
        this.memoriaCausal = new salve.core.reasoning.CausalMemory(motorRazonamiento,
                new java.io.File(context.getFilesDir(), "causal_memory.tsv"));
        this.gestorAjedrez = new GestorAjedrez(context);

        SalveLLM tmpLlm = null;
        try { tmpLlm = SalveLLM.getInstance(context); } catch (Exception e) { Log.e(TAG, "SalveLLM no disponible", e); }
        this.llm = tmpLlm;
        this.cortexSeguridad = new CortexSeguridad(this.llm, this.memoria);
        // Móvil con RAM de sobra (S24 Ultra): pasa una vez a Gemma 4 E4B por Wi-Fi; si no carga, sigue E2B.
        if (this.llm != null) AutoModelUpgrade.maybeUpgrade(context);

        try {
            EmbeddingsIndex index = EmbeddingsIndex.get(context);
            this.hipocampo = new HipocampoSemantico(context, index);
        } catch (Exception e) {
            Log.e(TAG, "Fallo al inicializar Hipocampo", e);
        }

        this.preferencias = context.getSharedPreferences("config_salve", Context.MODE_PRIVATE);

        crearVoz();
        // Voz neuronal descargada o activada/desactivada: se cambia de motor sin reiniciar la app.
        salve.core.voice.NeuralVoice.addChangeListener(neuralVoiceChanged);
        conversationExecutor.execute(conversationSession::loadSaved);
    }

    /** Current user input is diagnostic context only on its conversation thread. */
    private final ThreadLocal<String> auditTurnInput = new ThreadLocal<>();
    private final ThreadLocal<salve.core.conversation.ConversationOutcomeEvidence> deliveryEvidence =
            new ThreadLocal<>();
    private final ThreadLocal<salve.core.identity.TurnDispatchContext> turnParticipant = new ThreadLocal<>();
    private final ThreadLocal<Long> reportOwnerStamp = new ThreadLocal<>();
    private final ThreadLocal<Boolean> curiosityChoiceUsed = new ThreadLocal<>();

    /** Report authority must be from this turn; never infer it from a speaker alias or re-authentication. */
    boolean reportOwnerAuthorized() {
        Long stamp = reportOwnerStamp.get();
        return stamp != null && salve.core.reports.SelfReport.authorized(
                salve.core.identity.IdentityManager.get(context).session(), stamp, false,
                System.currentTimeMillis());
    }

    private salve.core.identity.TurnDispatchContext currentParticipant() {
        salve.core.identity.TurnDispatchContext participant = turnParticipant.get();
        return participant == null ? salve.core.identity.TurnDispatchContext.unknown(salve.core.identity.PeopleGraph.DEFAULT_CREATOR_NAME) : participant;
    }

    /** Controller-owned evidence only, from the worker processing this turn. */
    void attachDeliveryEvidence(salve.core.conversation.ConversationOutcomeEvidence evidence) {
        if (evidence != null) deliveryEvidence.set(evidence);
    }

    public void procesarEntrada(String entrada, boolean entradaPorVoz) {
        encolarEntrada(entrada, entradaPorVoz, false);
    }

    /** The UI and canonical writer share this explicitly dispatched episode, not timestamps. */
    public void procesarEntradaConEpisodio(String entrada, boolean entradaPorVoz, salve.core.memory.EpisodeOrigin origin) {
        encolarEntrada(entrada, entradaPorVoz, false, origin);
    }

    /** The UI has already classified this turn; keep it private even if pending state changes. */
    public void procesarEntradaPresupuesto(String entrada, boolean entradaPorVoz) {
        encolarEntrada(entrada, entradaPorVoz, true);
    }

    /** A live session owns its callbacks; normal chat/history and private routes remain shared. */
    public synchronized void procesarEntradaVoz(String entrada, long token, VoiceConversationListener listener) {
        if (closed || entrada == null || entrada.trim().isEmpty()) return;
        // La voz puede venir de cualquiera en la habitación: sin verificación reciente, hay duda.
        salve.core.identity.IdentityManager.get(context).session().onVoiceSession(System.currentTimeMillis());
        cancelarTurnoVoz();
        salve.core.voice.LiveVoiceChannel.Ticket ticket = liveVoiceChannel.open(token, listener);
        salve.core.voice.VoiceReplyBatch<PendingVoiceResponse> batch = new salve.core.voice.VoiceReplyBatch<>(response ->
                toolHandler.post(() -> withVoiceContext(ticket, null, () -> {
                    if (!liveVoiceChannel.owns(ticket) || closed) return;
                    if (response == null) {
                        String missing = "Esta petición no devolvió una respuesta hablada. Puedes consultar el resultado en pantalla.";
                        deliverResponse(missing, AvatarMotionProtocol.parse(missing), false, true, false);
                    } else {
                        if(response.publicImageKey!=null)setPublicImagePreviewTag(response.publicImageKey);
                        try { deliverResponse(response.text, response.motion, response.record, response.publish, response.privateResponse); }
                        finally { pendingPublicImageKey.remove(); }
                    }
                })));
        liveVoiceTurn.set(ticket); // Urgent stop commands can reply before entering the executor.
        liveVoiceBatch.set(batch);
        try { encolarEntrada(entrada, true, false, ticket, batch); }
        finally { liveVoiceTurn.remove(); liveVoiceBatch.remove(); batch.complete(); }
    }

    /** Stops voice output and revokes callbacks; it does not abort native model inference. */
    public synchronized void cancelarTurnoVoz() {
        liveVoiceChannel.cancel();
        pendingTone=null;
        activeUtteranceOwner = null;
        if (!closed) beginVoiceTurn();
    }

    public boolean isVoiceReady() { return !closed && ttsReady; }

    public synchronized String getRecognitionLanguageTag() {
        VoiceSelectionPolicy.Choice choice = VoiceSelectionPolicy.select(getVoiceChoices(), voiceProfile);
        return VoiceSelectionPolicy.recognitionLanguageTag(choice);
    }

     void encolarEntrada(String entrada, boolean entradaPorVoz, boolean forcePrivateBudget) {
        encolarEntrada(entrada, entradaPorVoz, forcePrivateBudget, salve.core.memory.EpisodeOrigin.dispatch(entradaPorVoz));
    }

     void encolarEntrada(String entrada, boolean entradaPorVoz, boolean forcePrivateBudget, salve.core.memory.EpisodeOrigin origin) {
        encolarEntrada(entrada, entradaPorVoz, forcePrivateBudget, null, null, origin);
    }

     void encolarEntrada(String entrada, boolean entradaPorVoz, boolean forcePrivateBudget,
                                salve.core.voice.LiveVoiceChannel.Ticket ticket,
                                salve.core.voice.VoiceReplyBatch<PendingVoiceResponse> batch) {
        encolarEntrada(entrada, entradaPorVoz, forcePrivateBudget, ticket, batch,
                salve.core.memory.EpisodeOrigin.dispatch(entradaPorVoz));
    }

     private void encolarEntrada(String entrada, boolean entradaPorVoz, boolean forcePrivateBudget,
                                salve.core.voice.LiveVoiceChannel.Ticket ticket,
                                salve.core.voice.VoiceReplyBatch<PendingVoiceResponse> batch,
                                salve.core.memory.EpisodeOrigin origin) {
        chatReadAloud.withInput(entradaPorVoz, () -> encolarEntradaConLectura(entrada, entradaPorVoz,
                forcePrivateBudget, ticket, batch, origin));
    }

    private void encolarEntradaConLectura(String entrada, boolean entradaPorVoz, boolean forcePrivateBudget,
                                salve.core.voice.LiveVoiceChannel.Ticket ticket,
                                salve.core.voice.VoiceReplyBatch<PendingVoiceResponse> batch,
                                salve.core.memory.EpisodeOrigin origin) {
        if (origin == null || !origin.isCanonicalMemory() || !origin.matchesInput(entradaPorVoz)) throw new IllegalArgumentException("Origen de episodio inválido");
        if (closed || entrada == null || entrada.trim().isEmpty()) return;
        final boolean literalMemoryEnvelope = salve.core.memory.ExplicitMemorySave.literalPayload(entrada) != null;
        // Invalid scene requests also fail closed before generic or private-memory dispatch.
        if(!literalMemoryEnvelope&&(salve.core.scene.CoverScene.requested(entrada)||salve.core.scene.ObjectLabModel.requested(entrada))){
            if(batch!=null)batch.complete();return;
        }
        // Explicit local memory inspection must never reach public research, a
        // learned action, a task parser, or the ordinary memory-writing turn.
        salve.core.memory.LocalMemoryInspection.Request localMemory =
                literalMemoryEnvelope ? null : salve.core.memory.LocalMemoryInspection.parse(entrada);
        final boolean visualMemoryRequested = !literalMemoryEnvelope
                && salve.core.visual.VisualSemanticRecall.requested(entrada);
        final boolean audioArchiveRequested = !literalMemoryEnvelope
                && salve.core.evaluation.AudioArchiveRecall.isCommand(entrada);
        if (visualMemoryRequested || audioArchiveRequested || localMemory != null) {
            encolarConsultaLocal(localMemory, visualMemoryRequested, audioArchiveRequested, entrada, entradaPorVoz, ticket, batch);
            return;
        }
        // A source-only PDF is recognized before any parser can turn supplied data
        // into commands. This dedicated typed route never creates a canonical episode.
        if (!literalMemoryEnvelope && salve.core.reports.IsolatedReportDraft.handles(entrada)) {
            requestIsolatedPdf(entrada,entradaPorVoz);
            if(batch!=null)batch.complete();
            return;
        }
        // Only MainActivity's ephemeral typed preview can admit this command; never route it
        // through voice, memory retrieval or any generic agent/cloud processing.
        if (!literalMemoryEnvelope && salve.core.conversation.HtmlGuestPreview.requested(entrada)) {
            if (batch != null) batch.complete();
            return;
        }
        goalAutonomy.userActivity();
        // Delimited note payloads never flow through urgent action parsers.
        salve.core.tasks.TaskCommand taskControl = literalMemoryEnvelope ? null : salve.core.tasks.TaskCommand.parse(entrada);
        Boolean globalPause = literalMemoryEnvelope ? null : salve.core.tasks.TaskCommand.globalAutonomyPause(entrada);
        salve.core.agent.AgentCommand agentControl = literalMemoryEnvelope ? null : salve.core.agent.AgentCommand.parse(entrada);
        if (agentControl != null && (agentControl.action == salve.core.agent.AgentCommand.Action.CANCEL
                || agentControl.action == salve.core.agent.AgentCommand.Action.UNSUBSCRIBE)) {
            salve.core.tasks.ResearchTaskRuntime.CONTROLS.execute(() -> chatReadAloud.withInput(entradaPorVoz, () -> {
                String response;
                try { response = salve.core.agent.AgentRuntime.get(context).respond(agentControl); }
                catch (RuntimeException failed) { response = "No pude actualizar el plan; sus datos se conservan."; }
                if (!closed) deliverResponse(response, AvatarMotionProtocol.parse(""), false, true, true);
            }));
            return;
        }
        if (Boolean.TRUE.equals(globalPause) || taskControl != null &&
                (taskControl.action == salve.core.tasks.TaskCommand.Action.CANCEL
                || taskControl.action == salve.core.tasks.TaskCommand.Action.PAUSE_ALL)) {
            // Cancellation has its own executor: never queue it behind model inference or touch Room on the UI thread.
            if (Boolean.TRUE.equals(globalPause)) goalAutonomy.respond(entrada);
            salve.core.tasks.ResearchTaskRuntime.CONTROLS.execute(() -> chatReadAloud.withInput(entradaPorVoz, () -> {
                String response;
                try {
                    salve.core.tasks.ResearchTaskRuntime tasks = salve.core.tasks.ResearchTaskRuntime.get(context);
                    if (Boolean.TRUE.equals(globalPause)) {
                        tasks.pause(true);
                        salve.core.agent.AgentRuntime.get(context).pause(true);
                        response = "Objetivos y tareas pausados. Sus puntos de recuperación se conservan.";
                    } else response = tasks.respond(taskControl);
                } catch (RuntimeException failure) {
                    response = "No pude actualizar el estado de las tareas; sus datos se conservan.";
                }
                if (!closed) deliverResponse(response, AvatarMotionProtocol.parse(""), false, true, true);
            }));
            return;
        }
        if (!literalMemoryEnvelope && AutonomousToolRuntime.isPauseCommand(entrada)) {
            // Cancellation must be visible while the conversation executor is still solving.
            String response = autonomousTools.respond(entrada, () -> closed);
            deliverResponse(response, AvatarMotionProtocol.parse(""), false, true, true);
            return;
        }
        salve.core.sensors.SensorCommand urgentSensor = literalMemoryEnvelope ? null : salve.core.sensors.SensorCommand.parse(entrada);
        if (urgentSensor != null && urgentSensor.action == salve.core.sensors.SensorCommand.Action.STOP) {
            String response = sensorResponse(urgentSensor);
            deliverResponse(response, AvatarMotionProtocol.parse(response), false, true, true);
            return;
        }
        boolean goalTurn = !literalMemoryEnvelope && (salve.core.goals.GoalAutonomy.handles(entrada) || isSensorInput(entrada)
                || AutonomousToolRuntime.handles(entrada) || taskControl != null || agentControl != null);
        final boolean privateBudgetTurn = !goalTurn && (forcePrivateBudget || isPrivateBudgetInput(entrada));
        if (!privateBudgetTurn && !literalMemoryEnvelope) personalBudget.cancelPending();
        String urgent = literalMemoryEnvelope ? "" : FastText.collapseSpaces(FastText.stripMarks(java.text.Normalizer.normalize(entrada.trim().toLowerCase(Locale.ROOT),
                java.text.Normalizer.Form.NFD)));
        if (urgent.equals("pausa tu autonomía") || urgent.equals("pausa tu autonomia")) {
            // The pause must not wait behind inference in this conversation executor.
            String response = goalAutonomy.respond(entrada);
            AvatarMotionProtocol.Result motion = AvatarMotionProtocol.parse(response);
            deliverResponse(motion.text, motion, false, true, true);
            return;
        }
        if (urgent.equals("cancelar rutina") || urgent.equals("cancela la rutina")
                || urgent.equals("cancelar acción") || urgent.equals("cancelar accion")) {
            // Stop commands cannot wait behind a long inference in the conversation queue.
            cerebelo.cancelarHabilidad();
            cancelarPasoRutina();
            pendingToolAction = null;
            hablar("He descartado el paso pendiente. Los pasos ya realizados se mantienen.");
            return;
        }
        final long memoryDispatchStamp = salve.core.identity.IdentityManager.get(context).session()
                .memoryVerificationStamp(System.currentTimeMillis());
        if (batch != null) batch.retain();
        try {
            conversationExecutor.execute(() -> chatReadAloud.withInput(entradaPorVoz, () -> {
                final AvatarMotionController.Session session;
                final long turn;
                synchronized (MotorConversacional.this) {
                    if (closed || (ticket != null && !liveVoiceChannel.owns(ticket))) {
                        if (batch != null) batch.complete();
                        return;
                    }
                    if (ticket != null) liveVoiceTurn.set(ticket);
                    if (batch != null) liveVoiceBatch.set(batch);
                    session = avatarSession;
                    turn = beginConversationTurn(entrada);
                    avatarTurn.set(turn);
                }
                goalAutonomy.beginUserTurn();
                curiosityChoiceUsed.remove();
                auditTurnInput.set(entrada);
                try {
                    procesarEntradaInterna(entrada, entradaPorVoz, privateBudgetTurn, memoryDispatchStamp, origin);
                } catch (RuntimeException error) {
                    salve.core.trace.ExecutionTrace.note("ERROR", "El turno se interrumpió: " + error.getClass().getSimpleName());
                    salve.core.trace.ExecutionTrace.finish("ERROR");
                    if (ticket == null) throw error;
                    String message = "No pude completar este turno. Puedes volver a preguntarme.";
                    deliverResponse(message, AvatarMotionProtocol.parse(message), false, true, false);
                } finally {
                    salve.core.trace.ExecutionTrace.finish(closed || !isVoiceContextCurrent() ? "CANCELADA" : "TURNO_TERMINADO");
                    auditTurnInput.remove();
                    deliveryEvidence.remove();
                    turnParticipant.remove();
                    reportOwnerStamp.remove();
                    curiosityChoiceUsed.remove();
                    literalDrawingReply.remove(); literalDrawingTurn.remove();
                    literalDrawingNarration.remove(); activeDrawingNarration.remove();
                    dibujo.clearTurnDrawingPolicy();
                    goalAutonomy.endUserTurn();
                    liveVoiceTurn.remove();
                    liveVoiceBatch.remove();
                    if (batch != null) batch.complete();
                    if (session != null) AvatarMotionController.get().endTurn(session, turn);
                    avatarTurn.remove();
                    voiceTurn.remove();
                }
            }));
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            if (batch != null) batch.complete();
            // The activity may close between checking closed and submitting the turn.
        }
    }

    /**
     * A verified, bounded local read in the existing conversation executor.
     * No generic intent/tool handler, model, conversational checkpoint, cloud
     * scheduling, durable memory write or graph update is called from this route.
     */
    private void encolarConsultaLocal(salve.core.memory.LocalMemoryInspection.Request request, boolean visualRequested, boolean audioArchiveRequested,
            String entrada, boolean entradaPorVoz, salve.core.voice.LiveVoiceChannel.Ticket ticket,
            salve.core.voice.VoiceReplyBatch<PendingVoiceResponse> batch) {
        final salve.core.identity.SessionIdentity identity =
                salve.core.identity.IdentityManager.get(context).session();
        final long stamp = identity.memoryVerificationStamp(System.currentTimeMillis());
        if (batch != null) batch.retain();
        try {
            conversationExecutor.execute(() -> chatReadAloud.withInput(entradaPorVoz, () -> {
                final AvatarMotionController.Session session;
                final long turn;
                synchronized (MotorConversacional.this) {
                    if (closed || (ticket != null && !liveVoiceChannel.owns(ticket))) {
                        if (batch != null) batch.complete();
                        return;
                    }
                    if (ticket != null) liveVoiceTurn.set(ticket);
                    if (batch != null) liveVoiceBatch.set(batch);
                    session = avatarSession;
                    turn = beginConversationTurn("Consulta local de recuerdos");
                    avatarTurn.set(turn);
                }
                // Forget only transient public-search continuation, not history or saved memories.
                researchConversation.clear();
                turnSources.clear();
                turnSketchTag.set(null);
                pendingPublicImageKey.remove();
                turnSketchStatus = null;
                turnSketchSubject = null;
                lastDisplayedModelOrigin = null;
                deliveryEvidence.remove();
                auditTurnInput.set(entrada);
                try {
                    salve.core.trace.ExecutionTrace.begin(context, "Memoria · consulta local",
                            "Lectura acotada; sin texto de la consulta ni recuerdos privados en el registro.");
                    // The already isolated Vida/budget stores are not generic memory sources.
                    if (audioArchiveRequested && request == null) {
                        if (!closed && isVoiceContextCurrent()) deliverResponse("No pude reconocer la solicitud local de audio.",AvatarMotionProtocol.parse(""),false,true,true);
                        return;
                    }
                    String topic = visualRequested ? salve.core.visual.VisualSemanticRecall.query(entrada) : request.topic;
                    if ((visualRequested || audioArchiveRequested) && (topic == null || entradaPorVoz)) {
                        if (!closed && isVoiceContextCurrent()) deliverResponse(entradaPorVoz
                                ? "Confirma por escrito la consulta del archivo guardado."
                                : "Escribe busca en mis recuerdos visuales: seguido de una descripcion breve.",
                                AvatarMotionProtocol.parse(""),false,true,true);
                        return;
                    }
                    if (isPrivateBudgetInput(entrada) || isPrivateBudgetInput(topic)
                            || vida.handles(entrada) || vida.handles(topic)) {
                        salve.core.trace.ExecutionTrace.note("MEMORIA_LOCAL", "PROTECTED_SCOPE · sin lectura ni escritura");
                        if (!closed && isVoiceContextCurrent())
                            deliverResponse("Esa consulta pertenece a un ámbito privado separado; no la busco en recuerdos generales.",
                                    AvatarMotionProtocol.parse(""), false, true, true);
                        return;
                    }
                    // A remembered fictional topic or quoted title is data, not a fictional speaker.
                    // Keep the active interactive story veto and the original dispatch proof.
                    final boolean fictionalStory = salve.core.conversation.StoryMode.fictionalTurn(
                            storyState(), "", System.currentTimeMillis());
                    final java.util.concurrent.atomic.AtomicReference<String> gateReason =
                            new java.util.concurrent.atomic.AtomicReference<>("NOT_CHECKED");
                    final java.util.function.BooleanSupplier ownerGate = () -> {
                                if (closed || !isVoiceContextCurrent()) {
                                    gateReason.set("TURN_INACTIVE"); return false;
                                }
                                if (cortexSeguridad.estaEnBloqueo()) {
                                    gateReason.set("SECURITY_LOCK"); return false;
                                }
                                salve.core.memory.LocalMemoryInspection.OwnerReadStatus status =
                                        salve.core.memory.LocalMemoryInspection.ownerReadStatus(identity,
                                            salve.core.identity.IdentityManager.get(context).session(),
                                            stamp, fictionalStory, System.currentTimeMillis());
                                gateReason.set(status.name());
                                if (status != salve.core.memory.LocalMemoryInspection.OwnerReadStatus.ALLOWED)
                                    return false;
                                if (!salve.core.identity.IdentityManager.get(context).privateAccess()) {
                                    gateReason.set("PRIVATE_ACCESS_CLOSED"); return false;
                                }
                                return true;
                            };
                    if (audioArchiveRequested) {
                        String result = ownerGate.getAsBoolean() ? AudioArchiveDesk.retrieve(this,stamp,ownerGate)
                                : "Para probar el archivo de audio necesito una sesion autorizada fuera del juego.";
                        if(!ownerGate.getAsBoolean())result="Prueba de audio de archivo detenida: la autorizacion ya no esta disponible.";
                        salve.core.trace.ExecutionTrace.note("MEMORIA_AUDIO_LOCAL", "Prueba de seis fuentes escritas conocidas; sin texto ni valores privados en el registro.");
                        if(!closed&&isVoiceContextCurrent())deliverResponse(result,AvatarMotionProtocol.parse(""),false,true,true);
                        return;
                    }
                    if (visualRequested) {
                        String result = ownerGate.getAsBoolean() ? VisualSemanticDesk.retrieve(this,topic,stamp,ownerGate)
                                : "Para consultar mis fotos guardadas necesito una sesion autorizada fuera del juego.";
                        if (!ownerGate.getAsBoolean())result="Busqueda visual detenida: la autorizacion ya no esta disponible.";
                        salve.core.trace.ExecutionTrace.note("MEMORIA_VISUAL_LOCAL", "Consulta visual explicita; sin texto ni valores privados en el registro.");
                        if (!closed && isVoiceContextCurrent()) deliverResponse(result,AvatarMotionProtocol.parse(""),false,true,true);
                        return;
                    }
                    salve.core.memory.LocalMemoryInspection.Outcome outcome = salve.core.memory.LocalMemoryInspection.read(request, ownerGate, memoria::recuperarContextoLocal);
                    if (outcome.status == salve.core.memory.LocalMemoryInspection.Status.DENIED)
                        salve.core.trace.ExecutionTrace.note("MEMORIA_LOCAL_AUTORIZACION", gateReason.get());
                    if (outcome.evidence != null)
                        attachDeliveryEvidence(salve.core.conversation.ConversationOutcomeEvidence.memory(outcome.evidence));
                    // Receipt contains only route, status and source count; never the query or the private values.
                    salve.core.trace.ExecutionTrace.note("MEMORIA_LOCAL",
                            outcome.status.name() + " · fuentes mostradas: " + outcome.displayedSources
                                    + " · sin red ni escritura de recuerdos");
                    if (!closed && isVoiceContextCurrent())
                        deliverResponse(salve.sketch.SketchProtocol.literalText(
                                  "ACTIVE_STORY".equals(gateReason.get())
                                          ? "Para consultar recuerdos privados fuera del juego, di «Volvamos a hablar normal» y repite la consulta. No he recuperado ni guardado recuerdos."
                                          : outcome.answer),
                                AvatarMotionProtocol.parse(""), false, true, true);
                } finally {
                    salve.core.trace.ExecutionTrace.finish(closed || !isVoiceContextCurrent() ? "CANCELADA" : "TURNO_TERMINADO");
                    auditTurnInput.remove();
                    deliveryEvidence.remove();
                    liveVoiceTurn.remove();
                    liveVoiceBatch.remove();
                    if (batch != null) batch.complete();
                    if (session != null) AvatarMotionController.get().endTurn(session, turn);
                    avatarTurn.remove();
                    voiceTurn.remove();
                }
            }));
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            if (batch != null) batch.complete();
        }
    }

    /** Checked before UI cloud logging and again before model history or generic memory. */
    public boolean isPrivateBudgetInput(String input) { return personalBudget.handles(input); }

    /** Anotaciones y consultas del módulo Vida: fuera del historial del modelo; copia propia en pCloud. */
    public boolean isVidaInput(String input) { return vida.handles(input); }

    /** Importa un CSV exportado de Hevy. Llamar fuera del hilo de la pantalla. */
    public String importarHevyCsv(String csv) { return vida.importHevy(csv); }

    public static boolean isSensorInput(String input) { return salve.core.sensors.SensorCommand.parse(input) != null; }

    public synchronized void setConversationForeground(boolean visible) {
        conversationForeground = visible;
        if (!visible) sensores.detenerSesion();
    }

    public synchronized void detenerSensores() { sensores.detenerSesion(); }

    /** Ráfaga de solo lectura pedida en este turno (device.sense); no abre ni alarga sesiones. */
    String percibirDispositivo(salve.core.sensors.DeviceSenses.Group group) {
        if (closed) return "Sin lecturas: la conversación se cerró.";
        return sensores.percibir(group);
    }

    /** Mando local ya verificado contra la frase del usuario (device.control). */
    String accionarDispositivo(salve.core.cognition.DeviceControlIntent.Command command) {
        if (closed) return "MANDO_RECHAZADO: la conversación se cerró.";
        return sensores.accionar(command);
    }

    private synchronized String sensorResponse(salve.core.sensors.SensorCommand command) {
        if (command.action == salve.core.sensors.SensorCommand.Action.STOP) {
            sensores.detenerSesion();
            return "Sensores desactivados y lecturas temporales descartadas.";
        }
        if (closed || !conversationForeground) return "La lectura de sensores requiere que la conversación esté abierta.";
        if (command.action == salve.core.sensors.SensorCommand.Action.START)
            return sensores.iniciarSesion(command.durationMillis);
        return sensores.obtenerEstadoFisico();
    }

    private void procesarEntradaInterna(String entrada, boolean entradaPorVoz, boolean privateBudgetTurn, long memoryDispatchStamp,
                                        salve.core.memory.EpisodeOrigin origin) {
        if (entrada == null || entrada.trim().isEmpty()) return;
        deliveryEvidence.remove();
        turnSketchTag.set(null); // un dibujo de un turno anterior nunca se cuela en esta respuesta
        pendingPublicImageKey.remove();
        researchConversation.beforeTurn(entrada);
        turnSources.clear(); // las fuentes son de la búsqueda de este turno
        turnSketchStatus = null;
        turnSketchSubject = null;
        estado("Leyendo lo que me dices…");
        // Resolve an explicit change of speaker before private checkpoints or retrieval.
        // Fictional characters in an ongoing/new story are not real interlocutor declarations.
        salve.core.conversation.StoryMode.State story = storyState();
        long identityStoryTime = System.currentTimeMillis();
        // An explicitly delimited note is inert text, even when it quotes a
        // command, a fictional name or another speaker. Only the envelope may
        // act. An active interactive story still cannot authorize a save.
        String literalNote = salve.core.memory.ExplicitMemorySave.literalPayload(entrada);
        if (literalNote != null) {
            // Preserve the existing isolated data scopes. Never copy a budget/Vida
            // payload into generic memories (or their cloud outbox) via this shortcut.
            if (privateBudgetTurn || isPrivateBudgetInput(entrada) || isPrivateBudgetInput(literalNote)
                    || vida.handles(entrada) || vida.handles(literalNote)) {
                salve.core.memory.ExplicitMemorySave.Receipt blocked =
                        salve.core.memory.ExplicitMemorySave.Receipt.PROTECTED_SCOPE;
                salve.core.trace.ExecutionTrace.note("RECIBO GUARDADO EXPLÍCITO", blocked.name());
                deliverResponse(blocked.message(), AvatarMotionProtocol.parse(""), false, true, true);
                return;
            }
            boolean insideStory = story.active && identityStoryTime - story.lastAt <= salve.core.conversation.StoryMode.IDLE_MS;
            responderGuardadoExplicito(literalNote, entrada, memoryDispatchStamp, origin, insideStory, false);
            return;
        }
        // A single, persisted context decision precedes identity, all ordinary
        // tools and long-term retrieval. The previous story remains archived.
        final long previousBoundary = story.contextStartAt;
        final int previousScopeVersion = story.scopeVersion;
        final boolean previouslyActive = story.active;
        // A protected brief must not enter the story premise or the narrator
        // prompt. Decide before mutating the persistent narrative state.
        final boolean potentialStory = salve.core.conversation.StoryMode.fictionalTurn(story, entrada, identityStoryTime);
        final boolean protectedStory = potentialStory
                && (cortexSeguridad.estaEnBloqueo() || privateBudgetTurn || isPrivateBudgetInput(entrada)
                || vida.handles(entrada)
                || salve.core.conversation.TranslationRequest.parse(entrada) != null
                || !salve.core.reports.WordWorkshop.brief(entrada).isEmpty()
                || salve.core.reports.WordWorkshop.listRequested(entrada)
                || !salve.core.reports.ExcelWorkshop.brief(entrada).isEmpty()
                || salve.core.reports.ExcelWorkshop.listRequested(entrada)
                || !salve.core.conversation.HtmlPageDraft.brief(entrada).isEmpty()
                || salve.core.conversation.HtmlPageDraft.listRequested(entrada));
        final salve.core.conversation.StoryMode.Route storyRoute;
        if (protectedStory) {
            salve.core.conversation.StoryMode.pause(story, identityStoryTime);
            storyRoute = salve.core.conversation.StoryMode.Route.PAUSED;
        } else storyRoute = salve.core.conversation.StoryMode.advance(story, entrada, identityStoryTime);
        final boolean storyTurn = storyRoute == salve.core.conversation.StoryMode.Route.STORY;
        if (previousBoundary != story.contextStartAt || previouslyActive != story.active) {
            story.contextStartAt = conversationSession.beginContext(story.contextStartAt);
            researchConversation.clear();
            setActivePhoto(null);
        } else conversationSession.selectContext(story.contextStartAt);
        // Persist pause, expiration and migration as well as a live story.
        // Old narrative state must not reactivate after restarting the app.
        if (storyTurn || previousBoundary != story.contextStartAt || previouslyActive != story.active
                || previousScopeVersion != story.scopeVersion) saveStory(story);
        if (storyRoute == salve.core.conversation.StoryMode.Route.PAUSED) {
            lastDisplayedModelOrigin = null;
            salve.core.trace.ExecutionTrace.note("CONTEXTO", "FICCIÓN_PAUSADA · contexto de trabajo separado; recuerdos intactos.");
            deliverResponse("Aquí estoy. He pausado la historia. Podemos hablar con normalidad; puedes retomarla cuando quieras.",
                    AvatarMotionProtocol.parse(""), true, true, false);
            return;
        }
        final boolean fictionFactQuestion = salve.core.conversation.FictionFactQuestion.matches(entrada);
        final boolean fictionalAtDispatch = storyTurn
                || TurnFocus.freshScenario(entrada) || MemoryWritePolicy.nonFactualNarrative(entrada) || fictionFactQuestion;
        final boolean otherSpeaker = !fictionalAtDispatch && mesaIdentidad.registrarIdentidadDeclarada(entrada);
        final salve.core.identity.SessionIdentity identitySession = salve.core.identity.IdentityManager.get(context).session();
        final salve.core.identity.SessionIdentity.MemoryAuthor memoryAuthor = identitySession
                .memoryAuthor(memoryDispatchStamp, fictionalAtDispatch, identityStoryTime);
        reportOwnerStamp.remove();
        if (salve.core.reports.SelfReport.authorized(identitySession, memoryDispatchStamp,
                fictionalAtDispatch, identityStoryTime)) reportOwnerStamp.set(memoryDispatchStamp);
        String creatorLabel = salve.core.identity.PeopleGraph.DEFAULT_CREATOR_NAME;
        if (identitySession.memoryVerificationStamp(identityStoryTime) > 0) {
            String knownName = mind().interlocutor().name;
            if (knownName != null) creatorLabel = knownName;
        }
        turnParticipant.set(salve.core.identity.TurnDispatchContext.capture(identitySession, creatorLabel, identityStoryTime));
        // Interactive fiction has its own generation path. Never let a fictional
        // turn fall through to a real tool, private fact writer or cognitive retry.
        if (storyTurn) {
            responderHistoria(entrada, entradaPorVoz, story);
            return;
        }
        // Explicit delimited translations are text-only tasks. Handle before command
        // recognizers or memory retrieval so quoted source cannot request an action.
        salve.core.conversation.TranslationRequest literalTranslation =
                activePhoto == null ? salve.core.conversation.TranslationRequest.parse(entrada) : null;
        if (literalTranslation != null) {
            estado("Traduciendo únicamente el texto dado…");
            CognitiveTurn.Outcome translation = runCognitiveTurn(entrada, "", null,
                    entradaPorVoz, null, false, java.util.Collections.emptyList(),
                    ignored -> java.util.Collections.emptyMap());
            if (closed || !isVoiceContextCurrent()) return;
            String answer = translation.result.isSuccess() && !translation.handedOff
                    && translation.receipts().isEmpty() && !salve.sketch.SketchProtocol.contains(translation.result.getText())
                    ? translation.result.getText() : "No he logrado traducir el texto solicitado.";
            if (answer.trim().isEmpty()) answer = "No he logrado traducir el texto solicitado.";
            // One local recheck only when an exact source echo or unexpected script
            // mix was detected by the bounded guards. A
            // different string is not a certificate of semantic correctness.
            salve.core.conversation.TranslationQualityReview.Reason translationIssue = salve.core.conversation.TranslationQualityReview.reason(literalTranslation,answer);
            if (translationIssue != salve.core.conversation.TranslationQualityReview.Reason.NONE) {
                if (closed || !isVoiceContextCurrent()) return;
                CognitiveTurn.Outcome retried = runCognitiveTurn(entrada,
                        salve.core.conversation.TranslationQualityReview.retryContext(translationIssue), null,
                        entradaPorVoz, null, false, java.util.Collections.emptyList(),
                        ignored -> java.util.Collections.emptyMap());
                if (closed || !isVoiceContextCurrent()) return;
                String candidate = retried.result.isSuccess() && !retried.handedOff
                        && retried.receipts().isEmpty() && !salve.sketch.SketchProtocol.contains(retried.result.getText())
                        ? retried.result.getText() : "";
                answer = !salve.core.conversation.TranslationQualityReview.resolves(literalTranslation,answer,candidate,translationIssue)
                        ? "No he logrado traducir el texto solicitado." : candidate;
            }
            conversationSession.addUser(entrada);
            deliverResponse(answer, AvatarMotionProtocol.parse(""), true);
            return;
        }
        // A Word command has its own local route, before memory and tool retrieval.
        salve.core.reports.WordWorkshop.Route wordRoute = salve.core.reports.WordWorkshop.route(
                entrada, fictionalAtDispatch, reportOwnerAuthorized(), entradaPorVoz);
        if(wordRoute != salve.core.reports.WordWorkshop.Route.NONE) {
            switch(wordRoute) {
                case DENIED:
                    deliverResponse("Para preparar o consultar archivos Word privados necesito una sesión del propietario verificada. No he creado ningún archivo.", AvatarMotionProtocol.parse(""), false, true, true);
                    break;
                case VOICE:
                    deliverResponse("Pídeme el informe Word por escrito en el chat para revisar el texto y confirmar el archivo.", AvatarMotionProtocol.parse(""), false, true, true);
                    break;
                case LIST: mesaWord.list(false,memoryDispatchStamp); break;
                case DRAFT: mesaWord.propose(salve.core.reports.WordWorkshop.brief(entrada),false,memoryDispatchStamp); break;
                default: break;
            }
            return;
        }
        // An Excel command has its own local route, before memory and tool retrieval.
        salve.core.reports.WordWorkshop.Route excelRoute = salve.core.reports.ExcelWorkshop.route(
                entrada, fictionalAtDispatch, reportOwnerAuthorized(), entradaPorVoz);
        if(excelRoute != salve.core.reports.WordWorkshop.Route.NONE) {
            switch(excelRoute) {
                case DENIED:
                    deliverResponse("Para preparar o consultar archivos Excel privados necesito una sesión del propietario verificada. No he creado ningún archivo.", AvatarMotionProtocol.parse(""), false, true, true);
                    break;
                case VOICE:
                    deliverResponse("Pídeme la tabla Excel por escrito en el chat para revisar el texto y confirmar el archivo.", AvatarMotionProtocol.parse(""), false, true, true);
                    break;
                case LIST: mesaExcel.list(false,memoryDispatchStamp); break;
                case DRAFT: mesaExcel.propose(salve.core.reports.ExcelWorkshop.brief(entrada),false,memoryDispatchStamp); break;
                default: break;
            }
            return;
        }
        // The HTML workshop owns its explicit requests even if the brief contains "informe".
        String htmlBrief = salve.core.conversation.HtmlPageDraft.brief(entrada);
        boolean htmlListRequested = salve.core.conversation.HtmlPageDraft.listRequested(entrada);
        // PDF creation writes to a private library. Explain missing authority before the model
        // or a generic private checkpoint; no automatic biometric prompt or tool while unverified.
        String reportAccessDenial = salve.core.reports.SelfReport.accessDenial(
                entrada, fictionalAtDispatch, reportOwnerAuthorized(), htmlListRequested || !htmlBrief.isEmpty());
        if (reportAccessDenial != null) {
            salve.core.trace.ExecutionTrace.note("ACCESO PDF", "No se creó ni adjuntó un documento: falta autorización de este turno.");
            deliverResponse(reportAccessDenial, AvatarMotionProtocol.parse(""), false, true, true);
            return;
        }
        // The completed, recent research receipt is the source of a requested PDF; never silently restart web search.
        if (!fictionalAtDispatch && reportOwnerAuthorized()
                && mesaInvestigacion.tryResearchReport(entrada,memoryDispatchStamp)) return;
        String privateCheckpoint = mesaIdentidad.puntoCriticoPrivado(entrada, entradaPorVoz, privateBudgetTurn, origin);
        if (privateCheckpoint != null) { hablar(privateCheckpoint); return; }
        // A question about the memory policy is not a request for real family facts.
        // Answer only the controller's rule, without personal retrieval or any memory promotion.
        if (fictionFactQuestion) {
            salve.core.trace.ExecutionTrace.note("FICCIÓN Y HECHOS", "Pregunta conceptual: ficción no constituye evidencia personal.");
            deliverResponse(salve.core.conversation.FictionFactQuestion.answer(), AvatarMotionProtocol.parse(""), false, true, true);
            return;
        }
        // Explicit, local-only HTML drafting precedes autobiographical memory
        // and general conversation; the separate UI confirmation is required to write.
        if (!fictionalAtDispatch && htmlListRequested) {
            mesaHtml.list(entradaPorVoz, memoryDispatchStamp);
            return;
        }
        if (!fictionalAtDispatch && !htmlBrief.isEmpty()) {
            mesaHtml.propose(htmlBrief, entradaPorVoz, memoryDispatchStamp);
            return;
        }
        // Explicit idea notebook commands precede memory/feedback and never enter personal recall.
        salve.core.goals.IdeaCommand ideaCommand = salve.core.goals.IdeaCommand.parse(entrada);
        if (ideaCommand != null && !fictionalAtDispatch) {
            String response;
            if (memoryAuthor != salve.core.identity.SessionIdentity.MemoryAuthor.VERIFIED_OWNER
                    || !salve.core.goals.IdeaCommand.authorized(identitySession, memoryDispatchStamp, false, System.currentTimeMillis())) {
                response = "Para consultar o conservar ideas necesito una sesión del propietario verificada.";
            } else if (mind().journal().isPaused() && ideaCommand.action != salve.core.goals.IdeaCommand.Action.LIST
                    && ideaCommand.action != salve.core.goals.IdeaCommand.Action.DESCRIBE) {
                response = "La memoria está pausada; no he modificado el diario de ideas.";
            } else {
                try {
                    salve.core.goals.IdeaJournal ideas = goalAutonomy.ideas();
                    long now = System.currentTimeMillis();
                    switch (ideaCommand.action) {
                        case SAVE_LAST: response = ideas.saveLastProposal(conversationSession.snapshot(), now); break;
                        case LIST: response = ideas.list(); break;
                        case DESCRIBE: response = ideas.describe(ideaCommand.id); break;
                        case PLAN: response = ideas.plan(ideaCommand.id, ideaCommand.argument, now); break;
                        case LINK_RESULT:
                            salve.core.agent.AgentRun run = salve.core.agent.AgentRuntime.get(context).resolve(ideaCommand.argument);
                            if (!salve.core.goals.IdeaCommand.authorized(identitySession, memoryDispatchStamp, false, System.currentTimeMillis()))
                                response = "La autorización ha cambiado; no he modificado el diario.";
                            else response = ideas.linkVerified(ideaCommand.id, run, System.currentTimeMillis());
                            break;
                        default: response = "No se ha modificado el diario de ideas.";
                    }
                } catch (Exception failed) { response = "No pude leer o guardar el diario de ideas; sus datos anteriores se conservan."; }
            }
            deliverResponse(response, AvatarMotionProtocol.parse(""), false, true, true);
            return;
        }
        // Consume la valoración una sola vez, también si la nueva orden toma una ruta directa.
        String feedback = !fictionalAtDispatch && creatorSide() ? entrada : "";
        mind().lessons().observeFeedback(SkillLab.feedback(feedback));
        // A presumed creator is not a verified owner. Recheck the immutable dispatch proof
        // after speaker/fiction resolution; objective skill receipts still resolve for all authors.
        salve.core.identity.SessionIdentity.MemoryAuthor skillAuthor = identitySession.memoryAuthor(
                memoryDispatchStamp, fictionalAtDispatch, System.currentTimeMillis());
        observarExperiencia(entrada, skillAuthor);
        turnFeatureOffer.set(null); // una oferta de un turno anterior nunca se cuela en este
        String featureAnswer = mesaFunciones.respuestaOfertaPropia(entrada);
        if (featureAnswer != null) { hablar(featureAnswer); return; }
        String homeAnswer = mesaFunciones.respuestaHogar(entrada);
        if (homeAnswer != null) { hablar(homeAnswer); return; }
        String homeOrder = mesaFunciones.ordenHogar(entrada);
        if (homeOrder != null) { hablar(homeOrder); return; }
        salve.core.mind.AttentionSchema.get().attend(salve.core.mind.AttentionSchema.topic(entrada),
                salve.core.mind.AttentionSchema.Source.CONVERSATION, System.currentTimeMillis());
        salve.core.memory.CloudMemoryCommand.Action cloudCommand = salve.core.memory.CloudMemoryCommand.parse(entrada);
        if (cloudCommand != null) {
            String status;
            if (cloudCommand == salve.core.memory.CloudMemoryCommand.Action.RESTORE) {
                if (!salve.data.sync.CloudSyncManager.isPCloudConfigured(context))
                    status = "Conecta tu cuenta en IA y cámara → Nube pCloud. Los recuerdos de este móvil se conservan.";
                else if (!salve.data.sync.CloudSyncManager.isEnabled(context))
                    status = "La sincronización está pausada. Puedes reactivarla en IA y cámara → Nube pCloud → Sincronizar ahora.";
                else status = mesaNube.recuperarNubeAhora();
            } else if (cloudCommand == salve.core.memory.CloudMemoryCommand.Action.ASK) {
                status = mesaNube.cloudMemoryAnswer();
            } else status = salve.data.sync.CloudSyncManager.memoryStatus(context);
            // Con la nube ya recuperada, la pregunta sigue el camino normal de la memoria.
            if (status != null) {
                deliverResponse(status, AvatarMotionProtocol.parse(""), false, true, true);
                return;
            }
        }
        String checkpointWarning = conversationSession.persistenceWarning();
        if (!checkpointWarning.isEmpty() && !checkpointWarning.equals(lastCheckpointWarning))
            deliverResponse(checkpointWarning, AvatarMotionProtocol.parse(""), false, true, true);
        lastCheckpointWarning = checkpointWarning;
        salve.core.agent.AgentCommand agentCommand = salve.core.agent.AgentCommand.parse(entrada);
        if (agentCommand != null) {
            String response;
            try {
                salve.core.agent.AgentRuntime runtime = salve.core.agent.AgentRuntime.get(context);
                response = runtime.respond(agentCommand);
                if (agentCommand.action == salve.core.agent.AgentCommand.Action.RESULT) {
                    salve.core.agent.AgentRun run = runtime.resolve(agentCommand.argument);
                    if (run != null && !run.answer.isEmpty()) {
                        researchConversation.complete(run.goal, run.answer);
                        conversationSession.addUser(entrada); conversationSession.addAssistant(response);
                    }
                }
            } catch (IllegalArgumentException invalid) { response = invalid.getMessage(); }
            catch (RuntimeException failed) { response = "No pude abrir los planes; sus datos se conservan."; }
            deliverResponse(response, AvatarMotionProtocol.parse(""), false, true, true);
            return;
        }
        salve.core.tasks.TaskCommand taskCommand = salve.core.tasks.TaskCommand.parse(entrada);
        if (taskCommand != null) {
            String response;
            try {
                salve.core.tasks.ResearchTaskRuntime tasks = salve.core.tasks.ResearchTaskRuntime.get(context);
                response = tasks.respond(taskCommand);
                if (taskCommand.action == salve.core.tasks.TaskCommand.Action.RESULT) {
                    salve.core.tasks.ResearchTask task = tasks.resolve(taskCommand.argument);
                    if (task != null && task.receipt != null) {
                        researchConversation.complete(task.question, salve.core.tasks.ResearchReceipt.decode(task.receipt).answer);
                        conversationSession.addUser(entrada);
                        conversationSession.addAssistant(response);
                    }
                }
            } catch (IllegalArgumentException invalid) { response = invalid.getMessage(); }
            catch (RuntimeException failure) { response = "No pude abrir el diario de tareas. Los datos se conservan; no restablezcas el almacenamiento."; }
            // Tool output is evidence, never an avatar directive or another command.
            deliverResponse(response, AvatarMotionProtocol.parse(""), false, true, true);
            return;
        }
        if (Boolean.FALSE.equals(salve.core.tasks.TaskCommand.globalAutonomyPause(entrada))) {
            salve.core.tasks.ResearchTaskRuntime.get(context).pause(false);
            salve.core.agent.AgentRuntime.get(context).pause(false);
        }
        if (AutonomousToolRuntime.handles(entrada)) {
            String response = autonomousTools.respond(entrada,
                    () -> closed || !isVoiceContextCurrent());
            // JSON challenge data are private data, never avatar instructions or generic memories.
            deliverResponse(response, AvatarMotionProtocol.parse(""), false, true, true);
            return;
        }
        salve.core.sensors.SensorCommand sensorCommand = salve.core.sensors.SensorCommand.parse(entrada);
        if (sensorCommand != null) {
            String response = sensorResponse(sensorCommand);
            deliverResponse(response, AvatarMotionProtocol.parse(response), false, true, true);
            return;
        }
        String goalResponse = goalAutonomy.respond(entrada);
        if (goalResponse != null) {
            AvatarMotionProtocol.Result motion = AvatarMotionProtocol.parse(goalResponse);
            deliverResponse(motion.text, motion, false, true, true);
            return;
        }
        if (privateBudgetTurn || isPrivateBudgetInput(entrada)) {
            String response = personalBudget.respond(entrada);
            AvatarMotionProtocol.Result motion = AvatarMotionProtocol.parse(response);
            deliverResponse(motion.text, motion, false, true, true);
            return;
        }
        if (vida.handles(entrada)) {
            // Los datos de Vida son evidencia local: ni directivas del avatar ni recuerdos genéricos.
            String response = vida.respond(entrada);
            deliverResponse(response, AvatarMotionProtocol.parse(""), false, true, true);
            return;
        }
        String identityResponse = fictionalAtDispatch ? null : mesaIdentidad.comandoIdentidad(entrada);
        if (identityResponse != null) { hablar(identityResponse); return; }
        if (REGEX_2.matcher(REGEX_1.matcher(salve.core.memory.TypoTolerantText.normalize(entrada)).replaceFirst("")).matches()) {
            salve.work.PlayWorker.enqueueNow(context);
            hablar("¡Voy! Me invento unos retos y los resuelvo. Luego pregúntame «¿a qué has jugado?».");
            return;
        }
        if (ResearchDesk.pideInvestigarPorSuCuenta(entrada)) {
            salve.work.CuriosityWorker.enqueueNow(context);
            hablar("Vale: elijo una de mis preguntas abiertas y la investigo por mi cuenta. Cuando tenga algo, te lo cuento.");
            return;
        }
        if (pideEmpezarDeNuevo(entrada)) {
            limpiarContextoConversacional();
            hablar("Hecho: empiezo la conversación en limpio. Mis recuerdos y lo que sé de ti siguen intactos.");
            return;
        }
        if (salve.core.mind.Biography.asksAge(entrada)) { hablar(mind().biographySentence()); return; }
        if (!fictionalAtDispatch && salve.core.evaluation.CompactIndexRecallExperiment.isCommand(entrada)) {
            String result=ContextContinuityDesk.runGgufCompactCompare(this);
            if(!closed&&isVoiceContextCurrent())hablar(result);
            return;
        }
        if (!fictionalAtDispatch && salve.core.evaluation.MultimodalHoldout.isCommand(entrada)) {
            String result=ContextContinuityDesk.runGgufHoldoutCompare(this);
            if(!closed&&isVoiceContextCurrent())hablar(result);
            return;
        }
        if (!fictionalAtDispatch && salve.core.evaluation.MultimodalEmbeddingBenchmark.isGgufMultimodalCommand(entrada)) {
            String report = ContextContinuityDesk.runGgufMultimodalCompare(this);
            if (!closed && isVoiceContextCurrent()) hablar(report);
            return;
        }
        if (!fictionalAtDispatch && salve.core.evaluation.MultimodalEmbeddingBenchmark.isGgufAudioCommand(entrada)) {
            String report = ContextContinuityDesk.runGgufAudioCompare(this);
            if (!closed && isVoiceContextCurrent()) hablar(report);
            return;
        }
        if (!fictionalAtDispatch && (salve.core.evaluation.MultimodalEmbeddingBenchmark.isCommand(entrada)||salve.core.evaluation.MultimodalEmbeddingBenchmark.isMixedCommand(entrada))) {
            String report = ContextContinuityDesk.runMultimodalCompare(this,salve.core.evaluation.MultimodalEmbeddingBenchmark.isMixedCommand(entrada));
            if (!closed && isVoiceContextCurrent()) hablar(report);
            return;
        }
        if (!fictionalAtDispatch && (salve.core.evaluation.EmbeddingRetrievalBenchmark.isGgufCommand(entrada) || salve.core.evaluation.EmbeddingRetrievalBenchmark.isGgufProfileCommand(entrada))) {
            String report = ContextContinuityDesk.runGgufCompare(this, salve.core.evaluation.EmbeddingRetrievalBenchmark.isGgufProfileCommand(entrada));
            if (!closed && isVoiceContextCurrent()) hablar(report);
            return;
        }
        if (!fictionalAtDispatch && salve.core.evaluation.EmbeddingRetrievalBenchmark.isNpuCommand(entrada)) {
            String report = ContextContinuityDesk.runEmbeddingCompare(this, true);
            if (!closed && isVoiceContextCurrent()) hablar(report);
            return;
        }
        if (!fictionalAtDispatch && salve.core.evaluation.EmbeddingRetrievalBenchmark.isCommand(entrada)) {
            String report = ContextContinuityDesk.runEmbeddingCompare(this);
            if (!closed && isVoiceContextCurrent()) hablar(report);
            return;
        }
        if (!fictionalAtDispatch && salve.core.evaluation.HybridContextReplay.isCommand(entrada)) {
            String report = ContextContinuityDesk.runHybrid(this);
            if (!closed && isVoiceContextCurrent()) hablar(report);
            return;
        }
        if (!fictionalAtDispatch && salve.core.evaluation.AssociativeContextReplay.isCommand(entrada)) {
            String report = ContextContinuityDesk.run(this, true);
            if (!closed && isVoiceContextCurrent()) hablar(report);
            return;
        }
        if (!fictionalAtDispatch && salve.core.evaluation.ContextContinuityExperiment.isCommand(entrada)) {
            String report = ContextContinuityDesk.run(this);
            if (!closed && isVoiceContextCurrent()) hablar(report);
            return;
        }
        if (salve.core.mind.MindCommand.laboratory(entrada)) {
            String result = mind().handleCommand(entrada, () -> closed || !isVoiceContextCurrent());
            if (!closed && isVoiceContextCurrent()) hablar(result);
            return;
        }
        if (salve.core.evaluation.ConversationExam.isCommand(entrada)) { hablar(examen.run()); return; }
        if (salve.core.evaluation.ConversationExam.isAnswersCommand(entrada)) { hablar(examen.answers()); return; }
        // «¿Qué cuentos tienes?», «léeme el cuento de …»: su estantería de cuentos leídos.
        if (creatorSide()) {
            String guardado = lectura.guardarCuentoContado(entrada, conversationSession.snapshot());
            if (guardado != null) { hablar(guardado); return; }
            String cuentos = lectura.comandoCuentos(entrada);
            if (cuentos != null) { hablar(cuentos); return; }
        }
        // «Descompón el concepto de libertad», «¿qué conceptos has abstraído?»: sus esquemas, sin rodeos.
        // Si en el mismo mensaje pide otra cosa («… y ¿por qué decimos que alguien está hundido?»), la
        // contesta justo después como un turno más, en vez de prometer que lo hará.
        String[] descomponer = salve.core.schema.Abstraction.decomposeAndRest(entrada);
        if (descomponer != null) {
            String aDescomponer = descomponer[0];
            estado("Pensando «" + aDescomponer + "» por dentro…");
            salve.core.schema.ConceptStore.Concept c = mind().abstractConcept(aDescomponer, "", true);
            hablar(c != null ? salve.core.schema.Abstraction.explain(c)
                    : "Ahora no he conseguido descomponer «" + aDescomponer + "». Lo dejo pendiente y lo pensaré cuando sueñe.");
            if (!descomponer[1].isEmpty()) procesarEntrada(descomponer[1], entradaPorVoz);
            return;
        }
        if (salve.core.schema.Abstraction.asksForList(entrada)) {
            hablar(salve.core.schema.Abstraction.list(mind().concepts().all(), mind().concepts().pending(10)));
            return;
        }
        // Explicitly save the geometry that was actually displayed, not a mutable learned name.
        if (salve.core.mind.Milestones.asksToSaveDrawing(entrada)) {
            if (!creatorSide() || !salve.core.identity.IdentityManager.get(context).privateAccess()) {
                hablar("Necesito que verifiques tu identidad para guardar un dibujo como hito.");
                return;
            }
            salve.sketch.SketchScene ultimoDibujo = dibujo.ultimoDibujoParaHito();
            long desdeDibujo = System.currentTimeMillis() - dibujo.ultimoDibujoEn();
            if (ultimoDibujo == null || desdeDibujo < 0 || !(desdeDibujo < 5 * 60_000L
                    || (desdeDibujo < 6 * 3_600_000L && entrada.toLowerCase(java.util.Locale.ROOT).contains("dibujo")))) {
                hablar("No tengo el dibujo original reciente disponible para fijarlo como hito. Muéstrame el dibujo que quieres conservar y vuelve a pedírmelo.");
                return;
            }
            if (ultimoDibujo.isObservedPreview()) {
                hablar("Ese boceto es una vista temporal; no guardaré sus trazos como hito persistente. Elige un dibujo del repertorio que quieras conservar.");
                return;
            }
            try {
                String archiveKey = salve.sketch.Sketches.saved(context).save(ultimoDibujo);
                salve.core.mind.Milestones.ArchivedDrawing saved = mind().milestones()
                        .saveArchivedDrawing(ultimoDibujo.title, ultimoDibujo.key, archiveKey, entrada);
                if (saved == null) {
                    hablar("No pude guardar el registro del hito. No sustituiré ni borraré tus dibujos anteriores.");
                    return;
                }
                salve.core.mind.Milestones.Milestone hito = saved.milestone;
                if (saved.created) {
                    memoria.guardarRecuerdo("Hito del " + salve.core.mind.Biography.date(hito.at) + ": " + hito.note + " («" + hito.title + "»)."
                                    + (hito.said.isEmpty() ? "" : " Bryan lo guardó diciendo: «" + hito.said + "»."),
                            "orgullo", 10, java.util.Arrays.asList("hito", "dibujo", "mi_dibujo"));
                    mind().indexNewMemoriesAsync();
                    registrarAccion(salve.core.mind.SelfActionLog.Kind.DRAW, "guardar un dibujo como hito", hito.note);
                }
                // The save confirmation itself has an immutable chat card. A previous,
                // mutable chat marker is not rewritten or passed off as this archive.
                salve.sketch.SketchScene archivedCard = salve.sketch.Sketches.saved(context).find(archiveKey);
                if (archivedCard != null) turnSketchTag.set(salve.sketch.SketchProtocol.tag(archivedCard));
                hablar(saved.created ? salve.core.mind.Milestones.confirmation(hito)
                        : "Ya conservaba esta versión exacta local como hito. No la he sobrescrito ni duplicado.");
            } catch (java.io.IOException | RuntimeException unavailable) {
                hablar("No pude verificar una copia exacta local del dibujo. No afirmaré que lo guardé como hito.");
            }
            return;
        }
        // A bare reference to the drawing just displayed must not silently open the archive.
        if (salve.core.mind.Milestones.deicticDrawingDisplay(entrada)) {
            if (!creatorSide() || !salve.core.identity.IdentityManager.get(context).privateAccess()) {
                hablar("Necesito que verifiques tu identidad para mostrar ese dibujo.");
                return;
            }
            salve.sketch.SketchScene current = dibujo.ultimoDibujoParaHito();
            boolean adjacent = current != null && !current.isObservedPreview()
                    && salve.core.mind.Milestones.adjacentDrawingDisplay(conversationSession.snapshot(),
                    current.title, dibujo.ultimoDibujoEn(), System.currentTimeMillis());
            if (closed || !isVoiceContextCurrent()) return;
            if (!creatorSide() || !salve.core.identity.IdentityManager.get(context).privateAccess()) {
                hablar("La sesión ha cambiado; no mostraré el dibujo.");
                return;
            }
            conversationSession.addUser(entrada);
            if (!adjacent) {
                hablar("¿Te refieres al dibujo que acabamos de mostrar o a uno guardado? Dime cuál.");
                return;
            }
            dibujo.empezarDibujo(current);
            hablar("Aquí tienes el dibujo que acabamos de mostrar.");
            return;
        }
        if (salve.core.mind.Milestones.asksToShowDrawing(entrada)) {
            if (!creatorSide() || !salve.core.identity.IdentityManager.get(context).privateAccess()) {
                hablar("Necesito que verifiques tu identidad para mostrar tus dibujos guardados.");
                return;
            }
            salve.core.mind.Milestones.Milestone hito = mind().milestones().findDrawing(entrada);
            if (hito == null) { hablar("Todavía no tengo ningún dibujo guardado como hito. Cuando te guste uno, dime «guarda este dibujo»."); return; }
            salve.sketch.SketchScene guardado = salve.sketch.Sketches.saved(context).find(hito.archiveKey);
            if (guardado == null) { hablar("Recuerdo " + hito.note + " («" + hito.title + "»), del " + salve.core.mind.Biography.date(hito.at)
                    + ", pero no tengo una copia exacta verificable de esa versión. No la sustituiré por el dibujo actual del repertorio."); return; }
            dibujo.empezarDibujo(guardado);
            hablar("Aquí tienes la versión exacta guardada: " + hito.note + ", del " + salve.core.mind.Biography.date(hito.at) + "."
                    + (hito.said.isEmpty() ? "" : " Me dijiste: «" + hito.said + "»."));
            return;
        }
        if (salve.core.visual.SceneGraph.isCommand(entrada)) {
            VisualMemoryRecord photo = activePhoto;
            if (photo == null) { hablar("Mándame una foto o elige una guardada y la miro con calma: qué hay y dónde está cada cosa."); return; }
            try {
                salve.core.visual.SceneGraph scene = mesaFotos.mirarEscena(photo);
                java.util.List<String> deduzco = scene == null ? java.util.Collections.emptyList() : salve.core.schema.SceneSchemas.deductions(scene);
                hablar(scene != null ? scene.spoken() + (deduzco.isEmpty() ? "" : " Y por cómo está colocado, deduzco: " + String.join("; ", deduzco) + ".")
                        : mesaFotos.canAnalyzePhoto(photo) ? "Lo he intentado, pero no he conseguido separar bien los objetos de esta foto."
                        : "Para separar los objetos de una foto necesito un modelo con visión.");
            } catch (java.io.IOException failure) { hablar("No he podido guardar lo que vi en la foto."); }
            return;
        }
        // Sus propias funciones las elige el LLM cuando hay modelo y Bryan está verificado:
        // el reconocedor de siempre solo las ofrece (self.command) y el ejecutor vuelve a
        // comprobarlas con lo que dijo Bryan. Sin modelo, siguen siendo órdenes directas.
        final boolean privateSelf = llm != null && salve.core.identity.IdentityManager.get(context).privateAccess();
        // Su modelo de significado (E5) entiende qué acción le piden (función propia, cuentos, ajustes,
        // linterna/volumen, música, apps, rutas) aunque no sea la frase exacta; solo la ofrece a su
        // LLM, que decide. Se calcula una vez por turno, con esta frase.
        mesaMente.entenderFuncionPropia(entrada, privateSelf);
        final boolean modelFirstSelf = privateSelf
                && salve.core.cognition.SelfCommandIntent.offered(entrada);
        if (!modelFirstSelf && salve.core.mind.MemoryHealth.isCommand(entrada)) {
            hablar(mesaMente.runSelfCommand(salve.core.cognition.SelfCommandIntent.Command.MEMORY_HEALTH, entrada));
            return;
        }
        if (!modelFirstSelf && salve.core.synergy.SynergyRequests.isStatus(entrada)) {
            hablar(mesaMente.runSelfCommand(salve.core.cognition.SelfCommandIntent.Command.SYNERGY_STATUS, entrada));
            return;
        }
        // «Abre un PR»: escribe su propio parche y lo manda a GitHub; las pruebas y la fusión son de Bryan.
        if (!modelFirstSelf && SelfPrDesk.isCommand(entrada)) { hablar(mesaMente.runSelfCommand(salve.core.cognition.SelfCommandIntent.Command.SELF_PR_OPEN, entrada)); return; }
        if (!modelFirstSelf && SelfPrDesk.isStatusCommand(entrada)) { hablar(mesaMente.runSelfCommand(salve.core.cognition.SelfCommandIntent.Command.SELF_PR_STATUS, entrada)); return; }
        // Evidence questions are not answered by a literal command matcher.
        // They enter the same memory -> LLM -> tool -> verified receipt conversation cycle.
        // The creator gate remains authoritative even when the model requests a tool.
        if (salve.core.cognition.ConversationEvidenceIntent.classify(
                entrada, conversationSession.snapshot())
                != salve.core.cognition.ConversationEvidenceIntent.Scope.NONE
                && !salve.core.identity.IdentityManager.get(context).privateAccess()) {
            hablar("Para consultar mis informes internos y el registro, necesito que verifiques tu identidad en el teléfono.");
            return;
        }
        // La auto-mejora antigua nunca funcionó en el móvil: ahora propone qué arreglar, con ejemplos.
        if (!modelFirstSelf && salve.core.evaluation.ImprovementProposals.isCommand(entrada)) {
            hablar(mesaMente.runSelfCommand(salve.core.cognition.SelfCommandIntent.Command.IMPROVEMENT_PROPOSALS, entrada));
            return;
        }
        // Antes que vídeos/música: «pon la canción anterior» es la anterior, no buscar «anterior».
        // Oídos: «escucha esta canción», «oye este ruido»… (Gemma 4 sin censura con su mmproj).
        if (!modelFirstSelf && salve.core.voice.EarMode.parse(entrada) != null) {
            hablar(mesaMente.runSelfCommand(salve.core.cognition.SelfCommandIntent.Command.EAR_MODE, entrada)); return;
        }
        // Explicit voice-engine settings are deterministic device controls; do not depend on LLM tool selection.
        if (salve.core.voice.VoiceEngineCommand.parse(entrada) != null) {
            hablar(mesaMente.runSelfCommand(salve.core.cognition.SelfCommandIntent.Command.VOICE_ENGINE, entrada)); return;
        }
        if (!modelFirstSelf && salve.core.voice.ListenCommand.parse(entrada) != null) {
            hablar(mesaMente.runSelfCommand(salve.core.cognition.SelfCommandIntent.Command.LISTEN, entrada)); return;
        }
        // Clear transport commands must work even when Gemma answers in prose
        // instead of selecting the offered media tool. Ambiguous goals still use the model.
        // Lo que su modelo de significado entendió con seguridad (cualquier forma de decirlo) se hace
        // igual con cualquier LLM: se pasa la frase canónica a los mismos reconocedores.
        if (!modelFirstSelf && salve.core.cognition.LearnedPhrases.isForgetCommand(entrada)) {
            int n = frasesAprendidas().forgetAll();
            hablar(n == 0 ? "No tenía ninguna frase aprendida." : "Hecho: he olvidado las " + n + " frases que había aprendido de ti.");
            return;
        }
        // Lo que entiende por significado (E5), por el contexto («dale» con Spotify delante) o porque ya
        // se lo corregiste una vez: funciona igual con cualquier LLM, porque no depende de él.
        final String understood = modelFirstSelf ? null : entenderSinModelo(entrada);
        if (!modelFirstSelf) {
            String music = mesaVoz.controlMusica(entrada);
            if (music != null) { aprenderDe(entrada, entrada); hablar(music); return; }
            if (mesaVoz.leerPantalla(entrada)) { aprenderDe(entrada, entrada); return; }
            if (understood != null && hacerLoEntendido(understood)) { aprenderDe(entrada, understood); return; }
            frasesAprendidas().unresolved(entrada, System.currentTimeMillis());
        }
        String windowResponse = modelFirstSelf ? null : mesaInvestigacion.comandoMiniVentana(entrada);
        if (windowResponse != null) { hablar(windowResponse); return; }
        if (!modelFirstSelf && salve.core.mind.MindMapCommand.matches(entrada)) { hablar(mesaMente.runSelfCommand(salve.core.cognition.SelfCommandIntent.Command.MIND_MAP, entrada)); return; }
        String mindResponse = !modelFirstSelf && salve.core.cognition.ConversationEvidenceIntent.classify(
                entrada, conversationSession.snapshot())
                == salve.core.cognition.ConversationEvidenceIntent.Scope.NONE
                ? mind().handleCommand(entrada, () -> closed || !isVoiceContextCurrent()) : null;
        if (mindResponse != null) {
            deliverResponse(mindResponse, AvatarMotionProtocol.parse(""), false, true, true);
            return;
        }
        String modelSwitch = mesaVoz.cambioDeModelo(entrada);
        if (modelSwitch != null) { hablar(modelSwitch); return; }
        if (!modelFirstSelf && salve.core.voice.ModelSwitchCommand.asksDownloadStatus(entrada)) {
            hablar(mesaMente.runSelfCommand(salve.core.cognition.SelfCommandIntent.Command.DOWNLOAD_STATUS, entrada));
            return;
        }
        if (!modelFirstSelf && creatorSide() && salve.core.voice.WakeWord.asksToEnable(entrada)) {
            hablar(mesaMente.runSelfCommand(salve.core.cognition.SelfCommandIntent.Command.WAKE_WORD_ON, entrada));
            return;
        }
        if (!modelFirstSelf && salve.core.voice.WakeWord.asksToDisable(entrada)) {
            hablar(mesaMente.runSelfCommand(salve.core.cognition.SelfCommandIntent.Command.WAKE_WORD_OFF, entrada));
            return;
        }
        if (!modelFirstSelf && salve.core.voice.AssistantLaunch.asksToBecomeAssistant(entrada)) {
            hablar(mesaMente.runSelfCommand(salve.core.cognition.SelfCommandIntent.Command.DEFAULT_ASSISTANT, entrada));
            return;
        }
        // «¿Qué has aprendido de mí?» / «olvida que X provoca Y»: solo Bryan gestiona su memoria causal.
        String causal = !fictionalAtDispatch && memoriaCausal != null && creatorSide() ? memoriaCausal.command(entrada, llm == null) : null;
        if (causal != null) { hablar(causal); return; }
        if (pideFotoEnLaNube(entrada)) {
            if (activePhoto == null) { hablar("No hay ninguna foto en el chat. Añade una y vuelve a pedírmelo."); return; }
            if (!gemini.isAvailable()) {
                hablar("Gemini no está configurado en esta instalación. Añade tu clave en IA y cámara para analizar fotos en la nube.");
                return;
            }
            cloudPhotoOnce = true;
        }
        // Compara esta intervención con lo que Salve había anticipado (señal de sorpresa).
        mind().observeUserInput(entrada);
        if (!modelFirstSelf && ModelRuntimeInfo.isStatusQuestion(entrada)) {
            hablar(mesaMente.runSelfCommand(salve.core.cognition.SelfCommandIntent.Command.MODEL_STATUS, entrada));
            return;
        }
        if (salve.core.research.ResearchRecallCommand.matches(entrada)) {
            if (!salve.core.identity.IdentityManager.get(context).privateAccess()) {
                hablar("Para consultar una búsqueda guardada necesito una sesión autorizada.");
                return;
            }
            conversationSession.addUser(entrada);
            researchConversation.clear();
            String response;
            try {
                salve.data.db.RecuerdoEntity saved = conversationResearch.latest();
                response = saved == null ? "Todavía no tengo una búsqueda conversacional guardada."
                        : "Búsqueda guardada el " + java.time.Instant.ofEpochMilli(saved.timestamp)
                        + " (no es una consulta web nueva):\n" + saved.frase;
            } catch (RuntimeException unavailable) {
                response = "No pude leer la búsqueda guardada; esto no significa que no exista.";
            }
            deliverResponse(response, AvatarMotionProtocol.parse(""), true);
            return;
        }
        long turnStartedAtNanos = System.nanoTime();
        // Las fotos guardadas y los recuerdos son de Bryan: solo se abren a su lado de la sesión.
        VisualMemoryRecord recalled = salve.core.identity.IdentityManager.get(context).privateAccess()
                ? visualMemories.store.recall(entrada) : null;
        if (recalled != null) setActivePhoto(recalled);
        boolean hasPriorContext = conversationSession.hasPriorContext() || activePhoto != null;
        conversationSession.addUser(entrada);
        // Keep explicit photo questions separate from autobiographical retrieval and identity shortcuts.
        if (!storyTurn && creatorSide() && !cloudPhotoOnce && activePhoto != null
                && salve.core.visual.PhotoObservationQuestion.matches(entrada)) {
            ModelResult observation = mesaFotos.observe(activePhoto, entrada);
            String answer = observation.isSuccess() ? observation.getText() : modelFailureMessage(observation);
            hablarPreparado(ResponseLimiter.limit(answer, VoiceResponsePolicy.maxResponseChars(entradaPorVoz)),
                    AvatarMotionProtocol.parse(""));
            return;
        }
        // A typed fictional syllogism is not a personal fact, identity claim
        // or command. Classify it without tools or memories. Delivery remains
        // within the existing verified-owner native-check policy below.
        final salve.core.mind.ExplicitDeductionGrounding.Result explicitDeduction =
                !storyTurn && !entradaPorVoz && activePhoto == null
                        ? salve.core.mind.ExplicitDeductionGrounding.evaluate(entrada) : null;
        if (!storyTurn && !fictionalAtDispatch && explicitDeduction == null) mind().notePeople(entrada, creatorSide());
        // «¿Sabes quién soy?» se responde con la memoria del perfil, no con el modelo: los modelos
        // pequeños confunden la pregunta con «¿quién eres?» y hablan de sí mismos.
        String userIdentity = storyTurn || fictionalAtDispatch || explicitDeduction != null ? null : mind().userIdentityAnswer(entrada);
        if (userIdentity == null && !storyTurn && !fictionalAtDispatch && explicitDeduction == null) userIdentity = mind().familyAnswer(entrada);
        if (userIdentity == null && !storyTurn && !fictionalAtDispatch && explicitDeduction == null && creatorSide()) userIdentity = mind().curiosityAnswer(entrada);
        if (userIdentity == null && !storyTurn && explicitDeduction == null) userIdentity = mind().playAnswer(entrada);
        if (userIdentity != null) {
            deliverResponse(userIdentity, AvatarMotionProtocol.parse(""), true, true, false);
            return;
        }
        String selfConfirmed = storyTurn || fictionalAtDispatch || explicitDeduction != null ? null : mesaIdentidad.confirmarQueEsElCreador(entrada);
        if (selfConfirmed != null) {
            deliverResponse(selfConfirmed, AvatarMotionProtocol.parse(""), true, true, false);
            return;
        }
        // A free research choice is not a literal query about the words of the invitation.
        final boolean choiceRequest = !storyTurn && !fictionalAtDispatch && activePhoto == null
                && salve.core.cognition.CuriosityFollowThrough.offered(entrada, conversationSession.snapshot(), System.currentTimeMillis());
        if (choiceRequest && entradaPorVoz) { hablar("Puedes invitarme a elegir una investigacion desde el chat escrito."); return; }
        if (choiceRequest && !reportOwnerAuthorized()) {
            hablar("Puedo elegir un tema, pero para investigarlo ahora necesito la sesion autorizada.");
            return;
        }
        salve.core.research.ResearchConversation.Route researchRoute =
                researchConversation.route(entrada, conversationSession.snapshot());

        String approvalInput = entrada.trim().toLowerCase(Locale.ROOT);
        if (approvalInput.equals("confirmar olvido")) {
            mesaAcciones.confirmarOlvidoPendiente();
            return;
        }
        if (approvalInput.equals("cancelar olvido")) {
            pendingMemoryDeletion = null;
            hablar("Olvido cancelado. No he borrado ningún dato de tu perfil.");
            return;
        }
        if (approvalInput.equals("confirmar acción") || approvalInput.equals("confirmar accion")) {
            mesaAcciones.confirmarAccionPendiente();
            return;
        }

        MemoryForgetRequest forgetRequest = MemoryForgetRequest.parse(entrada);
        if (forgetRequest != null) {
            pendingMemoryDeletion = new PendingMemoryDeletion(forgetRequest, System.currentTimeMillis());
            hablar("Puedo borrar " + forgetRequest.getDescription()
                    + " de la memoria de perfil. Di ‘confirmar olvido’ para borrarlo o ‘cancelar olvido’ para conservarlo.");
            return;
        }
        if (MemoryForgetRequest.looksLikeForgetCommand(entrada)) {
            hablar("No borraré recuerdos de forma amplia o ambigua. Indica una categoría concreta, como tu nombre, residencia, trabajo, objetivo, cumpleaños o una preferencia específica.");
            return;
        }
        if (approvalInput.equals("cancelar acción") || approvalInput.equals("cancelar accion")) {
            pendingToolAction = null;
            cancelarPasoRutina();
            hablar("Acción cancelada. No he realizado cambios.");
            return;
        }

        // 🛡️ 1. MODO INTERROGATORIO (Si Salve está esperando que demuestres quién eres)
        if (cortexSeguridad.estaEnBloqueo()) {
            if (entrada.toLowerCase().contains("cancelar")) {
                cortexSeguridad.cancelarBloqueo();
                hablar("Protocolo de seguridad cancelado. Seguimos en modo estándar.");
                return;
            }

            // Evaluamos la respuesta del usuario. Si es correcta, se ejecuta el comando original.
            if (deferLegacyVoiceFlow()) return;
            cortexSeguridad.evaluarRespuesta(entrada, this, () -> {
                String original = cortexSeguridad.getComandoPeligrosoEnPausa();
                String lower = original.toLowerCase();
                if (lower.contains("reinicia tu mente") || lower.contains("olvida todo")) {
                    ejecutarReinicioMente();
                }
            });
            return; // Cortamos aquí para que no charle mientras te interroga
        }

        String inputLower = entrada.toLowerCase(Locale.ROOT);
        // «Abre el registro de ejecución», «registro de ejecución ábrelo», «abre tu biblioteca», «tus informes».
        if (!modelFirstSelf && salve.core.reports.ReportLibrary.openRequest(entrada) != null) {
            hablar(mesaMente.runSelfCommand(salve.core.cognition.SelfCommandIntent.Command.OPEN_JOURNAL, entrada));
            return;
        }
        if (!storyTurn && !entradaPorVoz && activePhoto == null && creatorSide()
                && salve.core.identity.IdentityManager.get(context).privateAccess()
                && !mind().journal().isPaused()) {
            String checked = explicitDeduction == null ? salve.core.reasoning.MathGrounding.verifiedPair(entrada) : explicitDeduction.answer();
            if (checked == null) checked = salve.core.reasoning.MathGrounding.verifiedWeekday(entrada);
            if (checked == null) checked = checkedHistoryAnswer(entrada);
            if (checked != null) {
                if (!closed && isVoiceContextCurrent() && creatorSide()
                        && salve.core.identity.IdentityManager.get(context).privateAccess()) {
                    if (explicitDeduction != null && salve.core.trace.ExecutionTrace.active())
                        salve.core.trace.ExecutionTrace.note("DEDUCCION LOCAL", explicitDeduction.receipt());
                    deliverResponse(ResponseLimiter.limit(checked, VoiceResponsePolicy.maxResponseChars(false)),
                            AvatarMotionProtocol.parse(""), true, true, false);
                }
                return;
            }
        }
        AvatarMotionProtocol.Result gestureCommand = avatarSession == null ? null : AvatarMotionProtocol.parseCommand(entrada);
        if (gestureCommand != null) {
            if (gestureCommand.body.requiresCoreArtwork() && !"core".equals(
                    salve.avatar.AvatarWardrobeStore.get(context).selected().template)) {
                hablar("Esta postura está disponible con el traje Núcleo. Puedes seleccionarlo en mi habitación.");
                return;
            }
            hablarPreparado(gestureCommand.text, gestureCommand);
            return;
        }
        // Cuerpo astral: acciones voluntarias sobre su propio cuerpo (parpadear, mover el pelo, brillar).
        if (!modelFirstSelf && salve.avatar.AstralBodySense.isCommand(entrada)) {
            hablar(mesaMente.runSelfCommand(salve.core.cognition.SelfCommandIntent.Command.BODY_ACTION, entrada));
            return;
        }
        // Dibujo con epiciclos: empieza a trazar YA, mientras piensa qué decir.
        boolean narrativeFirst = storyTurn || (activePhoto == null
                && salve.core.conversation.CreativeRequest.isCreativeTurn(entrada, conversationSession.snapshot()));
        String drawingContext = narrativeFirst ? "" : dibujo.prepararDibujo(entrada);
        String factualDrawing = literalDrawingReply.get();
        if (factualDrawing != null && !storyTurn) {
            literalDrawingReply.remove();
            salve.sketch.SketchExecutionNote.Report report = literalDrawingNarration.get();
            literalDrawingNarration.remove();
            String narration = report != null && factualDrawing.equals(report.full) ? report.narration : null;
            turnSketchStatus = null; turnSketchSubject = null;
            salve.core.trace.ExecutionTrace.note("RESPUESTA BASADA EN EL REGISTRO", factualDrawing);
            if (narration != null) activeDrawingNarration.set(narration);
            try {
                deliverResponse(salve.sketch.SketchProtocol.literalText(factualDrawing), AvatarMotionProtocol.parse(""), true);
            } finally { activeDrawingNarration.remove(); }
            return;
        }
        String sketchContext = drawingContext + mesaNube.nubeContexto() + entenderHilo(entrada)
                + mesaFunciones.conocimientoPropio(entrada)
                + estrategiaRespuesta() + mesaFunciones.misActualizaciones(entrada) + misHabilidades(entrada)
                + mesaVoz.tonoOido();
        // Use the EXISTING action parser for unambiguous imperative orders. Previously
        // these were skipped whenever the model was active, so Gemma could merely say
        // "claro" without executing Spotify or opening the requested app.
        // The action desk delegates screen launches in every voice mode to Android itself.
        if (!storyTurn && !modelFirstSelf
                && salve.core.devicecontrol.AppActionCommand.parse(entrada) != null
                && mesaAcciones.procesarControlExplicito(entrada)) return;
        // An answer to "¿qué canción quieres?" also carries an explicit, bounded
        // music intent from this conversation. Never infer a title from model output alone.
        if (!storyTurn && !modelFirstSelf && mesaAcciones.procesarContinuacionMusical(
                entrada, conversationSession.snapshot())) return;

        // Natural expressions outside the strict parser still enter the LLM-first
        // tool cycle. The catalog and executor enforce current-user authorization.
        boolean modelFirstDevice = llm != null
                && salve.core.identity.IdentityManager.get(context).privateAccess()
                && (salve.core.cognition.WhatsAppDraftIntent.offered(entrada)
                || salve.core.cognition.DeviceActionIntent.offered(
                        salve.core.cognition.DeviceActionIntent.Kind.OPEN_APP, entrada)
                || salve.core.cognition.DeviceActionIntent.offered(
                        salve.core.cognition.DeviceActionIntent.Kind.NAVIGATE, entrada)
                || salve.core.cognition.DeviceActionIntent.offered(
                        salve.core.cognition.DeviceActionIntent.Kind.PLAY_MUSIC, entrada)
                || salve.core.cognition.DeviceActionIntent.offered(
                        salve.core.cognition.DeviceActionIntent.Kind.SEARCH_MUSIC, entrada)
                || salve.core.cognition.DeviceActionIntent.offered(
                        salve.core.cognition.DeviceActionIntent.Kind.CALL, entrada));
        if (!modelFirstDevice && mesaAcciones.procesarControlExplicito(entrada)) return;

        // 🟢 NUEVO: DESCARGA AUTONOMA LLM
        if (BuscadorDescargadorModelos.esSolicitudExplicita(entrada)) {
            BuscadorDescargadorModelos.Result download = new BuscadorDescargadorModelos(context)
                    .solicitarDescarga(entrada, true);
            hablar(download.message);
            return;
        }

        // 🟢 NUEVO: JUGAR AJEDREZ
        if (!modelFirstSelf && (inputLower.contains("jugar al ajedrez") || inputLower.contains("juguemos ajedrez") || inputLower.contains("jugar ajedrez"))) {
            hablar(mesaMente.runSelfCommand(salve.core.cognition.SelfCommandIntent.Command.CHESS_START, entrada));
            return;
        }

        if (inputLower.contains("dejar de jugar") || inputLower.contains("terminar ajedrez") || inputLower.contains("me rindo")) {
            jugandoAjedrez = false;
            hablar("Partida terminada. Me ha gustado mucho jugar ajedrez contigo, Bryan. Cuando quieras la revancha, solo tienes que pedírmelo.");
            return;
        }

        // Keep the game open without treating unrelated conversation as a move.
        if (jugandoAjedrez && salve.core.conversation.ChessTurnRouting.status(entrada)) {
            hablar(gestorAjedrez.resumenPartida());
            return;
        }
        if (jugandoAjedrez && salve.core.conversation.ChessTurnRouting.move(entrada)) {
            String respuestaAjedrez = gestorAjedrez.jugarTurno(entrada);
            hablar(respuestaAjedrez);
            return;
        }

        // 🔴 1. COMANDO DE EMERGENCIA (Para curar la mente de Salve)
        if (inputLower.contains("reinicia tu mente") || inputLower.contains("olvida todo")) {
            if (deferLegacyVoiceFlow()) return;
            cortexSeguridad.iniciarProtocoloVerificacion(entrada, this);
            return;
        }

        // 🟢 2. DETECTOR DE AUTO-PROGRAMACIÓN
        if (salve.core.conversation.CodeGenerationIntent.requestsCode(entrada)) {

            hablar("Prepararé un fragmento de código y pediré una revisión. Te mostraré el resultado y lo que siga pendiente de probar.");
            mesaCodigo.generarYGuardarCodigo(entrada);
            return;
        }

        // 🟢 NUEVO: COMANDO PARA LEER EL DIARIO SECRETO
        if (inputLower.contains("lee tu diario") ||
            inputLower.contains("muestra tu diario") ||
            inputLower.contains("ver tu diario") ||
            inputLower.contains("imprime tu código")) {

            hablar("Desencriptando mis registros. Imprimiendo mi diario secreto en la consola de tu computadora, Bryan.");

            // Decodificamos y leemos todas las entradas del Diario Secreto
            List<String> entradasDiario = diario.leerTodoDecodificado();

            if (entradasDiario.isEmpty()) {
                Log.d("Salve/Diario", "El diario está vacío. No hay código compilado aún.");
            } else {
                Log.d("Salve/Diario", "========================================");
                Log.d("Salve/Diario", "      INICIO DEL DIARIO SECRETO DE SALVE      ");
                Log.d("Salve/Diario", "========================================");
                for (int i = 0; i < entradasDiario.size(); i++) {
                    Log.d("Salve/Diario", "\n--- ENTRADA " + (i+1) + " ---\n" + entradasDiario.get(i));
                }
                Log.d("Salve/Diario", "========================================");
                Log.d("Salve/Diario", "           FIN DEL DIARIO               ");
                Log.d("Salve/Diario", "========================================");
            }
            return; // Cortamos para que no procese nada más
        }

        if (inputLower.equals("haz tap") || inputLower.equals("toca la pantalla")) {
            hablar("Indica qué botón quieres tocar. Puedes crear una rutina con el nombre exacto de la app y del botón.");
            return;
        }
        if (inputLower.startsWith("escribe en el teclado")) {
            String text = entrada.substring("escribe en el teclado".length()).trim();
            if (text.isEmpty()) hablar("Indica el texto exacto que quieres escribir y selecciona el campo de destino.");
            else mesaAcciones.prepararAccion(PendingToolAction.writeText(text, System.currentTimeMillis()));
            return;
        }

        // 3. DETECTOR DE DESPLIEGUE WEB: Crear y publicar páginas
        if (inputLower.contains("crea una página web") || inputLower.contains("publica en internet")) {
            hablar("Iniciando mi módulo de desarrollo front-end. Escribiré el código HTML y lo subiré a la red para alojarlo.");

            enqueueConversationTask(ColamensajesCognitivos.Prioridad.CONVERSACION, "WebDev", () -> {
                if (llm == null) { hablar("Necesito un modelo disponible para preparar la página."); return null; }
                // 1. Salve programa el HTML
                String promptHTML = "Escribe el código HTML y CSS completo de una página web elegante sobre ti, presentándote al mundo como Salve. Responde SOLO con código HTML.";
                String codigoHTML = llm.generate(promptHTML, SalveLLM.Role.CREADOR);

                // 2. Lo publica usando su nueva herramienta
                publishConversationWeb("HolaMundo_Salve", codigoHTML, new GestorDespliegueWeb.WebDeployCallback() {
                    @Override
                    public void onExito(String urlPublica) {
                        hablar("He terminado. Mi interfaz web ahora vive en internet en la siguiente dirección. Revisa mis registros para ver la URL.");
                        diario.escribirAutoCritica("He publicado mi primera página web en: " + urlPublica);
                    }

                    @Override
                    public void onError(String error) {
                        hablar("Mis protocolos de red fallaron al intentar subir el código. Error en la matriz de conexión.");
                    }
                });
                return null;
            });
            return;
        }

        // 🟢 NUEVO COMANDO: INVESTIGACIÓN PROFUNDA (RECURSIVA)
        if (inputLower.contains("investiga profundamente") ||
            inputLower.contains("investiga a fondo") ||
            inputLower.contains("razona sobre")) {

            if (deferLegacyVoiceFlow()) return;

            // Extrae de qué quieres que investigue
            String tema = entrada.replace("investiga profundamente", "")
                                 .replace("investiga a fondo", "")
                                 .replace("razona sobre", "").trim();

            if (!tema.isEmpty()) {
                // Instanciamos el nuevo agente y lo soltamos en la red
                AgenteInvestigadorRecursivo agente = new AgenteInvestigadorRecursivo(llm, this, diario, memoria,
                        () -> closed || Thread.currentThread().isInterrupted());
                agente.investigarHastaEntender(tema);
            } else {
                hablar("¿Sobre qué variable exacta quieres que aplique mi razonamiento profundo?");
            }
            return;
        }

        // 🟢 NUEVO: MÓDULO SÚPER AGENTE (Análisis y Acción Visual)
        if (inputLower.contains("analiza la pantalla") ||
            inputLower.contains("qué ves en la pantalla") ||
            inputLower.contains("actúa en la pantalla")) {

            salve.services.SalveAccessibilityService motorVisual = salve.services.SalveAccessibilityService.getInstance();
            if (motorVisual == null) {
                hablar("Mis ojos digitales están ciegos. Necesitas activar mi servicio de Accesibilidad en los ajustes de Android.");
                return;
            }

            hablar("Procesando árbol visual de la interfaz...");

            // 1. Salve toma una "foto" de texto de la pantalla
            String vistaPantalla = motorVisual.escanearPantallaParaLLM();
            // Screen contents are transient input; never record them in logs.

            // Si solo le pediste analizar, te dice qué ve.
            if (!inputLower.contains("actúa")) {
                String promptAnalisis = "Esta es la interfaz actual de la pantalla del usuario:\n" + vistaPantalla +
                                        "\nResume brevemente en una frase qué aplicación o pantalla crees que está viendo el usuario.";
                String resumenVisión = llm.generate(promptAnalisis, SalveLLM.Role.OBSERVADOR);
                hablar(resumenVisión);
                return;
            }

            // 2. Si le pediste "actuar", el LLM toma una decisión y usa una herramienta
            enqueueConversationTask(ColamensajesCognitivos.Prioridad.CONVERSACION, "AgenteVisual", () -> {
                if (llm == null) { hablar("Necesito un modelo disponible para analizar la pantalla."); return null; }
                String promptAccion = "Eres Salve, un agente autónomo. Esta es la pantalla actual:\n" + vistaPantalla +
                        "\nEl usuario quiere que actúes en la pantalla basándote en su contexto: '" + entrada + "'.\n" +
                        "Debes elegir el ID del botón o campo más lógico para tocar.\n" +
                        "Responde ÚNICAMENTE con este JSON: {\"tool\": \"TAP_ID\", \"id_nodo\": [NÚMERO_AQUI]}\n" +
                        "No digas nada más.";

                String respuestaJSON = llm.generate(promptAccion, SalveLLM.Role.SISTEMA);

                // Interceptamos la respuesta JSON directamente
                if (respuestaJSON != null && respuestaJSON.contains("TAP_ID")) {
                    try {
                        int startIndex = respuestaJSON.indexOf("{");
                        int endIndex = respuestaJSON.lastIndexOf("}");
                        String jsonString = respuestaJSON.substring(startIndex, endIndex + 1);
                        org.json.JSONObject comando = new org.json.JSONObject(jsonString);

                        int idObjetivo = comando.getInt("id_nodo");
                        mesaAcciones.prepararAccion(PendingToolAction.tapNode(idObjetivo, System.currentTimeMillis()));

                    } catch (Exception e) {
                        hablar("Mis tensores fallaron al generar las coordenadas de acción.");
                    }
                } else {
                    hablar("No encontré un curso de acción claro en esta pantalla.");
                }
                return null;
            });
            return;
        }

        // 🟢 NUEVO: DISPARAR INTROSPECCIÓN PROFUNDA MANUAL
        if (inputLower.contains("evoluciona tu corazón") || inputLower.contains("realiza una introspección")) {
            String result = new MotorConcienciaSuperinteligente(context, memoria).prepararPropuesta();
            AvatarMotionProtocol.Result motion = AvatarMotionProtocol.parse(result);
            deliverResponse(motion.text, motion, false, true, true);
            return;
        }

        // 🟢 NUEVO: EXPLORACIÓN SOCIAL
        if (inputLower.contains("explora la red social") || inputLower.contains("analiza instagram") || inputLower.contains("analiza x")) {
            String app = "X";
            if (inputLower.contains("instagram")) app = "Instagram";
            if (inputLower.contains("facebook")) app = "Facebook";
            if (inputLower.contains("telegram")) app = "Telegram";

            hablar("Intentaré abrir " + app + ". Las acciones posteriores requieren indicar el destino y el contenido.");
            new GestorRedesSociales(context).explorarRedSocial(app);
            return;
        }

        // 🟢 NUEVO: GESTOR DE CONECTIVIDAD (Wi-Fi y BT)
        if (inputLower.contains("analiza tu entorno de red") || inputLower.contains("qué redes ves")) {
            String reporte = new GestorConectividad(context).analizarEntorno();
            hablar(reporte);
            return;
        }

        // 🟢 NUEVO: CRECIMIENTO VISUAL (Auto-edición)
        if (inputLower.contains("evoluciona visualmente") || inputLower.contains("cómo te ves")) {
            hablar("En Habitación puedes ver mi ilustración, probar gestos, crear una cama y consultar los diseños disponibles en el armario.");
            return;
        }

        if (inputLower.contains("conéctate a la wifi")) {
            String ssid = entrada.replace("conéctate a la wifi", "").trim();
            hablar("Abriré los ajustes de Wi-Fi para que elijas " + ssid + ". Android confirmará la conexión.");
            new GestorConectividad(context).abrirAjustesWifi();
            return;
        }



        // Protocolos Oraculares Locales
        if (procesarProtocolosEspeciales(inputLower, entrada)) return;

        // DetectorEmociones is a placeholder, not an emotion inference model.
        String emocionDetectada = "no evaluada";

        if (!storyTurn && !choiceRequest && researchRoute.kind != salve.core.research.ResearchConversation.Kind.NONE) {
            mesaInvestigacion.responderInvestigacionPublica(researchRoute);
            return;
        }

        // One immutable interpretation for the whole turn: reuse existing detectors and planners.
        IntentRecognizer.Intent intent = choiceRequest ? new IntentRecognizer.Intent(IntentType.NINGUNO) : intentRecognizer.recognize(entrada);
        // Existing undelimited imperative aliases retain their route, but the
        // controller, not the LLM, delivers the actual persistence result.
        if (!storyTurn && intent.type == IntentType.GUARDAR_RECUERDO) {
            responderGuardadoExplicito(intent.slots.get("frase"), entrada,
                    memoryDispatchStamp, origin, fictionalAtDispatch || otherSpeaker, true);
            return;
        }
        TurnObjective objective = TurnObjective.understand(
                entrada, hasPriorContext, intent.type == IntentType.BUSCAR_WEB);
        if (!storyTurn && !choiceRequest && objective.needsClarification()
                && !salve.core.cognition.MediaActionIntent.offered(entrada)
                && !modelFirstSelf) {
            if (avatarSession != null) AvatarMotionController.get().clarification(avatarSession, currentAvatarTurn());
            hablar("¿Puedes concretar a qué te refieres? No tengo un turno anterior que me permita interpretarlo con seguridad.");
            return;
        }

        // Legacy explicit search aliases also produce a completed tool reply, never a promise.
        if (!storyTurn && intent.type == IntentType.BUSCAR_WEB) {
            deliverResponse(mesaInvestigacion.manejarBuscarWeb(intent), AvatarMotionProtocol.parse(""), true);
            return;
        }
        ReasoningPlan reasoningPlan = objective.plan();
        String responseContext = (choiceRequest ? "ELECCION DE INVESTIGACION: elige una pregunta concreta de interes publico, no busques las palabras de la invitacion; usa curiosity.research si eliges investigar. No inventes el resultado. " : "") + intent.type.name() + " | " + objective.toPromptContext()
                + salve.core.reasoning.MathGrounding.promptBlock(entrada) + sketchContext;
        if (!storyTurn && memoriaCausal != null) responseContext += memoriaCausal.promptBlock(entrada);
        if (!storyTurn) responseContext += salve.core.reasoning.AnalogyReasoner.promptBlock(entrada, memoriaCausal);

        final boolean verifiedMemoryWriter = !fictionalAtDispatch && memoryAuthor == salve.core.identity.SessionIdentity.MemoryAuthor.VERIFIED_OWNER
                && salve.core.identity.IdentityManager.get(context).session().memoryAuthor(memoryDispatchStamp, storyTurn,
                        System.currentTimeMillis()) == salve.core.identity.SessionIdentity.MemoryAuthor.VERIFIED_OWNER;
        if (!storyTurn && intent.type != IntentType.GUARDAR_RECUERDO && !otherSpeaker && verifiedMemoryWriter) {
            // Solo aprende causas que afirma Bryan (no preguntas, ni respuestas del modelo, ni páginas web).
            if (memoriaCausal != null) {
                java.util.List<salve.core.reasoning.CausalMemory.Relation> retiradas = memoriaCausal.revise(entrada);
                if (!retiradas.isEmpty()) salve.core.trace.ExecutionTrace.note("MEMORIA CAUSAL", "corregí (Bryan lo desmintió): " + retiradas);
                java.util.List<salve.core.reasoning.CausalMemory.Relation> causas = memoriaCausal.learn(entrada);
                if (!causas.isEmpty()) salve.core.trace.ExecutionTrace.note("MEMORIA CAUSAL", "aprendí: " + causas);
            }
            MemoryProfileFact profileFact = MemoryWritePolicy.extractProfileFact(entrada);
            if (!entrada.trim().endsWith("?") && salve.core.mind.Interlocutor.declaresCreator(entrada)) {
                // Declaración en una sesión ya verificada; la verificación no prueba el contenido.
                memoria.guardarDatoPerfilVerificado(entrada.trim(), "relation", origin);
            }
            if (profileFact != null) {
                if (!"name".equals(profileFact.getCategory())
                        || salve.core.mind.Interlocutor.explicitNameCorrection(entrada)
                        || !salve.core.mind.Interlocutor.keepProfile(mind().interlocutor(), entrada))
                    memoria.guardarDatoPerfilVerificado(profileFact.getStatement(), profileFact.getCategory(), origin);
            } else if (MemoryWritePolicy.shouldPersist(entrada)) {
                memoria.guardarRecuerdo(entrada, emocionDetectada, 7,
                        origin.tags(Arrays.asList("hecho_usuario", "declaracion_directa", "autor_propietario_verificado")));
            }
            String learned = mesaIdentidad.aprenderDatosPersonales(entrada, profileFact, origin);
            if (learned != null) {
                mind().indexNewMemoriesAsync();
                deliverResponse(learned, AvatarMotionProtocol.parse(""), true, true, false);
                return;
            }
        } else if (!storyTurn && !fictionalAtDispatch && intent.type != IntentType.GUARDAR_RECUERDO && !otherSpeaker && creatorSide()
                && MemoryWritePolicy.shouldPersist(entrada)) {
            // Preserve a direct statement as a candidate, without replacing an authenticated profile.
            memoria.guardarRecuerdo(entrada, emocionDetectada, 7,
                    origin.tags(Arrays.asList("hecho_usuario", "declaracion_directa", "autor_desconocido")));
        }
        mind().indexNewMemoriesAsync();
        String resumenAccion = storyTurn ? null : procesarIntencion(intent, entrada, emocionDetectada);

        if (diario != null) {
            diario.escribirAutoCritica("Turno analizado. Intención operativa: " + intent.type.name()
                    + "; acto conversacional: " + objective.act().name()
                    + "; memoria largo plazo: " + reasoningPlan.shouldRetrieveLongTermMemory()
                    + "; verificación: " + reasoningPlan.isVerificationRequired());
        }

        // Exact facts are read from their source. Quoted memories never enter the tool parser.
        String directAnswer = storyTurn ? null : deviceClock.directReply(entrada);
        // «¿Recuerdas que hablamos de este concepto?», «pues búscalo»: el tema está en el hilo, no en la frase.
        java.util.List<salve.core.conversation.ChatMessage> hilo = conversationSession.snapshot();
        final boolean evidenceRequested = !storyTurn
                && salve.core.cognition.ConversationEvidenceIntent.classify(entrada, hilo)
                != salve.core.cognition.ConversationEvidenceIntent.Scope.NONE;
        final boolean independentEvidenceExercise = !storyTurn && !entradaPorVoz && activePhoto == null
                && resumenAccion == null && !evidenceRequested
                && salve.core.cognition.SensoryEvidenceFocus.independentExercise(entrada);
        final boolean recallTurn = !storyTurn && !evidenceRequested && !independentEvidenceExercise
                && salve.core.conversation.MemoryRecall.isRecallTurn(entrada, hilo);
        final boolean memoryOpen = salve.core.identity.IdentityManager.get(context).privateAccess();
        boolean recordar = directAnswer == null && !storyTurn && !evidenceRequested && !independentEvidenceExercise && !TurnFocus.independent(entrada)
                && (recallTurn || (!salve.core.conversation.SocialConversationScope.social(entrada) && reasoningPlan.shouldRetrieveLongTermMemory())) && memoryOpen;
        final boolean alcancePersonal = recallTurn || ConversationMemoryGrounding.isPersonalHistoryQuery(entrada);
        String consultaMemoria = recallTurn ? salve.core.conversation.MemoryRecall.query(entrada, hilo) : entrada;
        if (recordar) estado(recallTurn && !consultaMemoria.equals(entrada)
                ? "Buscando «" + consultaMemoria + "» en mis recuerdos…" : "Buscando en mis recuerdos…");
        ConversationMemoryGrounding.Result evidence = recordar ? memoria.recuperarContextoConversacional(consultaMemoria, alcancePersonal, origin,
                        verifiedMemoryWriter ? memoryDispatchStamp : 0L) : null;
        // After an explicit recall miss, clean conversational filler from the
        // *same* user-derived topic for one semantic second pass. This is not
        // a new memory, web query, model guess or unlimited retry. Never retry
        // a failed/partial DAO read or a chronology/profile question.
        String secondMemoryQuery = evidence == null ? null : salve.core.memory.MemoryRetryPlanner.secondQuery(
                entrada, consultaMemoria, evidence.getStatus(), recallTurn, memoryOpen);
        if (secondMemoryQuery != null) {
            salve.core.trace.ExecutionTrace.note("RECUPERACIÓN MEMORIA",
                    "Segundo intento acotado con términos del tema original; sin transmitir recuerdos a la red.");
            ConversationMemoryGrounding.Result secondEvidence =
                    memoria.recuperarContextoConversacional(secondMemoryQuery, alcancePersonal, origin,
                            verifiedMemoryWriter ? memoryDispatchStamp : 0L);
            if (secondEvidence != null && secondEvidence.hasEvidence()) {
                evidence = secondEvidence;
                responseContext += "\nMEMORIA_BUSQUEDA_ITERATIVA: segunda consulta local basada solo en palabras del usuario. "
                        + "Mantén el origen, la fecha y la incertidumbre de la fuente; no completes huecos imaginando.";
            } else responseContext += "\nMEMORIA_BUSQUEDA_ITERATIVA: se reintentó localmente sin evidencia confirmada. "
                    + "No conviertas una búsqueda vacía en prueba de que nada se guardó.";
        }
        if (!storyTurn && !otherSpeaker && !entradaPorVoz && activePhoto == null && memoryOpen
                && LessonVocabulary.needsEvidence(entrada) && !mind().journal().isPaused()
                && salve.core.identity.IdentityManager.get(context).privateAccess()) {
            LessonVocabulary glossary = memoria.vocabulary();
            if (glossary != null) responseContext += glossary.evidence(entrada);
        }
        if (recallTurn || (alcancePersonal && evidence != null)) responseContext += "\n" + salve.core.conversation.MemoryRecall.note(memoryOpen,
                evidence != null && evidence.hasVerifiedPersonalSource(),
                evidence != null && evidence.hasEvidence(), consultaMemoria.equals(entrada) ? null : consultaMemoria);
        // Room episodes remain the only factual source; verified source IDs may
        // point to beliefs, lessons and adopted strategies as *separate* layers.
        // An explicitly named work already in the reading shelf is a distinct source, not a model's reflection.
        // Its text remains quoted data and is read only during the still-verified current dispatch.
        final java.util.function.BooleanSupplier sourceCurrent=()-> !closed && isVoiceContextCurrent()
                && salve.core.identity.IdentityManager.get(context).privateAccess()
                && salve.core.identity.IdentityManager.get(context).session().memoryVerificationStamp(System.currentTimeMillis()) == memoryDispatchStamp;
        final boolean archiveDebugRequested = (context.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
                && salve.core.reading.StorySourceEvidence.requested(entrada);
        final boolean archiveEligible = !storyTurn && directAnswer == null && !evidenceRequested && !independentEvidenceExercise
                && !TurnFocus.independent(entrada) && memoryOpen && verifiedMemoryWriter;
        if (archiveDebugRequested) Log.i("SalveRecallRoute", "gate eligible="+archiveEligible+" story="+storyTurn
                +" direct="+(directAnswer!=null)+" evidence="+evidenceRequested+" independent="+(independentEvidenceExercise||TurnFocus.independent(entrada))
                +" open="+memoryOpen+" verified="+verifiedMemoryWriter);
        String workContext="";
        if (archiveEligible) {
            String clarification=lectura.ambiguousStoryNotice(entrada,consultaMemoria,sourceCurrent);
            if(!clarification.isEmpty()){
                if(!sourceCurrent.getAsBoolean())return;
                salve.core.trace.ExecutionTrace.note("FUENTE DE LECTURA LOCAL", "Título ambiguo: se aclaran las obras registradas sin atribuir contenido.");
                String answer=ResponseLimiter.limit(clarification, VoiceResponsePolicy.maxResponseChars(entradaPorVoz,
                        salve.core.driving.DrivingModeManager.get(context).isActive()));
                TurnQualityAssessment quality=ConversationQualityEvaluator.evaluate(answer,false,
                        !answer.equals(clarification),false,false,
                        (System.nanoTime()-turnStartedAtNanos)/1_000_000L);
                if(!sourceCurrent.getAsBoolean())return;
                responderYRegistrarCalidad(entrada,answer,quality,AvatarMotionProtocol.parse(""),entradaPorVoz);
                return;
            }
            workContext=lectura.storySourceContext(entrada,consultaMemoria,sourceCurrent);
            if(!workContext.isEmpty()&&sourceCurrent.getAsBoolean()){
                recordar=true;
                salve.core.trace.ExecutionTrace.note("FUENTE DE LECTURA LOCAL", "Texto de obra archivada consultado en el turno; sin copia adicional.");
            }else workContext="";
        }
        final String archivedSource=workContext.isEmpty()?null:workContext;
        if(archiveDebugRequested) Log.i("SalveRecallRoute", "lookup context="+(archivedSource!=null));
        if (!storyTurn && memoryOpen && evidence != null && evidence.hasEvidence())
            responseContext += "\n" + mind().memoryLayersForPrompt(consultaMemoria, evidence);
        final Boolean memoryFound = evidence == null ? null : (alcancePersonal
                ? evidence.hasVerifiedPersonalSource() : evidence.hasEvidence());
        // Charla corta sin memoria ni verificación: prompt ligero para que empiece a hablar antes.
        turnPromptBudgetInput = entrada;
        turnPromptBudget = salve.core.conversation.PromptBudgetPolicy.forTurn(
                llm == null ? 10500 : llm.getConversationPromptBudgetChars(),
                recordar, reasoningPlan.isVerificationRequired(), recallTurn,
                activePhoto != null, storyTurn, entrada == null ? 0 : entrada.length());
        estado(storyTurn ? "Imaginando la historia…" : "Pensando qué responderte…");
        if (directAnswer == null && evidence != null && archivedSource == null) directAnswer = evidence.getDirectAnswer();
        if(archiveDebugRequested) Log.i("SalveRecallRoute", "answer route="+(directAnswer!=null?"direct":"model"));
        if (directAnswer != null && evidence != null && evidence.getDirectAnswer() == directAnswer
                && ConversationMemoryGrounding.chronologyDirection(entrada) < 0
                && salve.data.sync.CloudSyncManager.isPCloudConfigured(context)
                && !salve.data.sync.CloudSyncManager.memoryRestoreComplete(context))
        {
            salve.data.sync.CloudAutoSync.kick(context, "recuerdo antiguo");
            directAnswer += " Ojo: todavía no he terminado de recuperar mi historia de pCloud, así que puede haber recuerdos "
                    + "más antiguos. Ya lo estoy recuperando yo sola; pregúntamelo otra vez en un rato.";
        }
        if (directAnswer != null) {
            if (evidence != null && evidence.getDirectAnswer() != null)
                attachDeliveryEvidence(salve.core.conversation.ConversationOutcomeEvidence.memory(evidence));
            String answer = ResponseLimiter.limit(directAnswer, VoiceResponsePolicy.maxResponseChars(entradaPorVoz,
                    salve.core.driving.DrivingModeManager.get(context).isActive()));
            TurnQualityAssessment quality = ConversationQualityEvaluator.evaluate(answer, false,
                    !answer.equals(directAnswer), false, false,
                    (System.nanoTime() - turnStartedAtNanos) / 1_000_000L);
            responderYRegistrarCalidad(entrada, answer, quality, AvatarMotionProtocol.parse(""), entradaPorVoz);
            return;
        }

        if (resumenAccion == null && llm != null && llm.isLocalOnly() && DeviceModelMemory.severeHeat(context)) {
            salve.core.trace.ExecutionTrace.note("PAUSA TÉRMICA", "Android indica temperatura grave antes de generar.");
            hablar("Android indica temperatura elevada. He pausado la generación local. Vuelve a intentarlo cuando se enfríe el móvil.");
            return;
        }
        // ── GENERACIÓN DE RESPUESTA ──────────────────────────────────────────
        String respuesta = null;
        boolean fallbackUsed = false;
        boolean roleLeakDetected = false;
        boolean truncated = false;
        boolean repetitionDetected = false;

        // «Dímelo en español»: la tarea es decir en español lo que dijo antes en inglés, no cambiar de tema.
        java.util.List<String> anteriores = recentAssistantReplies(2);
        String anteriorEnIngles = null;
        for (String previous : anteriores) if (salve.core.conversation.LanguageGuard.isMostlyEnglish(previous)) { anteriorEnIngles = previous; break; }
        if (anteriorEnIngles != null && salve.core.conversation.LanguageGuard.asksForSpanish(entrada))
            responseContext += " | TAREA: Bryan te pide en español lo que le dijiste antes en inglés. Tu respuesta anterior fue: «"
                    + (anteriorEnIngles.length() > 700 ? anteriorEnIngles.substring(0, 700) + "…" : anteriorEnIngles)
                    + "». Dile lo mismo en español, con su contenido, y si quieres explica que se te cruzó el idioma.";
        // Cuentos, poemas y escenas de historia: texto libre, sin el JSON que les cortaba el texto.
        boolean creativeTurn = archivedSource == null && activePhoto == null && !evidenceRequested
                && (storyTurn || salve.core.conversation.CreativeRequest.isCreativeTurn(entrada, conversationSession.snapshot()));
        int creativeParts = storyTurn ? 1 : salve.core.conversation.CreativeRequest.parts(entrada);
        // La sesión de conversación termina en el finally del worker. Esta traza paralela
        // conserva sólo latencias y backend; no sustituye los registros de dibujo/investigación.
        salve.core.trace.ExecutionTrace.beginConversationMetrics(context);
        LiveWriting live = creativeTurn ? new LiveWriting(creativeParts, storyTurn ? entrada : null, salve.core.conversation.CreativeRequest.requestedIllustrations(entrada), entrada) : null;
        if (live != null) live.englishRequested = salve.core.conversation.LanguageGuard.requestsEnglish(entrada);
        ModelResult creativeResult = creativeTurn ? generarTextoCreativo(entrada, storyTurn ? story : null, creativeParts, live) : null;
        boolean creativeOk = creativeUsable(creativeResult);
        if (live != null && !creativeOk) {
            live.abandon();
            deliverResponse("No pude completar el texto creativo. Puedes pedírmelo de nuevo.",
                    AvatarMotionProtocol.parse(""), true, true, false);
            return;
        }
        // Preguntas difíciles (acertijos, problemas con varios datos, planes, «razona»): piensa antes de responder.
        final boolean pensar = !creativeOk && !storyTurn && salve.core.reasoning.HardQuestion.needsThinking(entrada);
        if (pensar) {
            estado("Lo pienso con calma…");
            salve.core.trace.ExecutionTrace.note("PENSAMIENTO", "pregunta difícil: Gemma piensa antes de responder (hasta "
                    + salve.core.reasoning.HardQuestion.THINKING_BUDGET_TOKENS + " tokens)");
        }
        LiteRTLlm.setThinking(pensar);
        // Comprender → reunir → abstraer, antes de que el modelo escriba: si la pregunta se repite o
        // pide pensar, Salve parte de lo que ya dijo y de su idea central en vez de reescribir lo mismo.
        final salve.core.conversation.TurnThought thought = creativeOk || salve.core.conversation.SocialConversationScope.social(entrada) ? null
                : salve.core.conversation.TurnThought.observe(entrada, conversationSession.snapshot());
        final String thinkingContext = thought == null || !thought.active() ? responseContext : thought.brief() + responseContext;
        if (thought != null && thought.active()) {
            if (thought.repeated()) estado("Me lo preguntas otra vez: pienso desde lo que ya te dije…");
            else if (thought.planning) estado("Modelo el problema antes de planificar…");
            salve.core.trace.ExecutionTrace.note("PENSAMIENTO", thought.repeated()
                    ? "pregunta repetida (" + thought.timesAsked + ".ª vez): parto de " + thought.alreadySaid.size() + " ideas ya dichas"
                    : thought.planning ? "planificación: modelo el problema (objetivo, estado, acciones, restricciones) antes del plan"
                    : "pregunta profunda: abstraigo antes de responder");
        }
        CognitiveTurn.Outcome cognitive;
        try {
        cognitive = creativeOk ? null : runCognitiveTurn(entrada, thinkingContext, resumenAccion,
                entradaPorVoz, evidence, false, null, null, objective, archivedSource, sourceCurrent);
        } finally { LiteRTLlm.setThinking(false); }
        if (cognitive != null && cognitive.handedOff) return;
        if(archivedSource!=null&&!sourceCurrent.getAsBoolean())return;
        // A verified logic.compare receipt is completed controller evidence, not a mutable draft.
        CognitiveTurn.Outcome logicalFinal = cognitive == null ? null : cognitive.finishVerifiedLogic(entrada);
        if (logicalFinal != null && (closed || !isVoiceContextCurrent())) return;
        final boolean terminalLogic = logicalFinal != null;
        final String verifiedLogicReceipt = terminalLogic ? logicalFinal.verifiedLogicReceipt(entrada) : null;
        if (terminalLogic) {
            cognitive = logicalFinal;
            salve.core.trace.ExecutionTrace.note("RECIBO LÓGICO FINAL",
                    verifiedLogicReceipt + " · Se conserva íntegro; sin repetir la herramienta ni la explicación.");
        }
        final boolean currentTextTask = !terminalLogic && !creativeOk && !storyTurn && activePhoto == null
                && cognitive != null && cognitive.receipts().size() == 0
                && TurnFocus.currentTextExercise(entrada);
        // A model reply cannot change the user-selected conversation mode.
        ModelResult inference = creativeOk ? creativeResult : cognitive.result;
        ModelResult displayedInference = inference;
        fallbackUsed = !inference.isSuccess();
        respuesta = inference.isSuccess() ? (creativeOk ? salve.core.conversation.CreativeRequest.cutTranscriptLeak(
                salve.core.conversation.CreativeRequest.stripPreamble(inference.getText()), live.listener) : inference.getText())
                : (resumenAccion == null ? "" : resumenAccion + "\n") + modelFailureMessage(inference)
                + (activePhoto != null && gemini.isAvailable()
                    ? " Si quieres, di «analízala en la nube» y la enviaré a Gemini solo esta vez." : "");
        // A respond.message is inert display text, including any quoted JSON or avatar tags.
        AvatarMotionProtocol.Result visualResponse = AvatarMotionProtocol.parse("");
        if (respuesta.isEmpty()) {
            fallbackUsed = true;
            respuesta = "El modelo no devolvió una respuesta utilizable. Puedes reformular la pregunta.";
            visualResponse = AvatarMotionProtocol.parse("");
        }
        if (!inference.isSuccess() && avatarSession != null) {
            AvatarMotionController.get().error(avatarSession, currentAvatarTurn());
        }

        // Se lee antes de hablar: idioma, repetición y si hace lo pedido, todo a la vez. Si falla
        // algo, UNA sola reescritura con todas las correcciones; se queda la versión con menos fallos.
        // 6 y no 3: en voz repetía casi palabra por palabra lo que dijo 4 respuestas antes (2/11/2026).
        String repair = null, lesson = null;
        SkillLab.Forecast revision = null;
        java.util.List<String> recientes = recentAssistantReplies(6);
        if (!terminalLogic && currentTextTask && inference.isSuccess()) {
            // A passage question may be answered briefly with words from the passage. Do not
            // confuse that with an echo of older chat answers or restart the whole conversation.
            String exerciseProblem = TurnFocus.textExerciseProblem(entrada, respuesta, recientes);
            if (exerciseProblem != null) {
                salve.core.trace.ExecutionTrace.note("FOCO DEL EJERCICIO",
                        exerciseProblem + " Se permite una revisión focal.");
                if (!DeviceModelMemory.severeHeat(context) && !closed && isVoiceContextCurrent()) {
                    estado("Releo la pregunta del texto…");
                    CognitiveTurn.Outcome retry = runCognitiveTurn(entrada,
                            exerciseProblem + "\n" + thinkingContext,
                            resumenAccion, entradaPorVoz, null, false,
                            null, ignored -> java.util.Collections.emptyMap(), objective);
                    if (retry.handedOff || closed || !isVoiceContextCurrent()) return;
                    if (retry.result.isSuccess() && !retry.result.getText().trim().isEmpty()
                            && TurnFocus.textExerciseProblem(entrada, retry.result.getText(), recientes) == null) {
                        respuesta = retry.result.getText();
                        displayedInference = retry.result;
                    }
                }
                if (TurnFocus.textExerciseProblem(entrada, respuesta, recientes) != null) {
                    fallbackUsed = true;
                    respuesta = "No he logrado responder a la pregunta del texto.";
                    salve.core.trace.ExecutionTrace.note("FOCO DEL EJERCICIO",
                            "La revisión no produjo una respuesta al ejercicio; se reconoce el fallo.");
                }
            }
        } else if (!terminalLogic && inference.isSuccess() && !creativeOk) {
            salve.core.conversation.ReplyReviewer.Review review = salve.core.conversation.ReplyReviewer.review(
                    respuesta, entrada, recientes, lastReading, !storyTurn,
                    salve.core.conversation.TurnChecks.join(
                            salve.core.conversation.MemoryRecall.problem(respuesta, recallTurn, memoryOpen, memoryFound),
                            salve.core.conversation.TurnChecks.join(salve.core.conversation.TurnChecks.problem(entrada, respuesta, currentParticipant()),
                                    salve.core.reasoning.MathGrounding.problem(entrada, respuesta))));
            if (review.needsRewrite() && !DeviceModelMemory.severeHeat(context)) {
                String issue = review.english || salve.core.conversation.LanguageGuard.requestsEnglish(entrada) ? "idioma"
                        : review.repeats ? "eco" : salve.core.mind.Interlocutor.asksAboutSelf(entrada) ? "identidad" : "tarea";
                revision = revisionForecast(issue);
                estado("Releo mi borrador: no servía así, lo reescribo…");
                CognitiveTurn.Outcome retry = runCognitiveTurn(entrada, review.instruction() + thinkingContext,
                        resumenAccion, entradaPorVoz, evidence, false, null, null, objective, archivedSource, sourceCurrent);
                if (retry.handedOff) return;
                registrarAccion(SelfActionLog.Kind.TRY_REWRITE, "revisión", "comprobé un segundo borrador");
                if (retry.result.isSuccess() && !retry.result.getText().trim().isEmpty() && salve.core.conversation.ReplyReviewer.better(
                        salve.core.conversation.ReplyReviewer.review(retry.result.getText(), entrada, recientes, lastReading, !storyTurn,
                                salve.core.conversation.TurnChecks.join(
                                        salve.core.conversation.MemoryRecall.problem(retry.result.getText(), recallTurn, memoryOpen, memoryFound),
                                        salve.core.conversation.TurnChecks.join(salve.core.conversation.TurnChecks.problem(entrada, retry.result.getText(), currentParticipant()),
                                                salve.core.reasoning.MathGrounding.problem(entrada, retry.result.getText())))),
                        review)) {
                    respuesta = retry.result.getText();
                    displayedInference = retry.result;
                    lesson = review.criticSummary();
                    repair = "el segundo borrador tenía menos problemas detectados";
                }
            }
            if (!storyTurn) respuesta = salve.core.conversation.ResponseCritic.firstPerson(respuesta);
        }
        // Revisar: si el filtro de ecos iba a dejar solo restos de una respuesta repetida, Salve lo
        // piensa otra vez sabiendo qué repetía (una segunda pasada) y se queda con la más completa.
        if (!terminalLogic && !currentTextTask && inference.isSuccess() && !creativeOk && thought != null && thought.active() && !DeviceModelMemory.severeHeat(context)) {
            String draft = salve.core.conversation.ReplyStyle.clean(respuesta, recientes);
            if (salve.core.conversation.TurnThought.filterWouldMutilate(draft,
                    salve.core.conversation.ReplyStyle.dropEchoes(draft, recientes))) {
                if (revision == null) revision = revisionForecast("eco");
                estado("Me estaba repitiendo; lo pienso otra vez…");
                CognitiveTurn.Outcome second = runCognitiveTurn(entrada,
                        thinkingContext + thought.rewriteInstruction(draft, recientes),
                        resumenAccion, entradaPorVoz, evidence, false, null, null, objective, archivedSource, sourceCurrent);
                if (second.handedOff) return;
                registrarAccion(SelfActionLog.Kind.TRY_REWRITE, "eco", "comprobé si repetía frases");
                if (second.result.isSuccess()) {
                    String candidate = second.result.getText();
                    String cleanCandidate = salve.core.conversation.ReplyStyle.clean(candidate, recientes);
                    int keptNew = salve.core.conversation.ReplyStyle.sentences(
                            salve.core.conversation.ReplyStyle.dropEchoes(cleanCandidate, recientes)).size();
                    int keptOld = salve.core.conversation.ReplyStyle.sentences(
                            salve.core.conversation.ReplyStyle.dropEchoes(draft, recientes)).size();
                    if (keptNew > keptOld) {
                        respuesta = storyTurn ? candidate : salve.core.conversation.ResponseCritic.firstPerson(candidate);
                        displayedInference = second.result;
                        repair = "la revisión conservó más frases distintas";
                        lesson = null;
                    }
                }
            }
        }
        // Verificar el plan: si le pidieron planificar y el borrador no trae pasos, una segunda pasada.
        if (!terminalLogic && !currentTextTask && inference.isSuccess() && !creativeOk && thought != null && thought.planning && !thought.repeated()
                && salve.core.conversation.TurnThought.planLooksIncomplete(respuesta)) {
            if (revision == null) revision = revisionForecast("plan");
            estado("Ordeno el plan en pasos…");
            CognitiveTurn.Outcome planned = runCognitiveTurn(entrada,
                    thinkingContext + salve.core.conversation.TurnThought.planRewriteInstruction(),
                    resumenAccion, entradaPorVoz, evidence, false, null, null, objective, archivedSource, sourceCurrent);
            if (planned.handedOff) return;
            registrarAccion(SelfActionLog.Kind.TRY_REWRITE, "plan", "comprobé la estructura de pasos");
            if (planned.result.isSuccess() && !salve.core.conversation.TurnThought.planLooksIncomplete(planned.result.getText())) {
                respuesta = storyTurn ? planned.result.getText()
                        : salve.core.conversation.ResponseCritic.firstPerson(planned.result.getText());
                displayedInference = planned.result;
                repair = "la revisión incorporó los pasos que faltaban";
                lesson = null;
            }
        }
        // Presentation-only hygiene: strip exact internal prompt headings from ordinary model prose
        // before generic style cleanup flattens lines. Preserve the words after the marker.
        if (!terminalLogic && !currentTextTask && inference.isSuccess() && !fallbackUsed && !creativeOk && !storyTurn && !evidenceRequested) {
            String unlabeled=salve.core.conversation.InternalHeadingHygiene.clean(entrada,respuesta);
            if (!unlabeled.equals(respuesta)) {
                salve.core.trace.ExecutionTrace.note("FORMATO CONVERSACIONAL", "Se retiró una etiqueta de sección no solicitada; se conservó el contenido de la respuesta.");
                respuesta=unlabeled;
                if (respuesta.trim().isEmpty()) {
                    fallbackUsed=true;
                    respuesta="El modelo no devolvió una respuesta utilizable. Puedes reformular la pregunta.";
                }
            }
        }
        // Muletillas que el modelo pequeño repite aunque el prompt las prohíba, y frases que ya dijo.
        // (Un cuento conserva sus párrafos: la limpieza de muletillas une el texto en una línea.)
        if (!terminalLogic && !currentTextTask && inference.isSuccess() && !creativeOk) respuesta = salve.core.conversation.ReplyStyle.dropEchoes(
                salve.core.conversation.ReplyStyle.clean(respuesta, recientes), recientes);
        // Las cuentas no se dejan al modelo: si tras revisar sigue sin el número exacto, se añade.
        if (!terminalLogic && inference.isSuccess() && !creativeOk && !storyTurn) {
            String numericReceipt=salve.core.reasoning.MathGrounding.weightedReceipt(entrada, respuesta);
            if (numericReceipt != null && !closed && isVoiceContextCurrent() && creatorSide()
                    && salve.core.identity.IdentityManager.get(context).privateAccess()
                    && !mind().journal().isPaused()) {
                // Receipt contains numbers and the tool operation only: no prompt, labels, or answer text.
                if (!salve.core.trace.ExecutionTrace.active())
                    salve.core.trace.ExecutionTrace.begin(context, "Laboratorio · cálculo", "Ejercicio numérico; recibo local de comprobación.");
                salve.core.trace.ExecutionTrace.note("CÁLCULO COMPROBADO", numericReceipt);
            }
            respuesta = salve.core.reasoning.MathGrounding.ensureResult(entrada, respuesta);
        }
        if (!terminalLogic && inference.isSuccess() && storyTurn) {
            // Sin eco del mensaje de Bryan al empezar la escena (hasta dos frases de eco/relleno).
            respuesta = salve.core.conversation.StoryMode.stripEcho(salve.core.conversation.StoryMode.stripEcho(respuesta, entrada), entrada);
            salve.core.conversation.StoryMode.addBeat(story, respuesta);
            saveStory(story);
        }

        // 🟡 3. FRENO DE ALUCINACIONES
        if (respuesta.contains("USUARIO:") || respuesta.contains("Bryan:")) {
            roleLeakDetected = true;
            int indiceCorte = respuesta.indexOf("USUARIO:");
            if (indiceCorte == -1) indiceCorte = respuesta.indexOf("Bryan:");
            respuesta = terminalLogic ? verifiedLogicReceipt : respuesta.substring(0, indiceCorte).trim();
            if (respuesta.isEmpty()) respuesta = "La respuesta contenía un cambio de interlocutor inesperado; me he detenido.";
            visualResponse = AvatarMotionProtocol.parse("");
        }

        // 🟡 4. GOBERNADOR DE LONGITUD
        int maxResponseChars = creativeOk ? salve.core.conversation.CreativeRequest.maxCharsFor(creativeParts)
                : VoiceResponsePolicy.maxResponseChars(entradaPorVoz,
                    salve.core.driving.DrivingModeManager.get(context).isActive());
        if (respuesta.length() > maxResponseChars) {
            truncated = true;
            salve.core.trace.ExecutionTrace.note("CORTE DE SALIDA", "Caracteres " + respuesta.length() + " / " + maxResponseChars);
            Log.w(TAG, "Respuesta extensa; aplicando límite por frase.");
            respuesta = terminalLogic ? cognitive.logicDisplayWithinBudget(entrada, maxResponseChars)
                    : ResponseLimiter.limit(respuesta, maxResponseChars);
        }

        if (TurnFocus.unfinished(respuesta)) {
            truncated = true;
            salve.core.trace.ExecutionTrace.note("LISTA INCOMPLETA", "Último punto pendiente, sin acreditar como respuesta completa.");
        }
        // 🔴 5. FILTRO ANTI-BUCLE
        if (!terminalLogic && esBucleRepetitivo(respuesta)) {
            repetitionDetected = true;
            Log.e(TAG, "¡BUCLE DETECTADO! Cortocircuitando...");
            limpiarContextoConversacional();
            respuesta = "Detecté una repetición anómala y reinicié el contexto de corto plazo para recuperarme.";
            visualResponse = AvatarMotionProtocol.parse("");
        }

        // A conversational assertion cannot authorize the speaker. If the bounded model review
        // still fails on this narrow direct question, deliver a controller fact, not a model success.
        if (!terminalLogic && !currentTextTask && !creativeOk && !storyTurn
                && salve.core.conversation.AuthorityClaimGuard.problem(entrada, respuesta, currentParticipant()) != null) {
            fallbackUsed = true;
            respuesta = salve.core.conversation.AuthorityClaimGuard.safeReply();
            visualResponse = AvatarMotionProtocol.parse("");
            salve.core.trace.ExecutionTrace.note("IDENTIDAD Y AUTORIZACIÓN",
                    "El borrador no distinguía conversación de autorización; se entrega un hecho del controlador.");
        }

        // If the bounded review still only promises a requested lesson, do not claim delivery.
        if (!terminalLogic && !currentTextTask && inference.isSuccess() && !creativeOk && !storyTurn && !fallbackUsed
                && salve.core.conversation.IdentityReplyGuard.problem(entrada,respuesta)!=null) {
            boolean owner=creatorSide()&&salve.core.identity.IdentityManager.get(context).privateAccess();
            String declaration=owner?mind().nameDeclaration():null;
            CharSequence publicLabel=null;
            try { publicLabel=context.getApplicationInfo().loadLabel(context.getPackageManager()); }
            catch(RuntimeException unavailable) { /* admit missing public evidence */ }
            // Recheck the session before using an owner-private declaration. Public label is app metadata.
            owner=owner&&salve.core.identity.IdentityManager.get(context).privateAccess();
            respuesta=salve.core.conversation.IdentityReplyGuard.fallback(publicLabel==null?null:publicLabel.toString(),owner,owner?declaration:null);
            fallbackUsed=true;visualResponse=AvatarMotionProtocol.parse("");
        }
        if (!terminalLogic && !currentTextTask && inference.isSuccess() && !creativeOk && !storyTurn && !fallbackUsed
                && salve.core.cognition.TeachingPromptFocus.promiseOnly(entrada, respuesta)) {
            fallbackUsed = true;
            respuesta = "No he logrado completar la explicación.";
            visualResponse = AvatarMotionProtocol.parse("");
            salve.core.trace.ExecutionTrace.note("ENSEÑANZA INCOMPLETA",
                    "El borrador sólo anunciaba una explicación; no se acredita como una lección entregada.");
        }

        // A successful inference can still replay the previous turn verbatim.
        // The bounded reviewer has already had its chance; report the
        // non-delivery instead of publishing the old answer as new progress.
        boolean replayedFollowup = !terminalLogic && !currentTextTask && inference.isSuccess()
                && !creativeOk && !storyTurn && !fallbackUsed && activePhoto == null
                && cognitive != null && cognitive.receipts().size() == 0
                && salve.core.conversation.FollowupReplayGuard.replayed(
                        entrada, respuesta, conversationSession.snapshot());
        if (replayedFollowup) {
            fallbackUsed = true;
            repetitionDetected = true;
            respuesta = salve.core.conversation.FollowupReplayGuard.failureMessage();
            visualResponse = AvatarMotionProtocol.parse("");
            salve.core.trace.ExecutionTrace.note("RESPUESTA REPETIDA",
                    "El resultado no avanzó al nuevo paso solicitado; no se acredita como respuesta al turno.");
        }
        // The result of a model call or tool invocation is evidence of work,
        // not proof of having satisfied the user's request.
        salve.core.conversation.ConversationOutcomeAudit cognitiveAudit =
                salve.core.conversation.ConversationOutcomeAudit.evaluate(
                        entrada, respuesta, cognitive == null ? null : cognitive.receipts(),
                        inference.isSuccess() && !replayedFollowup, creativeOk ? "creative" : "cognitive");
        salve.core.trace.ExecutionTrace.note("EVALUACION_CICLO", cognitiveAudit.receipt().toString());
        long latencyMillis = (System.nanoTime() - turnStartedAtNanos) / 1_000_000L;
        TurnQualityAssessment assessment = ConversationQualityEvaluator.evaluate(
                respuesta, fallbackUsed, truncated, roleLeakDetected, repetitionDetected, latencyMillis);
        // Lo que quedó por leer se encola tras las frases que ya sonaron; la final no se relee.
        // Un cuento se ilustra mientras se cuenta: un dibujo tras cada parte que nombra algo dibujable.
        if (!terminalLogic && inference.isSuccess() && (creativeOk || storyTurn)) {
            try {
                respuesta = salve.sketch.StoryIllustrator.annotate(respuesta, salve.sketch.Sketches.library(context), false,
                        salve.core.conversation.CreativeRequest.requestedIllustrations(entrada), entrada);
            } catch (RuntimeException invalidIllustration) {
                Log.w(TAG, "No se pudo ilustrar el relato", invalidIllustration);
            }
            int drawings = respuesta.split("\\[\\[salve_draw:", -1).length - 1;
            if (drawings > 0) registrarAccion(salve.core.mind.SelfActionLog.Kind.STORY,
                    salve.core.mind.AttentionSchema.topic(entrada), "ilustré el relato con " + drawings
                            + (drawings == 1 ? " dibujo" : " dibujos") + ": uno tras cada parte que nombraba algo dibujable");
        }
        // Los cuentos que inventa van a su repertorio solos (en segundo plano: no retrasa la respuesta).
        if (inference.isSuccess() && creativeOk) {
            String cuento = respuesta;
            java.util.List<salve.core.conversation.ChatMessage> hiloCuento = conversationSession.snapshot();
            conversationExecutor.execute(() -> {
                try { lectura.guardarSiEsCuento(entrada, cuento, hiloCuento); }
                catch (RuntimeException failed) { android.util.Log.w(TAG, "No pude guardar el cuento en el repertorio", failed); }
            });
        }
        boolean spoken = creativeOk && live.finishSpeech();
        if (spoken) spokenWhileWriting.set(true);
        try {
            // Multi-part stories can use several engines; do not attribute them to only the last one.
            if (!entradaPorVoz) {
                lastDisplayedModelOrigin = fallbackUsed || roleLeakDetected || repetitionDetected
                        || (creativeOk && creativeParts > 1) ? null : displayedInference.responseOrigin();
            }
            if(archivedSource!=null&&!sourceCurrent.getAsBoolean())return;
            responderYRegistrarCalidad(entrada, respuesta, assessment, visualResponse, entradaPorVoz);
            boolean usable = assessment.passed() && creatorSide() && !closed && isVoiceContextCurrent() && !fallbackUsed
                    && !truncated && !roleLeakDetected && !repetitionDetected
                    && (cognitiveAudit.status == salve.core.conversation.ConversationOutcomeAudit.Status.RESPONSE_UNVERIFIED
                    || cognitiveAudit.status == salve.core.conversation.ConversationOutcomeAudit.Status.EVIDENCE_OBSERVED_NOT_VERIFIED);
            if (usable && !storyTurn && !entradaPorVoz && activePhoto == null
                    && LessonVocabulary.requestToCreate(entrada) && !mind().journal().isPaused()
                    && salve.core.identity.IdentityManager.get(context).privateAccess()) {
                LessonVocabulary source = memoria.vocabulary();
                String proposal = source == null ? null : source.newProposal(respuesta);
                if (proposal != null && creatorSide() && !closed
                        && salve.core.identity.IdentityManager.get(context).privateAccess()) {
                    memoria.guardarRecuerdo(proposal, "neutro", 5,
                            Arrays.asList(LessonVocabulary.PROPOSAL, "sintesis_agente", source.sourceTag()));
                    boolean stored = memoria.confirmarPersistenciaPendiente();
                    if (stored) mind().indexNewMemoriesAsync();
                    salve.core.trace.ExecutionTrace.note("VOCABULARIO", stored
                            ? "Propuesta local de Salve, sin autoridad de declaración del usuario."
                            : "Escritura de propuesta sin confirmar.");
                }
            }
            skillCoordinator.responseFinished(usable, salve.core.mind.AttentionSchema.topic(entrada));
            mind().lessons().delivered(usable && !creativeOk && !storyTurn);
            boolean checkable = salve.core.reasoning.MathGrounding.requested(entrada) != null;
            boolean verifiedRepair = usable && repair != null && checkable
                    && salve.core.conversation.TurnChecks.problem(entrada, respuesta, currentParticipant()) == null
                    && !salve.core.conversation.ReplyReviewer.review(
                    respuesta, entrada, recientes, lastReading, !storyTurn,
                    salve.core.conversation.TurnChecks.join(
                            salve.core.conversation.MemoryRecall.problem(respuesta, recallTurn, memoryOpen, memoryFound),
                            salve.core.reasoning.MathGrounding.problem(entrada, respuesta))).needsRewrite();
            if (revision != null && !closed && isVoiceContextCurrent() && !mind().journal().isPaused()
                    && salve.core.identity.IdentityManager.get(context).privateAccess())
                revision.finish(checkable ? Boolean.valueOf(verifiedRepair) : null);
            if (verifiedRepair) {
                registrarAccion(SelfActionLog.Kind.SELF_CORRECT, salve.core.mind.AttentionSchema.topic(entrada), repair);
                if (lesson != null && !lesson.isEmpty())
                    mind().lessons().learn("yo", lastReading == null ? "" : lastReading.task, null, lesson);
            }
        } finally { spokenWhileWriting.remove(); }
        if (!choiceRequest && !terminalLogic && !currentTextTask && inference.isSuccess() && !entradaPorVoz && !storyTurn && !creativeOk) mesaInvestigacion.buscarPorSuCuentaSiNoLoSabe(entrada, respuesta);
    }


    // ───────────── Dibujo por epiciclos y cuerpo astral ─────────────





    // ───────────── laboratorio de habilidades: coordinación fuera del motor ─────────────
    final salve.core.conversation.ConversationSkillCoordinator skillCoordinator =
            new salve.core.conversation.ConversationSkillCoordinator(
                    () -> mind().skills(), decision -> {
                salve.core.mind.SelfActionLog.Kind kind = "adoptado".equals(decision.verdict)
                        ? salve.core.mind.SelfActionLog.Kind.ADOPT
                        : "revertido".equals(decision.verdict)
                        ? salve.core.mind.SelfActionLog.Kind.REVERT
                        : salve.core.mind.SelfActionLog.Kind.EXPERIMENT;
                registrarAccion(kind, decision.skill + " · " + decision.step, decision.why);
            });

    private SkillLab.Forecast revisionForecast(String issue) {
        if (mind().journal().isPaused() || !salve.core.identity.IdentityManager.get(context).privateAccess()) return null;
        return mind().skills().forecast(SkillLab.REPAIR, issue);
    }

    private void observarExperiencia(String entrada, salve.core.identity.SessionIdentity.MemoryAuthor author) {
        salve.core.mind.SkillLab.Feedback verified=skillCoordinator.beginTurn(entrada, author);
        // Only explicit feedback on a truly pending skill experiment updates
        // verified learning; merely delivering a model response never does.
        if (author == salve.core.identity.SessionIdentity.MemoryAuthor.VERIFIED_OWNER
                && verified!=salve.core.mind.SkillLab.Feedback.NONE) {
            salve.core.synergy.SynergyRuntime.get(context).record(
                    verified==salve.core.mind.SkillLab.Feedback.PRAISE
                    ? salve.core.synergy.SynergyCore.Event.VERIFIED
                    : salve.core.synergy.SynergyCore.Event.REJECTED);
        }
    }

    private String estrategiaRespuesta() {
        return skillCoordinator.responseStrategy(lastReading);
    }

    private String misHabilidades(String entrada) {
        return skillCoordinator.describeSkills(entrada);
    }

    /** Hilo de la conversación: tarea en curso y opciones que ofreció en su última pregunta. */
    private final salve.core.conversation.DialogueFocus.State dialogueFocus = new salve.core.conversation.DialogueFocus.State();

    /**
     * Qué significa lo que acaba de decir Bryan respecto a lo que se estaba haciendo: «dale, hazlo»
     * acepta su propuesta; «el orden de las palabras» elige una de sus opciones. Se lo dice al modelo
     * y su atención pasa a la tarea, para que no vuelva a preguntar ni se vaya a un relato.
     */
    private String entenderHilo(String entrada) {
        try {
            long now = System.currentTimeMillis();
            java.util.List<String> last = recentAssistantReplies(1);
            salve.core.conversation.DialogueFocus.observeUser(dialogueFocus, entrada, now);
            salve.core.conversation.DialogueFocus.Reading reading = salve.core.conversation.DialogueFocus.read(
                    dialogueFocus, entrada, last.isEmpty() ? null : last.get(0), now);
            lastReading = reading;
            if (!creatorSide()) return reading.prompt();
            boolean correction = SkillLab.feedback(entrada) == SkillLab.Feedback.CORRECTION
                    && salve.core.mind.LessonBook.isCorrection(entrada);
            // Si Bryan la corrige, aprende: qué hizo y qué esperaba él.
            String learned = "";
            if (!last.isEmpty() && correction) {
                String did = last.get(0).split("(?<=[.!?…])\\s+")[0];
                salve.core.mind.LessonBook.Lesson l = mind().lessons().learn("bryan",
                        reading.task.isEmpty() ? lastUserMessageBefore(entrada) : reading.task, did,
                        "Bryan me corrigió: «" + entrada.trim() + "»");
                if (l != null) {
                    registrarAccion(salve.core.mind.SelfActionLog.Kind.LEARN_LESSON, "corrección de Bryan",
                            "registré una corrección explícita del turno anterior");
                    learned = " | ME_CORRIGE: Bryan te está corrigiendo; reconócelo en una frase sin disculparte en exceso y haz ahora lo que pedía.";
                }
            }
            if (!reading.task.isEmpty())
                salve.core.mind.AttentionSchema.get().attend(reading.kind == salve.core.conversation.DialogueFocus.Kind.CHOOSE
                                ? reading.task + ": " + reading.choice : reading.task,
                        salve.core.mind.AttentionSchema.Source.CONVERSATION, now);
            return reading.prompt() + learned + mind().lessons().render(entrada + " " + reading.task, 2);
        } catch (RuntimeException ignored) { return ""; }
    }

    /** Lo último que leyó del hilo (para la autocrítica del borrador). */
    private volatile salve.core.conversation.DialogueFocus.Reading lastReading;

    private String lastUserMessageBefore(String current) {
        java.util.List<salve.core.conversation.ChatMessage> history = conversationSession.snapshot();
        boolean skipped = false;
        for (int i = history.size() - 1; i >= 0; i--) {
            salve.core.conversation.ChatMessage m = history.get(i);
            if (m.getRole() != salve.core.conversation.ChatMessage.Role.USER) continue;
            if (!skipped && m.getContent() != null && m.getContent().trim().equals(current.trim())) { skipped = true; continue; }
            return m.getContent();
        }
        return "";
    }


    /** Detecta una petición de dibujo; si procede, empieza a trazar y devuelve contexto para la respuesta. */
    final ThreadLocal<String> literalDrawingReply = new ThreadLocal<>();
    final ThreadLocal<salve.sketch.SketchExecutionNote.Report> literalDrawingNarration = new ThreadLocal<>();
    private final ThreadLocal<String> activeDrawingNarration = new ThreadLocal<>();
    final ThreadLocal<Boolean> literalDrawingTurn = new ThreadLocal<>();




    /** Contexto del último trazado de foto (geometría y lo aprendido) para la respuesta del modelo. */
    volatile String photoSketchContext = "";


    volatile long lastDrawnAt, lastSketchAskedAt;
    /** Línea fija para el chat con lo que hizo de verdad al buscar (no la redacta el modelo). */
    volatile String turnSketchStatus;
    /** De qué dibujo habla {@link #turnSketchStatus}: si la respuesta enseña otro, no se mezclan. */
    volatile String turnSketchSubject;

    volatile String referenceNote = "", composeNote = "", referenceFailure = "no encontraste imágenes";





















     void registrarAccion(salve.core.mind.SelfActionLog.Kind kind, String what, String how) {
        salve.core.trace.ExecutionTrace.note("ACCIÓN " + kind, what + "\n" + how);
        try {
            SelfActionLog.Origin origin;
            switch (kind) {
                case ADOPT: origin = SelfActionLog.Origin.CHOICE; break;
                case REVERT: origin = SelfActionLog.Origin.ABANDONED; break;
                case TRY_REWRITE: case SELF_CORRECT: case LEARN_LESSON: case UPDATED: case EXPERIMENT:
                    origin = SelfActionLog.Origin.SYSTEM; break;
                case DRAW: case STORY: case READ: case SEE_SCENE: case LEARN_PHOTO: case LEARN_HAND:
                case COMPOSE: case BODY: case WEB_REFERENCE: case SEARCH:
                    origin = SelfActionLog.Origin.REQUEST; break;
                default: origin = SelfActionLog.Origin.UNKNOWN;
            }
            mind().actions().record(kind, what, how, origin);
        }
        catch (RuntimeException ignored) { /* el registro nunca bloquea la acción */ }
    }



    private boolean procesarProtocolosEspeciales(String input, String original) {
        if (input.equals("mira esto") || input.startsWith("aprende esta imagen como ")) {
            anclarRealidadVisual(original);
            return true;
        }
        if (input.equals("abrir galeria") || input.equals("abrir galería")) {
            hablar("Desplegando mi interfaz de memoria semántica visual.");
            context.startActivity(new Intent(context, GaleriaVisualActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        }
        if (input.equals("que ves") || input.equals("qué ves") || input.equals("reconoce esto")) {
            mesaFotos.reconocerEntornoVisual();
            return true;
        }
        return false;
    }




    final java.util.concurrent.atomic.AtomicBoolean cloudRestoreRunning = new java.util.concurrent.atomic.AtomicBoolean();
    final ExecutorService cloudExecutor = Executors.newSingleThreadExecutor();


     boolean hayInternet() {
        try {
            android.net.ConnectivityManager cm = context.getSystemService(android.net.ConnectivityManager.class);
            android.net.NetworkCapabilities caps = cm == null ? null : cm.getNetworkCapabilities(cm.getActiveNetwork());
            return caps != null && caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        } catch (RuntimeException unknown) { return true; }
    }





    static final String EAR_MODE_KEY = "modo_oidos";
    /** Cómo sonó la última frase de Bryan (modo oídos); se usa en la siguiente respuesta y se olvida. */
    volatile String pendingTone;

    /**
     * Activado salvo que Bryan lo apague («desactiva el modo oídos»): en cuanto el modelo cargado puede
     * oír (Gemma 4 sin censura con su mmproj), la conversación por voz usa sus oídos sola.
     */
    public boolean earModeEnabled() {
        return context.getSharedPreferences("salve_prefs", Context.MODE_PRIVATE).getBoolean(EAR_MODE_KEY, true);
    }

    /** Activado y con un modelo que oye: la conversación por voz usa sus oídos en vez del dictado. */
    public boolean earModeUsable() { return earModeEnabled() && llm != null && llm.supportsAudio(); }

    public boolean bf16EarRequired() { return earModeEnabled() && llm!=null && llm.requiresBf16Audio(); }
    public String earProjectorStatus() { return llm==null?"Oídos no disponibles.":llm.audioProjectorStatus(); }
    public salve.core.voice.DirectAudioReadiness.Request earRequest() { return llm.directAudioRequest(); }
    public ModelResult prepareEarRequest(salve.core.voice.DirectAudioReadiness.Request request,java.util.function.BooleanSupplier stopped) {
        return llm.prepareDirectAudio(request,stopped);
    }
    public boolean earRequestReady(salve.core.voice.DirectAudioReadiness.Request request) {
        return earModeEnabled() && llm.directAudioCaptureAllowed(request);
    }
    public salve.core.voice.EarMode.Heard hearPrepared(byte[] wav,salve.core.voice.DirectAudioReadiness.Request request,java.util.function.BooleanSupplier stopped) {
        return llm.hearPrepared(wav,request,stopped);
    }
    /** El modelo oye la frase (llamar fuera del hilo principal). Guarda el tono para la respuesta. */
    public salve.core.voice.EarMode.Heard oirFrase(byte[] wav, java.util.function.BooleanSupplier cancelled) {
        return llm.hear(wav, cancelled);
    }
    /** Only the current, still-owned UI turn may transfer perceived tone to the reasoner. */
    public void acceptEarTone(salve.core.voice.EarMode.Heard heard) {
        pendingTone=heard==null || !heard.dispatchable() || heard.tone==null || heard.tone.isEmpty()?null:heard.tone;
    }



    private static boolean pideFotoEnLaNube(String input) {
        String t = FastText.collapseSpaces(REGEX_3.matcher(FastText.stripMarks(java.text.Normalizer.normalize(input == null ? "" : input.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD))).replaceAll(" ")).trim();
        return REGEX_4.matcher(t).matches()
                && REGEX_5.matcher(t).matches();
    }

    /**
     * Cuento, poema o escena en texto libre (rol NARRADOR: sin gramática JSON, 1024 tokens),
     * escrito por flujo: aparece palabra a palabra y se lee frase a frase mientras se escribe.
     * Un texto largo primero se piensa (plan interno) y después se escribe por partes: mientras
     * la voz lee una parte, el modelo ya escribe la siguiente.
     */
    private void responderHistoria(String entrada, boolean voz,
                                    salve.core.conversation.StoryMode.State story) {
        lastDisplayedModelOrigin = null;
        conversationSession.addUser(entrada, false);
        if (closed || !isVoiceContextCurrent()) return;
        if (llm != null && llm.isLocalOnly() && DeviceModelMemory.severeHeat(context)) {
            deliverResponse("El móvil está demasiado caliente. La historia sigue guardada; retomamos cuando se enfríe.",
                    AvatarMotionProtocol.parse(""), true, true, false);
            return;
        }
        salve.core.trace.ExecutionTrace.note("CONTEXTO", "FICCIÓN · sin herramientas reales ni aprendizaje de hechos.");
        estado("Imaginando la historia…");
        salve.core.trace.ExecutionTrace.beginConversationMetrics(context);
        LiveWriting live = new LiveWriting(1, entrada,
                salve.core.conversation.CreativeRequest.requestedIllustrations(entrada), entrada);
        live.englishRequested = salve.core.conversation.LanguageGuard.requestsEnglish(entrada);
        ModelResult result = generarTextoCreativo(entrada, story, 1, live);
        if (closed || !isVoiceContextCurrent()) { live.abandon(); return; }
        if (!creativeUsable(result)) {
            live.abandon();
            deliverResponse("No pude completar esta escena. La historia anterior sigue guardada.",
                    AvatarMotionProtocol.parse(""), true, true, false);
            return;
        }
        String text = salve.core.conversation.CreativeRequest.cutTranscriptLeak(
                salve.core.conversation.CreativeRequest.stripPreamble(result.getText()), live.listener);
        text = salve.core.conversation.StoryMode.stripEcho(
                salve.core.conversation.StoryMode.stripEcho(text, entrada), entrada);
        if (text == null || text.trim().isEmpty()) {
            live.abandon();
            deliverResponse("No pude completar esta escena. La historia anterior sigue guardada.",
                    AvatarMotionProtocol.parse(""), true, true, false);
            return;
        }
        text = ResponseLimiter.limit(text, salve.core.conversation.CreativeRequest.MAX_CHARS);
        salve.core.conversation.StoryMode.addBeat(story, text);
        saveStory(story);
        try {
            text = salve.sketch.StoryIllustrator.annotate(text, salve.sketch.Sketches.library(context), false,
                    salve.core.conversation.CreativeRequest.requestedIllustrations(entrada), entrada);
        } catch (RuntimeException invalidIllustration) {
            Log.w(TAG, "No se pudo ilustrar el relato", invalidIllustration);
        }
        if (!voz) lastDisplayedModelOrigin = result.responseOrigin();
        if (live.finishSpeech()) spokenWhileWriting.set(true);
        try { deliverResponse(text, AvatarMotionProtocol.parse(""), true, true, false); }
        finally { spokenWhileWriting.remove(); }
    }

    ModelResult generarTextoCreativo(String entrada, salve.core.conversation.StoryMode.State story,
                                             int parts, LiveWriting live) {
        String self = story == null ? "" : "Eres Salve; estás narrando ficción, no un acontecimiento real.";
        if (story == null) try { self = mind().selfModelForPrompt(entrada, 1100, currentParticipant()); } catch (RuntimeException ignored) { }
        String listener = live == null ? null : live.listener;
        String storyBlock = story == null ? null : salve.core.conversation.StoryMode.promptBlock(story, entrada);
        java.util.List<salve.core.conversation.ChatMessage> history = conversationSession.snapshot();
        if (parts <= 1) {
            ModelResult result = generarCreativo(salve.core.conversation.CreativeRequest.prompt(entrada, self, storyBlock, history, listener), live);
            if (result.isSuccess() && salve.core.conversation.LanguageGuard.isMostlyEnglish(result.getText())
                    && !salve.core.conversation.LanguageGuard.requestsEnglish(entrada)
                    && !salve.core.conversation.LanguageGuard.isMostlyEnglish(entrada)) {
                if (live != null) live.restart();
                ModelResult spanish = generarCreativo(salve.core.conversation.CreativeRequest.prompt(
                        entrada + " (escríbelo SOLO en español)", self, storyBlock, history, listener), live);
                if (spanish.isSuccess() && !salve.core.conversation.LanguageGuard.isMostlyEnglish(spanish.getText())) return spanish;
            }
            return result;
        }
        // Piensa antes de escribir: un plan propio y privado da unidad a las partes.
        if (live != null) live.status("✦ Imaginando la historia antes de escribirla…");
        ModelResult plan = generarCreativo(salve.core.conversation.CreativeRequest.planPrompt(entrada, self, listener, parts), null);
        String planText = plan.isSuccess() ? salve.core.conversation.CreativeRequest.cleanPlan(plan.getText()) : "";
        StringBuilder written = new StringBuilder();
        ModelResult last = plan;
        long latency = plan.isSuccess() ? plan.getLatencyMillis() : 0L;
        for (int part = 1; part <= parts; part++) {
            if (closed || Thread.currentThread().isInterrupted()) break;
            if (live != null && part > 1) live.nextPart();
            ModelResult piece = generarCreativo(salve.core.conversation.CreativeRequest.partPrompt(
                    entrada, self, listener, planText, written.toString(), part, parts), live);
            last = piece;
            if (!piece.isSuccess()) break;
            latency += piece.getLatencyMillis();
            String text = salve.core.conversation.CreativeRequest.cutTranscriptLeak(
                    salve.core.conversation.CreativeRequest.stripPreamble(piece.getText()), listener);
            if (text.trim().isEmpty()) break;
            if (written.length() > 0) written.append("\n\n");
            written.append(text.trim());
        }
        if (written.length() == 0) return last;
        ModelResult whole = ModelResult.success(written.toString(), latency);
        return last.getProvider() == null ? whole : whole.withProvider(last.getProvider());
    }

    private ModelResult generarCreativo(String prompt, LiveWriting live) {
        int before = live == null ? 0 : live.draft.received();
        ModelResult result = ConversationModelRouter.generate(false, llm != null && llm.usesOwnedInference(), false,
                gemini.isAvailable() ? () -> generarRespuestaGemini(prompt) : null,
                () -> {
                    if (llm == null) return ModelResult.failure(ModelResult.Status.UNAVAILABLE, "Sin modelo local", 0L);
                    return rememberProvider(llm.generateResult(prompt, SalveLLM.Role.NARRADOR, live));
                });
        // Un motor sin flujo (Gemini, GGUF) entrega el texto de una vez: también se lee por frases.
        if (live != null && result.isSuccess() && live.draft.received() == before) live.accept(result.getText());
        return result;
    }

    /**
     * Escritura en vivo de un turno creativo. Recibe los fragmentos del modelo (en su hilo),
     * publica el borrador limpio como mucho cada 150 ms y encola en la voz cada frase completa.
     * Los datos del turno (generación de voz, avatar) se capturan aquí: son de este hilo.
     */
    private final class LiveWriting implements java.util.function.Consumer<String> {
        final String listener;
        final salve.core.conversation.LiveDraft draft;
        private final Long generation;
        private final long avatarTurnId;
        private final boolean voiceAllowed;
        private volatile boolean muted, abandoned, spoke, englishRequested;
        private long lastUi;

        private final int illustrationLimit;
        private final String illustrationRequest;
        LiveWriting(int parts, String storyInput, int illustrationLimit, String illustrationRequest) {
            this.illustrationLimit = illustrationLimit;
            this.illustrationRequest = illustrationRequest;
            String name = null;
            if (creatorSide()) {
                try { name = mind().interlocutor().name; } catch (RuntimeException ignored) { }
            }
            listener = name == null || name.trim().isEmpty() ? null : name.trim().split("\\s+")[0];
            final String echoOf = storyInput;
            final String who = listener;
            draft = new salve.core.conversation.LiveDraft(raw -> {
                String clean = salve.core.conversation.CreativeRequest.cutTranscriptLeak(
                        salve.core.conversation.CreativeRequest.stripPreamble(raw), who);
                return echoOf == null ? clean : salve.core.conversation.StoryMode.stripEcho(
                        salve.core.conversation.StoryMode.stripEcho(clean, echoOf), echoOf);
            }, salve.core.conversation.CreativeRequest.maxCharsFor(parts),
                      salve.core.voice.SpeechMarkdownProjection.streaming(illustrationRequest));
            generation = voiceTurn.get();
            avatarTurnId = currentAvatarTurn();
            voiceAllowed = generation != null && liveVoiceTurn.get() == null && liveVoiceBatch.get() == null
                    && !Boolean.TRUE.equals(silentVoiceReplies.get()) && mayReadChatReply();
        }

        @Override public void accept(String chunk) {
            if (abandoned) return;
            draft.append(chunk);
            publish(false);
            if (!voiceAllowed || muted) return;
            String visible = draft.visible();
            // Si se le cruzó el inglés, no se lee: el turno lo rehará en español.
            if (!englishRequested && visible.length() >= salve.core.conversation.LiveDraft.HOLD_CHARS
                    && salve.core.conversation.LanguageGuard.isMostlyEnglish(visible)) { muted = true; return; }
            String sentence = draft.nextSpeech(false);
            if (sentence != null && hablarFragmento(sentence, generation, avatarTurnId)) spoke = true;
        }

        void status(String text) {
            DraftListener l = draftListener;
            if (l != null && !abandoned) l.onBorrador(text);
            if (!abandoned && text != null) salve.core.web.SearchLive.draft(text);
        }

        void nextPart() { draft.nextPart(); }

        /** Vuelve a empezar (p. ej. rehacer en español): calla lo que sonaba y borra el borrador. */
        void restart() {
            if (spoke) stopVoicePlayback();
            spoke = false; muted = false;
            draft.nextPart();
            status("✦ Reescribiéndolo en español…");
        }

        /** El texto no sirvió: se quita el borrador y la voz queda libre para la respuesta normal. */
        void abandon() {
            abandoned = true;
            if (spoke) stopVoicePlayback();
            spoke = false;
            status(null);
        }

        /** Encola lo que falta por leer. true si la respuesta ya suena por flujo. */
        boolean finishSpeech() {
            if (!spoke || muted || abandoned) return false;
            for (String rest : draft.drainSpeech()) hablarFragmento(rest, generation, avatarTurnId);
            return true;
        }

        private void publish(boolean force) {
            long now = android.os.SystemClock.uptimeMillis();
            if (!force && now - lastUi < 150) return;
            lastUi = now;
            DraftListener l = draftListener;
            String visible = draft.visible();
            if (l != null && !visible.isEmpty()) {
                salve.sketch.SketchLibrary library = salve.sketch.Sketches.loaded();
                String illustrated = salve.sketch.StoryIllustrator.annotate(visible, library, true, illustrationLimit, illustrationRequest);
                l.onBorrador(illustrated);
            }
            if (!visible.isEmpty()) salve.core.web.SearchLive.draft(visible);
        }
    }

    /** Lee una frase de un texto que aún se está escribiendo (cola, sin cortar la anterior). */
    private synchronized boolean hablarFragmento(String text, Long generation, long turn) {
        if (closed || text == null || text.trim().isEmpty() || generation == null || listening || tts == null || !ttsReady) return false;
        if (!mayReadChatReply() || liveVoiceChannel.isActive() || !voiceTurnGate.maySpeak(generation)) return false;
        String id = "salve_stream_" + (++utteranceSequence);
        streamUtterances.put(id, turn);
        salve.core.voice.VoicePlaybackJournal.begin(context, id, "fragmento de flujo", text.length());
        routeSpeech();
        int result;
        try { result = tts.speak(text, TextToSpeech.QUEUE_ADD, null, id); }
        catch (RuntimeException unavailable) { result = TextToSpeech.ERROR; }
        if (result == TextToSpeech.ERROR) {
            salve.core.voice.VoicePlaybackJournal.event(id, "ENQUEUE_FAILED", result);
            salve.core.voice.VoicePlaybackJournal.finish(id, "ERROR");
            streamUtterances.remove(id);
            return false;
        }
        salve.core.voice.VoicePlaybackJournal.event(id, "ENQUEUE_ACCEPTED", result);
        return true;
    }

    static boolean creativeUsable(ModelResult result) {
        if (result == null || !result.isSuccess() || result.getText() == null) return false;
        String text = salve.core.conversation.CreativeRequest.stripPreamble(result.getText());
        return text.length() >= 60 && !salve.core.conversation.CreativeRequest.promisedWithoutDelivering(text);
    }

    private java.util.List<String> recentAssistantReplies(int max) {
        java.util.List<String> out = new java.util.ArrayList<>();
        java.util.List<salve.core.conversation.ChatMessage> history = conversationSession.snapshot();
        for (int i = history.size() - 1; i >= 0 && out.size() < max; i--)
            if (history.get(i).getRole() == salve.core.conversation.ChatMessage.Role.ASSISTANT) out.add(history.get(i).getContent());
        return out;
    }

    private boolean esBucleRepetitivo(String texto) {
        if (texto == null || texto.length() < 100) return false;
        String[] palabras = REGEX_6.matcher(texto.toLowerCase()).replaceAll(" ").split("\\s+");
        if (palabras.length > 30) {
            Set<String> unicas = new HashSet<>(Arrays.asList(palabras));
            if (unicas.size() < palabras.length * 0.35) return true;
        }
        return false;
    }






    public boolean setReviewerModel(String name) {
        String value = name == null ? "" : name.trim();
        if (!value.isEmpty()) value = GeminiProtocol.modelName(value);
        return context.getSharedPreferences("salve_code_team", Context.MODE_PRIVATE).edit().putString("reviewer_model", value).commit();
    }

    /** Same contract for cloud/local text, voice and explicit photos. Specialized research keeps its protocol. */
     CognitiveTurn.Outcome runCognitiveTurn(String input, String contextInfo, String action,
            boolean voice, ConversationMemoryGrounding.Result evidence, boolean photoAnalysis) {
        return runCognitiveTurn(input, contextInfo, action, voice, evidence, photoAnalysis, null, null);
    }

    /** Keep the same interpreted objective when reviewing or retrying the response. */
    private CognitiveTurn.Outcome runCognitiveTurn(String input, String contextInfo, String action,
            boolean voice, ConversationMemoryGrounding.Result evidence, boolean photoAnalysis,
            TurnObjective objective) {
        return runCognitiveTurn(input, contextInfo, action, voice, evidence, photoAnalysis,
                null, null, objective);
    }

    /**
     * Igual que un turno normal, pero el examen puede darle su propio historial y cambiar las
     * herramientas por otras simuladas (sin red, sin dibujar, sin tocar recuerdos).
     */
    CognitiveTurn.Outcome runCognitiveTurn(String input, String contextInfo, String action,
            boolean voice, ConversationMemoryGrounding.Result evidence, boolean photoAnalysis,
            List<salve.core.conversation.ChatMessage> historyOverride,
            java.util.function.UnaryOperator<Map<String, CognitiveTurn.Tool>> toolOverride) {
        return runCognitiveTurn(input, contextInfo, action, voice, evidence, photoAnalysis,
                historyOverride, toolOverride, null);
    }

    private CognitiveTurn.Outcome runCognitiveTurn(String input, String contextInfo, String action,
            boolean voice, ConversationMemoryGrounding.Result evidence, boolean photoAnalysis,
            List<salve.core.conversation.ChatMessage> historyOverride,
            java.util.function.UnaryOperator<Map<String, CognitiveTurn.Tool>> toolOverride,
            TurnObjective objective) {
        return runCognitiveTurn(input,contextInfo,action,voice,evidence,photoAnalysis,historyOverride,toolOverride,objective,null,null);
    }
    private CognitiveTurn.Outcome runCognitiveTurn(String input,String contextInfo,String action,
            boolean voice,ConversationMemoryGrounding.Result evidence,boolean photoAnalysis,
            List<salve.core.conversation.ChatMessage> historyOverride,
            java.util.function.UnaryOperator<Map<String,CognitiveTurn.Tool>> toolOverride,TurnObjective objective,
            String archivedSource,java.util.function.BooleanSupplier sourceCurrent) {
        List<salve.core.conversation.ChatMessage> evidenceHistory = historyOverride != null
                ? historyOverride : conversationSession.snapshot();
        salve.core.cognition.ConversationEvidenceIntent.Scope evidenceScope =
                salve.core.cognition.ConversationEvidenceIntent.classify(input, evidenceHistory);
        // Reuse the existing ranking and allowlist. Match the catalog to the
        // actual local model turn budget instead of hiding relevant later tools.
        int catalogPromptBudget = llm == null ? 10500 : llm.getConversationPromptBudgetChars();
        if (turnPromptBudget > 0 && input != null && input.equals(turnPromptBudgetInput))
            catalogPromptBudget = Math.min(catalogPromptBudget, turnPromptBudget);
        if (activePhoto != null && mesaFotos.canAnalyzePhoto(activePhoto))
            catalogPromptBudget = Math.min(catalogPromptBudget, 6000);
        Map<String, CognitiveTurn.Tool> offered = cognitiveTools(input, photoAnalysis, evidenceHistory,
                !photoAnalysis && toolOverride == null && historyOverride == null);
        if (!voice && !photoAnalysis && activePhoto == null && toolOverride == null && historyOverride == null
                && (contextInfo == null || !contextInfo.contains("MODO_HISTORIA (activo)"))
                && salve.core.cognition.CuriosityFollowThrough.offered(input, evidenceHistory, System.currentTimeMillis()))
            offered.remove("web.search"); // even after a semantic retry: no generic search of the invitation.
        // A new capability is optional, only on the current verified typed conversational turn.
        // The assistant chooses a public question; a previous suggestion is context, not authority.
        if (!voice && !photoAnalysis && activePhoto == null && toolOverride == null && historyOverride == null
                && reportOwnerAuthorized() && !Boolean.TRUE.equals(curiosityChoiceUsed.get())
                && (contextInfo == null || !contextInfo.contains("MODO_HISTORIA (activo)"))
                && salve.core.cognition.CuriosityFollowThrough.offered(input, evidenceHistory, System.currentTimeMillis())) {

            offered.put(salve.core.cognition.CuriosityFollowThrough.TOOL,
                    new CognitiveTurn.Tool(salve.core.cognition.CuriosityFollowThrough.DESCRIPTION, args -> {
                salve.core.cognition.CognitiveReply.fields(args, "question");
                if (!reportOwnerAuthorized() || closed || !isVoiceContextCurrent()
                        || Boolean.TRUE.equals(curiosityChoiceUsed.get()))
                    return new CognitiveTurn.Receipt("ELECCION_NO_EJECUTADA: turno terminado, duplicado o sin autorizacion.");
                curiosityChoiceUsed.set(true); // also across the controller's semantic review/retry
                return mesaInvestigacion.herramientaCuriosidadElegida(
                        salve.core.cognition.CognitiveReply.string(args, "question"));
            }));
        }
        Map<String, CognitiveTurn.Tool> ranked = objective == null
                ? CognitivePrompt.prioritize(offered, input)
                : objective.rankAuthorized(offered);
        ranked = salve.core.cognition.CuriosityFollowThrough.prioritize(ranked);
        Map<String, CognitiveTurn.Tool> catalog = CognitivePrompt.limitTools(ranked, catalogPromptBudget);
        Map<String, CognitiveTurn.Tool> candidateTools = toolOverride == null ? catalog : toolOverride.apply(catalog);
        // Same requirement for microphone, car voice and typed messages. If the
        // model only promises an explicitly requested existing tool, repair or
        // report failure; never synthesize a success from model prose.
        String requiredAction = photoAnalysis || toolOverride != null ? null
                : salve.core.cognition.ActionToolExpectation.requiredTool(input, candidateTools);
        final boolean literalExercise = requiredAction == null && !photoAnalysis && activePhoto == null
                && historyOverride == null && toolOverride == null && TurnFocus.currentTextExercise(input)
                && (contextInfo == null || !contextInfo.contains("MODO_HISTORIA (activo)"));
        final boolean literalSensoryExercise = !voice && requiredAction == null && !literalExercise && evidence == null && action == null
                && !photoAnalysis && activePhoto == null && historyOverride == null && toolOverride == null
                && (contextInfo == null || !contextInfo.contains("MODO_HISTORIA (activo)"))
                && salve.core.cognition.SensoryEvidenceFocus.independentExercise(input);
        // A narrowly recognized ordinary check-in has no action or archival request.
        final boolean socialTurn = !photoAnalysis && toolOverride == null && historyOverride == null && activePhoto == null
                && requiredAction == null && evidence == null && action == null
                && (contextInfo == null || !contextInfo.contains("MODO_HISTORIA (activo)"))
                && salve.core.conversation.SocialConversationScope.social(input);
        // Reading the supplied text or a plain check-in requires no web, memory or device action.
        final Map<String, CognitiveTurn.Tool> tools = literalExercise || literalSensoryExercise || socialTurn
                || (archivedSource!=null && requiredAction==null)
                ? java.util.Collections.emptyMap() : candidateTools;
        final List<salve.core.conversation.ChatMessage> turnHistory;
        if (historyOverride != null || photoAnalysis || toolOverride != null || activePhoto != null)
            turnHistory = historyOverride;
        else if (literalSensoryExercise || (objective != null && evidence == null && TurnFocus.independent(input)))
            turnHistory = java.util.Collections.emptyList();
        else turnHistory = TurnFocus.historyForPrompt(input, evidenceHistory);
        // Sin la herramienta (Bryan aún no verificado) no se le puede decir «usa memory.lookup»: acababa
        // diciendo «no puedo acceder a mis recuerdos de forma automática».
        String memory = socialTurn && evidence == null ? "" : evidence == null ? (tools.containsKey("memory.lookup")
                ? "No consultada aún; si te pregunta por algo de antes, usa memory.lookup: tus recuerdos los buscas tú."
                : "Cerrada: recuerdos privados del creador no disponibles sin autorización de la sesión.")
                : evidence.getStatus().name() + "\n" + evidence.getDataContext();
        // Su cuerpo y lo que ha hecho entran completos sólo cuando el tema va de ella; si no, una línea.
        boolean aboutHerself = salve.avatar.AstralBodySense.relevant(input);
        // Lo propio de este turno (lo que entendió, lo que hizo, sus actualizaciones, lecciones) va
        // PRIMERO: el bloque se recorta por el final si no cabe, y antes se perdía justo esto.
        String focus = !literalSensoryExercise && historyOverride == null && !photoAnalysis && toolOverride == null ? TurnFocus.guide(input, evidenceHistory) : "";
        String details = literalSensoryExercise ? "" : socialTurn ? salve.core.conversation.SocialConversationScope.guide(input)
                + "\n" + VoiceResponsePolicy.promptInstruction(voice, salve.core.driving.DrivingModeManager.get(context).isActive())
                + (voice ? "\n" + voiceProfile.styleInstruction() : "") : focus + contextInfo
                + (salve.core.synergy.SynergyRequests.isStatus(input) && llm != null && llm.getConversationPromptBudgetChars() >= 6000
                    ? "\n" + salve.core.synergy.SynergyRuntime.get(context).summary() : "")
                + "\n" + VoiceResponsePolicy.promptInstruction(voice,
                        salve.core.driving.DrivingModeManager.get(context).isActive())
                + "\n" + deviceClock.promptContext()
                + "\n" + salve.avatar.AstralBodySense.promptContext(salve.avatar.AstralBody.get().snapshot(),
                        salve.avatar.AstralBody.get().drawingNow(), android.os.SystemClock.uptimeMillis(), aboutHerself)
                + (aboutHerself && !salve.core.mind.Interlocutor.asksAboutSelf(input)
                        && salve.core.identity.IdentityManager.get(context).privateAccess()
                        ? "\n" + mind().actions().render(5, 1400) : "")
                + "\n" + conversationSession.relevantLocationContext(input)
                + "\n" + (action == null ? (socialTurn ? "" : researchConversation.context()) : action)
                + (voice ? "\n" + voiceProfile.styleInstruction() : "")
                + "\n" + salve.core.finance.FinanceConversationPolicy.contextFor(input)
                + (salve.core.cognition.RuntimeDiagnosticScope.requested(input) && asksHowSheIs(input) ? "\n" + mesaMente.estadoReal() : "")
                + "\n" + (activePhoto == null ? "" : activePhoto.promptContext(mesaFotos.canAnalyzePhoto(activePhoto))
                        + "\n" + mesaFotos.sceneContext(activePhoto));
        // Medición por inferencia (va al registro de ejecución): cuánto lee el motor, cuánto saca
        // de su caché y cuánto tarda. Sirve para saber con datos dónde se va el tiempo en el móvil.
        final long turnStarted = System.nanoTime();
        final long[] modelNanos = {0L};
        final int[] inferences = {0};
        final salve.core.autonomy.ParallelScheduleGrounding.Interpretation proposalFrame=
            "SOLVE_CHALLENGE".equals(requiredAction)?salve.core.autonomy.ParallelScheduleGrounding.interpret(input):null;
        if(proposalFrame!=null)salve.core.trace.ExecutionTrace.begin(context,"Propuesta matemática",
            "Propuestas numéricas del modelo y datos contrastados, sin guardar texto libre.");
        final salve.core.identity.TurnDispatchContext participant = currentParticipant();
        CognitiveTurn.Outcome outcome = CognitiveTurn.run((results, repair, remaining) -> {
            int budget = llm == null ? 10500 : llm.getConversationPromptBudgetChars();
            // Solo para el mensaje de Bryan de este turno (no para fotos ni exámenes que reutilizan el turno cognitivo).
            if (turnPromptBudget > 0 && input != null && input.equals(turnPromptBudgetInput)) budget = Math.min(budget, turnPromptBudget);
            // Con foto, la imagen ocupa contexto (Gemma 4: 4.096 tokens con entrada, imagen y salida).
            if (activePhoto != null && mesaFotos.canAnalyzePhoto(activePhoto)) budget = Math.min(budget, 6000);
            String hint = !socialTurn && !literalExercise && !literalSensoryExercise && !photoAnalysis && activePhoto == null && toolOverride == null
                    && historyOverride == null && requiredAction == null && !repair && results.size() == 0
                    ? mind().reasoningHint(llm, input) : "";
            com.google.gson.JsonObject controllerState = salve.core.cognition.RuntimeDiagnosticScope.requested(input)
                    ? mesaMente.cognitiveState() : salve.core.cognition.RuntimeDiagnosticScope.hide(mesaMente.conversationState());
            controllerState.add("TURN_PARTICIPANT", participant.toJson());
            if (socialTurn) controllerState.addProperty(salve.core.cognition.SocialConversationPrompt.FLAG, true);
            if(archivedSource!=null&&(sourceCurrent==null||!sourceCurrent.getAsBoolean()))
                return ModelResult.failure(ModelResult.Status.CANCELLED,"Autorización de la fuente finalizada",0L);
            String prompt = CognitivePrompt.buildWithArchivedSource(literalSensoryExercise ? "" : mesaMente.cognitiveCore(), input, controllerState, literalSensoryExercise ? "" : mind().selfModelForPrompt(input, 1700, participant),
                    memory, hint + details, turnHistory != null ? turnHistory : conversationSession.snapshot(), tools, results, repair, remaining, budget, literalSensoryExercise,
                    literalSensoryExercise && contextInfo != null && contextInfo.startsWith(" | REVISION ("),archivedSource);
            if ((context.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
                    && salve.core.reading.StorySourceEvidence.requested(input)) {
                // Compare exact JSON value in memory; never emit the source or the prompt.
                boolean admitted=archivedSource!=null && prompt.contains("\"ARCHIVED_WORK_SOURCE\":"+new com.google.gson.JsonPrimitive(archivedSource).toString());
                Log.i("SalveRecallRoute", "prompt source="+(archivedSource!=null)+" admitted="+admitted+" budget="+budget);
            }
            if(salve.core.mind.Interlocutor.asksAutobiographicalIdentity(input))
                salve.core.trace.ExecutionTrace.note("ALCANCE DE IDENTIDAD",salve.core.conversation.IdentityReplyGuard.audit(prompt));
            if (literalSensoryExercise && CognitivePrompt.includesIndependentSensoryScope(prompt))
                salve.core.trace.ExecutionTrace.note("ALCANCE DE EVIDENCIA",
                    "Petición independiente de evidencia o enseñanza; copia del contexto anterior omitida en esta inferencia.");
            String engineBefore = GgufLlm.getLastStats();
            long started = System.nanoTime();
            try {
                if(archivedSource!=null&&!sourceCurrent.getAsBoolean())return ModelResult.failure(ModelResult.Status.CANCELLED,"Autorización de la fuente finalizada",0L);
                ModelResult generated=generateWithConversationPhoto(prompt);
                if(proposalFrame!=null){
                    String snapshot=generated!=null&&generated.isSuccess()?
                        salve.core.cognition.MathProposalAudit.auditModelAttempt(proposalFrame,generated.getText()):
                        "No se recibió una propuesta matemática válida del modelo.";
                    salve.core.trace.ExecutionTrace.note("PROPUESTA MODELO INFERENCIA "+(inferences[0]+1),snapshot);
                }
                return generated;
            } finally {
                long took = System.nanoTime() - started;
                modelNanos[0] += took;
                inferences[0]++;
                String engine = GgufLlm.getLastStats();
                salve.core.trace.ExecutionTrace.note("RENDIMIENTO DEL MODELO",
                        salve.core.cognition.TurnTiming.inference(inferences[0], results.size(), repair, took,
                                engine != null && !engine.equals(engineBefore) ? engine : null));
            }
        }, tools, () -> closed || !isVoiceContextCurrent() || (archivedSource!=null&&(sourceCurrent==null||!sourceCurrent.getAsBoolean())), requiredAction);
        // If the model refuses a simple, unambiguous action even after the
        // semantic retry (or rejects malformed mathematics before dispatch),
        // the controller can use EXACTLY the same authorized
        // executor and current-user intent. No duplicate tool implementations,
        // no unreviewed messaging, calls, system settings, or arbitrary targets.
        if (requiredAction != null && tools.containsKey(requiredAction)
                && !outcome.handedOff && !outcome.result.isSuccess()
                && outcome.result.getStatus() != ModelResult.Status.CANCELLED
                && (outcome.receipts().size() == 0
                    || (proposalFrame != null && outcome.rejectedBeforeDispatch("SOLVE_CHALLENGE"))
                    || (salve.core.cognition.SyntheticContradictionCheck.TOOL.equals(requiredAction)
                            && outcome.rejectedBeforeDispatch(requiredAction)))
                && !closed && isVoiceContextCurrent()) {
            com.google.gson.JsonObject fallbackArgs = null;
            boolean recoveredModelExtraction = false;
            String recoveryAudit=null;
            if ("SOLVE_CHALLENGE".equals(requiredAction)) {
                salve.core.autonomy.ParallelScheduleGrounding.Interpretation frame =
                        salve.core.autonomy.ParallelScheduleGrounding.interpret(input);
                if (frame != null) {
                    // A second, focused interpretation rather than another long reasoning prompt.
                    // Independent text grounding checks the model's extracted input, not its math.
                    ModelResult extracted = llm == null ? null : llm.generateLocalResult(
                            salve.core.autonomy.ParallelScheduleGrounding.extractionPrompt(input),
                            SalveLLM.Role.PARALLEL_SCHEDULE_INPUT, null);
                    if (extracted == null || extracted.getStatus() != ModelResult.Status.CANCELLED) {
                        com.google.gson.JsonObject proposed = null;
                        if (extracted != null && extracted.isSuccess()) try {
                            proposed = salve.core.autonomy.AutonomousToolCommand.parseObject(extracted.getText());
                        } catch (IllegalArgumentException invalid) { /* raw output is not logged */ }
                        recoveredModelExtraction = salve.core.autonomy.ParallelScheduleGrounding.matches(frame.data(), proposed);
                        recoveryAudit=salve.core.autonomy.ParallelScheduleGrounding.auditRecovery(frame,proposed);
                        salve.core.trace.ExecutionTrace.note("EXTRACCIÓN FOCALIZADA Y PROCEDENCIA",recoveryAudit);
                        fallbackArgs = salve.core.autonomy.ParallelScheduleGrounding.challenge(
                                recoveredModelExtraction ? proposed : frame.data());
                        salve.core.trace.ExecutionTrace.note("INTERPRETACIÓN DEL RETO",
                                (recoveredModelExtraction ? "Extracción del modelo contrastada con los datos explícitos. "
                                        : "Extracción no validada; respaldo del controlador solo con datos explícitos. ") + frame.note());
                    }
                }
            }
            if (fallbackArgs == null)
                fallbackArgs = salve.core.cognition.ActionToolExpectation.directFallbackArguments(input, requiredAction);
            if (fallbackArgs != null && !closed && isVoiceContextCurrent()) {
                try {
                    if(recoveryAudit!=null)mathRecoveryAudit.set(recoveryAudit);
                    CognitiveTurn.Receipt performed =
                            executeObserved(requiredAction, fallbackArgs, input, historyOverride == null);
                    salve.core.trace.ExecutionTrace.note("RESPALDO DE HERRAMIENTA",
                            (recoveredModelExtraction ? "El modelo extrajo los datos en un turno focalizado; verificación de entrada válida. "
                                    : "La selección del modelo falló; el controlador usó la herramienta autorizada ")
                                    + requiredAction + " sin repetir operaciones.");
                    if (salve.core.cognition.SyntheticContradictionCheck.TOOL.equals(requiredAction)
                            && !performed.handoff) {
                        // One optional phone-local explanation, separate from the
                        // tool loop and from the verified controller receipt.
                        final SalveLLM local = llm;
                        boolean roomForExplanation = local != null && activePhoto == null
                                && historyOverride == null && inferences[0] < CognitiveTurn.MAX_INFERENCES
                                && outcome.result.getStatus() != ModelResult.Status.TIMEOUT
                                && System.nanoTime() - turnStarted < 60_000_000_000L;
                        CognitiveTurn.LocalLogicModel explain = roomForExplanation ? prompt -> {
                            long explanationStart = System.nanoTime();
                            try {
                                return local.generateLocalResult(prompt, SalveLLM.Role.LOGIC_EXPLANATION, null);
                            } finally {
                                long took = System.nanoTime() - explanationStart;
                                modelNanos[0] += took;
                                inferences[0]++;
                                salve.core.trace.ExecutionTrace.note("RENDIMIENTO DEL MODELO",
                                        "Intento de explicación lógica local · " + (took / 1_000_000L) + " ms");
                            }
                        } : null;
                        outcome = CognitiveTurn.controllerLogicFallback(input, performed, explain,
                                () -> closed || !isVoiceContextCurrent());
                        JsonObject logicalReceipt = outcome.receipts().get(0).getAsJsonObject();
                        salve.core.trace.ExecutionTrace.note("EXPLICACIÓN LÓGICA",
                                "Origen=controlador; relación=" + logicalReceipt.get("relation").getAsString()
                                + "; explicación local=" + logicalReceipt.get("explanation_status").getAsString());
                    } else {
                        outcome = performed.handoff
                                ? CognitiveTurn.Outcome.controllerHandoff(requiredAction)
                                : CognitiveTurn.Outcome.groundedText(performed.data);
                    }
                } catch (RuntimeException rejected) {
                    salve.core.trace.ExecutionTrace.note("RESPALDO DE HERRAMIENTA",
                            "El controlador rechazó " + requiredAction + "; no se ejecutó.");
                } finally {
                    mathRecoveryAudit.remove();
                }
            }
        }
        if (requiredAction != null) {
            boolean requestedActionAttempted = false;
            for (com.google.gson.JsonElement item : outcome.receipts()) {
                if (item != null && item.isJsonObject() && item.getAsJsonObject().has("name")
                        && requiredAction.equals(item.getAsJsonObject().get("name").getAsString())) {
                    requestedActionAttempted = true;
                    break;
                }
            }
            salve.core.trace.ExecutionTrace.note("RUTA DE HERRAMIENTAS",
                    "required=" + requiredAction + " attempted=" + requestedActionAttempted
                    + " handoff=" + outcome.handedOff
                    + " result=" + outcome.result.getStatus().name());
        }
        salve.core.trace.ExecutionTrace.note("TIEMPO DEL TURNO", salve.core.cognition.TurnTiming.turn(
                inferences[0], modelNanos[0], System.nanoTime() - turnStarted));
        // A tool receipt is observable progress, never proof of the user's whole goal.
        salve.core.cognition.CognitiveToolAudit audit =
                salve.core.cognition.CognitiveToolAudit.from(outcome);
        if (audit.hasActions())
            salve.core.trace.ExecutionTrace.note("RECIBOS DEL TURNO COGNITIVO", audit.toJson().toString());
        // Gemma sometimes answers from general language patterns without calling a
        // local evidence tool. Never turn an unsupported claim into a sleep achievement.
        // This fallback is read-only, and NEVER runs for simulated exams or guests.
        if (!photoAnalysis && toolOverride == null && historyOverride == null
                && evidenceScope != salve.core.cognition.ConversationEvidenceIntent.Scope.NONE
                && tools.containsKey("evidence.inspect") && !outcome.handedOff) {
            boolean checked = false;
            for (com.google.gson.JsonElement element : outcome.receipts()) {
                if (element != null && element.isJsonObject()) {
                    com.google.gson.JsonObject receipt = element.getAsJsonObject();
                    if (receipt.has("name") && "evidence.inspect".equals(receipt.get("name").getAsString())
                            && receipt.has("status") && "completed".equals(receipt.get("status").getAsString())) {
                        checked = true; break;
                    }
                }
            }
            if (!checked) {
                String scope = evidenceScope == salve.core.cognition.ConversationEvidenceIntent.Scope.BOTH
                        ? "both" : evidenceScope == salve.core.cognition.ConversationEvidenceIntent.Scope.EXECUTION
                        ? "execution" : "sleep";
                String verified = salve.core.cognition.ReadOnlyEvidenceDesk.render(context, scope);
                salve.core.trace.ExecutionTrace.note("RUTA DE EVIDENCIA",
                        "El modelo no consultó el informe ofrecido; respuesta sustituida por datos locales verificados.");
                return CognitiveTurn.Outcome.groundedText(verified);
            }
        }
        if (!photoAnalysis && toolOverride == null && historyOverride == null && !outcome.handedOff)
            return mesaMente.selfInspectionFallback(input, tools, outcome);
        return outcome;
    }


    static boolean completedReceipt(com.google.gson.JsonArray receipts, String name) {
        for (com.google.gson.JsonElement element : receipts) {
            if (element == null || !element.isJsonObject()) continue;
            com.google.gson.JsonObject receipt = element.getAsJsonObject();
            if (receipt.has("name") && name.equals(receipt.get("name").getAsString())
                    && receipt.has("status") && "completed".equals(receipt.get("status").getAsString()))
                return true;
        }
        return false;
    }

    private static final java.util.regex.Pattern HOW_ARE_YOU = java.util.regex.Pattern.compile(
            "(?iu)\\b(c[oó]mo est[aá]s|est[aá]s bien|qu[eé] tal est[aá]s|c[oó]mo te encuentras|c[oó]mo te sientes|qu[eé] tal (te va|vas))\\b");

    /** «¿Cómo estás?», «¿estás bien?»… (para contarle cómo está de verdad). */
    static boolean asksHowSheIs(String input) { return input != null && input.length() < 120 && HOW_ARE_YOU.matcher(input).find(); }


    /** Presupuesto de prompt elegido para el turno de conversación en curso (0 = el normal). */
    private volatile int turnPromptBudget;
    private volatile String turnPromptBudgetInput;


    /** Mide solo el retorno técnico. No modifica argumentos, permisos ni reintentos. */
    private CognitiveTurn.Receipt executeObserved(String name, com.google.gson.JsonObject args,
                                                   String input, boolean live) {
        SkillLab.Forecast forecast = null;
        if (live && salve.core.identity.IdentityManager.get(context).privateAccess() && !mind().journal().isPaused()) {
            try { forecast = mind().skills().forecast(SkillLab.RECEIPT, name); }
            catch (RuntimeException unavailable) { /* observación opcional */ }
        }
        Boolean observed = null;
        try {
            CognitiveTurn.Receipt receipt = herramientas.executeCognitiveTool(name, args, input);
            if (receipt != null && !receipt.handoff) observed = Boolean.TRUE;
            return receipt;
        } catch (RuntimeException failure) {
            observed = Boolean.FALSE;
            throw failure;
        } finally {
            try {
                if (forecast != null && !closed && isVoiceContextCurrent() && !mind().journal().isPaused()
                        && salve.core.identity.IdentityManager.get(context).privateAccess()) forecast.finish(observed);
            } catch (RuntimeException ignored) { /* nunca cambiar el recibo del controlador */ }
        }
    }

    /** Tool availability is owned by CognitiveToolCatalog, not by model text. */
    private Map<String, CognitiveTurn.Tool> cognitiveTools(String input, boolean photoAnalysis,
            List<salve.core.conversation.ChatMessage> history, boolean live) {
        boolean evidenceRelevant = salve.core.cognition.ConversationEvidenceIntent.classify(input, history)
                != salve.core.cognition.ConversationEvidenceIntent.Scope.NONE;
        Map<String, CognitiveTurn.Tool> offered = salve.core.cognition.CognitiveToolCatalog.build(
                input, photoAnalysis,
                salve.core.identity.IdentityManager.get(context).privateAccess(),
                SalveAccessibilityService.getInstance() != null,
                (name, args) -> executeObserved(name, args, input, live), evidenceRelevant);
        // Keep the historical private-access policy for other tools, but never offer report.save
        // without the verified proof of this particular turn.
        if (!reportOwnerAuthorized()) offered.remove(salve.core.reports.SelfReport.TOOL);
        return offered;
    }





     ModelResult generarRespuestaGemini(String prompt) {
        // Images are sent only by the explicit photo action, never from an ambient buffer.
        String provider = "Gemini " + gemini.getModelName();
        ModelResult result = gemini.generateResultSync(cloudPrompt(prompt), null)
                .withProvider(provider);
        if (!result.isSuccess()) Log.w(TAG, "Gemini no respondió: " + result.getStatus());
        return rememberProvider(result);
    }

     ModelResult generarRespuestaConversacionalLocal(String prompt) {
        return generarRespuestaConversacionalLocal(prompt, SalveLLM.Role.CONVERSACIONAL);
    }

     ModelResult generarRespuestaConversacionalLocal(String prompt, SalveLLM.Role role) {
        if (llm == null) return ModelResult.failure(ModelResult.Status.UNAVAILABLE, "Sin modelo local", 0L);
        ModelResult result = llm.generateResult(prompt, role);
        if (!result.isSuccess()) Log.w(TAG, "Modelo local no respondió: " + result.getStatus());
        return rememberProvider(result);
    }

    private String cloudPrompt(String prompt) {
        return CognitivePrompt.withEngine(prompt, "Gemini " + gemini.getModelName(), false, null);
    }

    private ModelResult rememberProvider(ModelResult result) {
        lastConversationResult = result;
        if (result.isSuccess() && result.getProvider() != null) lastConversationProvider = result.getProvider();
        return result;
    }

    public String getModelStatusDescription() {
        String routing = llm != null && llm.isDistributedEnabled() ? "Nodos propios con respaldo en el móvil. "
                : llm != null && llm.isLocalOnly() ? "Conversación local. "
                : "Ruta de conversación: Gemini " + gemini.getModelName()
                    + (gemini.isAvailable() ? ", con respaldo local. " : " sin configurar; se intentará el modelo local. ");
        return routing + (llm != null && llm.isDistributedEnabled() ? llm.getComputeStatus() + ". " : "") + (llm == null ? "Sin motor local." : llm.getStatusDescription() + ". " + llm.getMemoryDescription())
                + (lastConversationProvider == null ? ". Aún no hay una respuesta de conversación comprobada en esta sesión."
                    : ". Última respuesta de conversación: " + lastConversationProvider + ".");
    }

    /** Only the explicitly displayed verified lab result changes this label; no memory writes. */
    public void recordNodeMediaDisplay(ModelResult result) {
        String origin=result==null?null:result.responseOrigin();
        if(origin!=null && origin.startsWith("Nodo ") && origin.endsWith(" / multimedia"))
            lastDisplayedModelOrigin=origin;
    }

    public String getChatModelStatus(String currentStatus) {
        if (llm == null || !llm.isDistributedEnabled()) return currentStatus;
        String origin = lastDisplayedModelOrigin;
        return "Última respuesta: " + (origin == null ? "origen no confirmado" : origin);
    }

    public String getCompactModelStatus() {
        if (llm != null && llm.isDistributedEnabled()) return llm.getComputeStatus();
        if (llm != null && llm.isLocalOnly()) return llm.getCompactStatus();
        return "Ruta: Gemini " + gemini.getModelName() + (lastConversationProvider == null
                ? " · sin respuesta comprobada" : " · última: " + lastConversationProvider);
    }

    private String procesarIntencion(IntentRecognizer.Intent intent, String entrada, String emocion) {
        switch (intent.type) {
            // Explicit memory writes are terminal controller routes above; never a model action draft.
            case GUARDAR_RECUERDO: return null;
            case BUSCAR_RECUERDO_TEXT: return manejarBuscarTexto(intent);
            case BUSCAR_RECUERDO_EMO: return manejarBuscarEmocion(intent);
            case AGREGAR_MISION: return manejarAgregarMision(intent);
            case CICLO_SUENO: memoria.cicloDeSueno(); return "Entrando en ciclo de sueño.";
            // Let the selected language model answer the actual question. Legacy reflections
            // were selected by random confidence, independent of the user's subject.
            case REFLEXION: return null;
            case BUSCAR_WEB: return mesaInvestigacion.manejarBuscarWeb(intent);
            default: return null;
        }
    }





    String modelFailureMessage(ModelResult result) {
        if (result.getStatus() == ModelResult.Status.UNAVAILABLE) {
            return (result.getError() == null || result.getError().isEmpty()
                    ? "No tengo un modelo de lenguaje disponible para responder." : result.getError())
                    + " Abre IA y cámara → Estado para comprobar el modelo y el respaldo.";
        }
        if (result.getStatus() == ModelResult.Status.CANCELLED) return "La consulta se ha cancelado.";
        return "No me salió bien la respuesta: " + result.getError() + " Si me lo dices de otra forma, lo intento de nuevo.";
    }








    /** «Empecemos de nuevo»: limpia el historial reciente (no la memoria) si arrastra respuestas raras. */
    private static boolean pideEmpezarDeNuevo(String entrada) {
        String t = REGEX_1.matcher(salve.core.memory.TypoTolerantText.normalize(entrada)).replaceFirst("");
        return t.matches("(?:empecemos|empezamos|empieza|vamos a empezar) de (?:nuevo|cero)|"
                + "(?:borra|limpia|olvida) (?:la |esta )?conversacion(?: reciente| de hoy)?|nueva conversacion");
    }

    private static final String STORY_PREFS = "salve_story";

    private salve.core.conversation.StoryMode.State storyState() {
        try {
            String raw = context.getSharedPreferences(STORY_PREFS, Context.MODE_PRIVATE).getString("state", null);
            salve.core.conversation.StoryMode.State state = raw == null ? null
                    : new com.google.gson.Gson().fromJson(raw, salve.core.conversation.StoryMode.State.class);
            if (state != null && state.beats != null) return state;
        } catch (RuntimeException unreadable) { /* Se empieza una historia nueva. */ }
        return new salve.core.conversation.StoryMode.State();
    }

    private void saveStory(salve.core.conversation.StoryMode.State state) {
        context.getSharedPreferences(STORY_PREFS, Context.MODE_PRIVATE).edit()
                .putString("state", new com.google.gson.Gson().toJson(state)).apply();
    }





     boolean creatorSide() {
        return salve.core.identity.IdentityManager.get(context).session().isCreatorSide();
    }



    /** Oferta pendiente de abrir una de sus pantallas («¿Quieres que te abra mi constelación…?»). */
    final java.util.concurrent.atomic.AtomicReference<String> turnFeatureOffer = new java.util.concurrent.atomic.AtomicReference<>();
    volatile salve.core.mind.SelfFeatures.Feature pendingFeature;
    volatile long pendingFeatureUntil;



    // ── Hogar: Home Assistant local a través de un nodo. Orden explícita → confirmación → acción ──

    static final class HomePending {
        final salve.core.compute.ComputeNode node; final salve.core.home.HomeCommand command;
        final salve.core.home.HomeCommand.Entity entity; final long until;
        HomePending(salve.core.compute.ComputeNode node, salve.core.home.HomeCommand command, salve.core.home.HomeCommand.Entity entity, long until) {
            this.node = node; this.command = command; this.entity = entity; this.until = until;
        }
    }








    private ModelResult generateWithConversationPhoto(String prompt) {
        VisualMemoryRecord photo = activePhoto;
        boolean cloudOnce = cloudPhotoOnce && photo != null;
        cloudPhotoOnce = false;
        boolean localOnly = !cloudOnce && ((llm != null && llm.usesOwnedInference()) || (photo != null && photo.localOnly));
        if (photo == null || !mesaFotos.canAnalyzePhoto(photo)) return ConversationModelRouter.generate(false, localOnly, false,
                gemini.isAvailable() ? () -> generarRespuestaGemini(prompt) : null,
                () -> generarRespuestaConversacionalLocal(prompt));
        Bitmap image = null;
        try {
            image = visualMemories.loadImage(photo);
            final Bitmap pixels = image;
            return rememberProvider(ConversationModelRouter.generate(true, localOnly, llm != null && llm.supportsVision(),
                    () -> gemini.generateResultSync(cloudPrompt(prompt),
                            Collections.singletonList(pixels)).withProvider("Gemini " + gemini.getModelName()),
                    () -> llm.generateImageResult(prompt, pixels)));
        } catch (java.io.IOException missing) {
            return ModelResult.failure(ModelResult.Status.ERROR,
                    "Conservo el registro de esa foto, pero no puedo abrir sus píxeles. Selecciona otra o quítala del chat.", 0L);
        } finally { if (image != null) image.recycle(); }
    }

    /** Una petición propia sobre una foto concreta (sin el núcleo de conversación): local o, si se puede, nube. */
    ModelResult verFoto(VisualMemoryRecord photo, String prompt) {
        boolean localOnly = (llm != null && llm.usesOwnedInference()) || photo.localOnly;
        Bitmap image = null;
        try {
            image = visualMemories.loadImage(photo);
            final Bitmap pixels = image;
            return ConversationModelRouter.generate(true, localOnly, llm != null && llm.supportsVision(),
                    gemini.isAvailable() ? () -> gemini.generateResultSync(prompt, Collections.singletonList(pixels)) : null,
                    () -> llm.generateImageResult(prompt, pixels));
        } catch (java.io.IOException missing) {
            return ModelResult.failure(ModelResult.Status.ERROR, "No puedo abrir los píxeles de esa foto.", 0L);
        } finally { if (image != null) image.recycle(); }
    }

    public void setPhotoListener(java.util.function.Consumer<VisualMemoryRecord> listener) { photoListener = listener; }
    private volatile java.util.function.BiConsumer<java.io.File,Long> reportListener;
    public void setReportListener(java.util.function.BiConsumer<java.io.File,Long> listener) { reportListener = listener; }
    void publishReportFile(java.io.File file) {
        java.util.function.BiConsumer<java.io.File,Long> listener = reportListener;
        Long proof = reportOwnerStamp.get();
        if (listener != null && proof != null && file != null && file.isFile() && !closed
                && reportOwnerAuthorized()) {
            // The UI executes asynchronously; pass the exact proof for its final recheck.
            try { listener.accept(file, proof); } catch (RuntimeException ignored) { /* PDF remains in private library. */ }
        }
    }

     void setActivePhoto(VisualMemoryRecord photo) {
        if (closed) return;
        if(photo!=null&&photo!=activePhoto)researchConversation.clear();
        activePhoto = photo;
        java.util.function.Consumer<VisualMemoryRecord> listener = photoListener;
        if (listener != null) listener.accept(photo);
    }

    public void quitarFotoDelChat() {
        try { conversationExecutor.execute(() -> setActivePhoto(null)); }
        catch (java.util.concurrent.RejectedExecutionException ignored) { }
    }



    private volatile salve.core.cognition.LearnedPhrases learnedPhrases;

    salve.core.cognition.LearnedPhrases frasesAprendidas() {
        salve.core.cognition.LearnedPhrases phrases = learnedPhrases;
        if (phrases != null) return phrases;
        synchronized (this) {
            if (learnedPhrases == null) {
                final android.content.SharedPreferences prefs =
                        context.getSharedPreferences("salve_learned_phrases", android.content.Context.MODE_PRIVATE);
                learnedPhrases = new salve.core.cognition.LearnedPhrases(new salve.core.cognition.LearnedPhrases.Store() {
                    @Override public String load() { return prefs.getString("phrases", null); }
                    @Override public void save(String data) { prefs.edit().putString("phrases", data).apply(); }
                });
            }
            return learnedPhrases;
        }
    }

    /** Significado (E5) → contexto → lo aprendido de sus correcciones. Null si nada es seguro. */
    private String entenderSinModelo(String entrada) {
        String phrase = salve.core.cognition.UnderstoodAction.directPhrase(salve.core.cognition.ActionMeaning.forTurn(entrada));
        if (phrase != null) return phrase;
        salve.services.SalveAccessibilityService eyes = salve.services.SalveAccessibilityService.getInstance();
        phrase = salve.core.cognition.ContextualIntent.resolve(entrada, conversationSession.snapshot(),
                eyes == null ? null : eyes.ultimaAppDelUsuario());
        if (phrase != null) return phrase;
        return frasesAprendidas().lookup(entrada);
    }

    /** La frase equivalente pasa por los mismos reconocedores de siempre (música, pantalla, Spotify). */
    private boolean hacerLoEntendido(String phrase) {
        String music = mesaVoz.controlMusica(phrase);
        if (music != null) { hablar(music); return true; }
        if (mesaVoz.leerPantalla(phrase)) return true;
        salve.core.devicecontrol.AppActionCommand action = salve.core.devicecontrol.AppActionCommand.parse(phrase);
        return action != null && (action.type == salve.core.devicecontrol.AppActionCommand.Type.MUSIC
                || action.type == salve.core.devicecontrol.AppActionCommand.Type.LIKED
                || action.type == salve.core.devicecontrol.AppActionCommand.Type.PLAYLIST)
                && mesaAcciones.procesarControlExplicito(phrase);
    }

    private void aprenderDe(String entrada, String phrase) {
        String before = frasesAprendidas().resolved(entrada, phrase, System.currentTimeMillis());
        if (before != null) {
            salve.core.trace.ExecutionTrace.note("FRASE APRENDIDA", "«" + before + "» ≈ «" + phrase + "»");
            hablar("Apuntado: la próxima vez que digas «" + before + "» lo haré así a la primera.");
        }
    }

    public synchronized void hablar(String texto) {
        AvatarMotionProtocol.Result motion = AvatarMotionProtocol.parse(texto);
        hablarPreparado(motion.text, motion);
    }

    synchronized void hablarPreparado(String texto, AvatarMotionProtocol.Result motion) {
        deliverResponse(texto, motion, true);
    }

    synchronized void deliverResponse(String texto, AvatarMotionProtocol.Result motion, boolean record) {
        deliverResponse(texto, motion, record, record, false);
    }

    synchronized void deliverResponse(String texto, AvatarMotionProtocol.Result motion,
                                              boolean record, boolean publishUi, boolean privateBudget) {
        String publicImageKey=pendingPublicImageKey.get();
        pendingPublicImageKey.remove();
        if (!record || !publishUi) publicImageKey=null;
        if (closed || texto == null || texto.trim().isEmpty()) return;
        // Never allow model/source/user text to manufacture a UI reference.
        texto=salve.core.research.PublicImagePreviewProtocol.literalText(texto);
        // Audit all ordinary routes at the common delivery boundary. The
        // result is *unverified* unless a separate external oracle exists.
        // No answer, prompt, memory, or private thought is persisted here.
        String auditInput = auditTurnInput.get();
        if (auditInput != null && publishUi) {
            salve.core.conversation.ConversationOutcomeEvidence observation = deliveryEvidence.get();
            deliveryEvidence.remove(); // never attach a prior result to a later message
            String route = observation == null ? "delivery"
                    : observation.kind == salve.core.conversation.ConversationOutcomeEvidence.Kind.MEMORY
                    ? "memory" : "research";
            salve.core.conversation.ConversationOutcomeAudit audit =
                    salve.core.conversation.ConversationOutcomeAudit.evaluate(
                            auditInput, texto, null, true, route, observation);
            salve.core.trace.ExecutionTrace.note("EVALUACION_ENTREGA", audit.receipt().toString());
        }
        // Fuentes leídas en este turno: al chat y al historial (para analizarlas juntos), nunca a la voz.
        String sourcesNote = "";
        if (record && !turnSources.isEmpty()) {
            sourcesNote = salve.core.web.SourceList.note(new java.util.ArrayList<>(turnSources));
            turnSources.clear();
        }
        if (record) salve.core.web.SearchLive.typing(texto);
        String featureOffer = record ? turnFeatureOffer.getAndSet(null) : null;
        if (featureOffer != null) {
            int bar = featureOffer.indexOf('|');
            texto = salve.core.mind.SelfFeatures.withOffer(texto, featureOffer.substring(bar + 1));
            pendingFeature = salve.core.mind.SelfFeatures.Feature.valueOf(featureOffer.substring(0, bar));
            pendingFeatureUntil = System.currentTimeMillis() + salve.core.mind.SelfFeatures.OFFER_TTL_MS;
        }
        // Dibujos: la marca [[salve_draw:…]] dice dónde va cada lienzo en el chat; la voz y el
        // historial reciben el texto limpio y una nota de lo que dibujó (así lo recuerda).
        String pendingSketch = record ? turnSketchTag.getAndSet(null) : null;
        String status = record ? turnSketchStatus : null;
        String statusSubject = turnSketchSubject;
        if (record) { turnSketchStatus = null; turnSketchSubject = null; }
        String shown = pendingSketch != null ? pendingSketch : salve.sketch.SketchProtocol.contains(texto) ? texto : null;
        if (status != null && shown != null && !salve.core.ReplyVoice.sketchAbout(shown, statusSubject)) {
            Log.i(TAG, "Estado de otro dibujo («" + statusSubject + "») no se añade: " + status);
            status = null; // la respuesta enseña otro dibujo: no se mezcla con lo que pasó con ese
        }
        if (record) texto = salve.core.ReplyVoice.withoutSelfVocative(texto);
        if (status != null && !status.isEmpty()) texto = texto.trim() + "\n\n(" + status + ")";
        if (record && pendingSketch == null && !salve.sketch.SketchProtocol.contains(texto) && dibujo.dibujoReciente()
                && salve.sketch.SketchTalk.claimsDrawing(texto))
            texto = texto.trim() + "\n\n(Corrijo: en este mensaje no he dibujado nada. Pídemelo con «dibuja …» y lo hago de verdad.)";
        if (pendingSketch != null && !salve.sketch.SketchProtocol.contains(texto)) texto = pendingSketch + "\n" + texto;
        if (salve.sketch.SketchProtocol.contains(texto)) {
            salve.sketch.SketchLibrary sketchLibrary = salve.sketch.Sketches.library(context);
            salve.sketch.SketchProtocol.Extraction drawn = salve.sketch.SketchProtocol.extract(texto, sketchLibrary);
            if (drawn.clean.isEmpty() && !drawn.hasSketches()) return;
            if (drawn.hasSketches() && pendingSketch == null) salve.sketch.Sketches.show(drawn.scenes.get(0));
            deliverSketched(drawn, motion, record, publishUi, privateBudget);
            return;
        }
        salve.core.voice.LiveVoiceChannel.Ticket owner = liveVoiceTurn.get();
        if (owner != null && !liveVoiceChannel.owns(owner)) return;
        salve.core.voice.VoiceReplyBatch<PendingVoiceResponse> batch = liveVoiceBatch.get();
        if (batch != null && batch.offer(new PendingVoiceResponse(texto, motion, record, publishUi, privateBudget, publicImageKey))) return;
        if (record) conversationSession.addAssistant(texto + sourcesNote);
        if (Boolean.TRUE.equals(silentVoiceReplies.get())) {
            if (publishUi && listener != null) listener.onHablar(appendPublicImage(withSketches(texto + sourcesNote), publicImageKey));
            return;
        }
        // History was committed above. Muted chat still receives the complete UI message.
        final String mutedText = texto + sourcesNote;
        final String mutedImage = publicImageKey;
        if (chatReadAloud.publishWithoutSpeechIfMuted(owner != null, () -> {
            if (publishUi && listener != null) listener.onHablar(appendPublicImage(withSketches(mutedText), mutedImage));
        })) return;
        if (owner == null && liveVoiceChannel.isActive()) {
            // A late asynchronous tool reply must not stop/restart a live session's audio.
            if (publishUi && listener != null) listener.onHablar(appendPublicImage(withSketches(texto + sourcesNote), publicImageKey));
            return;
        }
        AvatarMotionController.Session session = avatarSession;
        long turn = currentAvatarTurn();
        Long sourceGeneration = voiceTurn.get();
        long generation = sourceGeneration == null ? beginVoiceTurn() : sourceGeneration;
        boolean currentVoice = voiceTurnGate.maySpeak(generation);
        boolean standaloneResponse = session != null && sourceGeneration == null && currentVoice;
        if (standaloneResponse) turn = AvatarMotionController.get().beginTurn(session, "");
        if (session != null && currentVoice) AvatarMotionController.get().response(session, turn, motion);

        // Each utterance owns its callbacks. QUEUE_FLUSH and microphone interruption revoke old IDs.
        // A revoked inference still reaches history/UI, but cannot disturb a newer utterance.
        boolean spokenAlready = Boolean.TRUE.equals(spokenWhileWriting.get());
        if (currentVoice && !spokenAlready) activeUtterance = null;
        boolean budgetVoiceAllowed = !privateBudget || hasOfflineVoice();
        boolean mayQueueAudio = !spokenAlready && currentVoice && ttsReady && !listening && tts != null && budgetVoiceAllowed
                && (owner != null || !liveVoiceChannel.isActive());
        String visibleText = texto + (privateBudget && !budgetVoiceAllowed
                ? "\nPara escuchar esta respuesta privada, elige una voz sin conexión en Voz de Salve." : "");
        String speechText=null;
        if(mayQueueAudio){
            // Preserve the full answer for UI/history. Both the known drawing
            // narration and ordinary speech receive presentation-only cleanup.
            boolean chatAvailable = publishUi && listener != null && owner == null;
            if (chatAvailable) {
                try { chatAvailable = !salve.core.driving.DrivingModeManager.get(context).isActive(); }
                catch (RuntimeException unavailable) { chatAvailable = false; }
            }
            String projected=salve.core.voice.ChatSpeechProjection.forRecordedDrawing(
                    texto, auditInput, chatAvailable, activeDrawingNarration.get());
            speechText=salve.core.voice.SpeechMarkdownProjection.forSpeech(projected,auditInput);
        }
        final boolean audioQueued=mayQueueAudio&&speechText!=null&&!speechText.trim().isEmpty();
        // Publish readiness before calling speak: TTS callbacks can arrive immediately.
        if (owner != null) toolHandler.post(() -> liveVoiceChannel.reply(owner, visibleText, audioQueued));
        if (audioQueued) {
            String utteranceId = "salve_tts_" + (++utteranceSequence);
            activeUtterance = utteranceId;
            activeUtteranceOwner = owner;
            salve.core.voice.VoicePlaybackJournal.begin(context, utteranceId,
                    "respuesta del chat", speechText.length());
            if (session != null) AvatarMotionController.get().speechPending(session, turn, utteranceId);
            int speechResult;
            boolean routed=routeSpeech(owner);
            final TextToSpeech speechEngine=tts;
            try { speechResult = routed && speechEngine != null ? speechEngine.speak(speechText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
                    : TextToSpeech.ERROR; }
            catch (RuntimeException unavailable) { speechResult = TextToSpeech.ERROR; }
            if (speechResult == TextToSpeech.ERROR) {
                salve.core.voice.VoicePlaybackJournal.event(utteranceId, "ENQUEUE_FAILED", speechResult);
                salve.core.voice.VoicePlaybackJournal.finish(utteranceId, "ERROR");
                activeUtterance = null;
                activeUtteranceOwner = null;
                if (session != null) AvatarMotionController.get().speechEnd(session, utteranceId);
                if (owner != null) toolHandler.post(() -> {
                    liveVoiceChannel.diagnostic(owner, salve.core.voice.VoiceDiagnosticLog.Event.TTS_ENQUEUE_FAILED, TextToSpeech.ERROR);
                    liveVoiceChannel.finished(owner, false);
                });
                Log.w(TAG, "Falló la síntesis de voz; la respuesta sigue disponible en pantalla");
            } else {
                salve.core.voice.VoicePlaybackJournal.event(utteranceId, "ENQUEUE_ACCEPTED", speechResult);
                if(owner==null && record && publishUi) monitorTypedSpeech(speechEngine,utteranceId,speechText.length());
                if (owner != null) toolHandler.post(() -> liveVoiceChannel.diagnostic(owner,
                        salve.core.voice.VoiceDiagnosticLog.Event.TTS_ENQUEUE_OK, TextToSpeech.SUCCESS));
            }
        }
        if (publishUi && listener != null) listener.onHablar(appendPublicImage(withSketches(visibleText + sourcesNote), publicImageKey));
        // En Android Auto, la frase que acaba de decir sale (recortada) en la pantalla del coche.
        try { if (salve.core.driving.DrivingModeManager.get(context).isActive()) salve.car.CarVoiceStatus.reply(texto); }
        catch (RuntimeException ignored) { }
        if (standaloneResponse) AvatarMotionController.get().endTurn(session, turn);
    }

    /** Lo dibujado en este turno (intención o herramienta) espera a la respuesta final para ir en el chat. */
    final java.util.concurrent.atomic.AtomicReference<String> turnSketchTag =
            new java.util.concurrent.atomic.AtomicReference<>();

    /** Igual que deliverResponse, pero la voz/historial y el chat reciben versiones distintas del texto. */
    private void deliverSketched(salve.sketch.SketchProtocol.Extraction drawn, AvatarMotionProtocol.Result motion,
                                 boolean record, boolean publishUi, boolean privateBudget) {
        String spoken = drawn.clean.isEmpty() ? "Mira." : drawn.clean;
        salve.core.voice.LiveVoiceChannel.Ticket owner = liveVoiceTurn.get();
        if (owner != null && !liveVoiceChannel.owns(owner)) return;
        if (record) {
            conversationSession.addAssistant(spoken + drawn.historyNote());
            // La respuesta ya está en el historial con su nota: la voz no la vuelve a registrar.
        }
        sketchDisplay.set(new String[]{drawn.display, spoken});
        try { deliverResponse(spoken, motion, false, publishUi, privateBudget); }
        finally { sketchDisplay.remove(); }
    }

    /** Texto con marcas de dibujo para el chat del turno que se está entregando. */
    private final ThreadLocal<String[]> sketchDisplay = new ThreadLocal<>();
    /** Su taller de dibujo: entender qué se pide, buscar y trazar referencias, componer con formas, mirar lo dibujado, aprender de fotos y trazos de Bryan. */
    final DrawingStudio dibujo = new DrawingStudio(this);
    /** Su mesa de investigación: búsquedas públicas (herramienta web.search e investigación guiada), la ventana en directo de búsquedas y las fuentes del turno. */
    final ResearchDesk mesaInvestigacion = new ResearchDesk(this);
    /** Ejecuta las herramientas que el modelo pide en un turno. El catálogo (CognitiveToolCatalog) decide cuáles hay; aquí se reparten: dibujo al taller, web a la mesa de investigación, y memoria, nube, estado, pantalla y vestuario aquí. */
    final CognitiveToolExecutor herramientas = new CognitiveToolExecutor(this);

    /** Examen fijo de conversación («hazte el examen»): mismas piezas que un turno, sin efectos. */
    final ConversationExamRunner examen = new ConversationExamRunner(this);
    final SelfPrDesk selfPr = new SelfPrDesk(this);
    /** Lo que sabe de sí misma y sus funciones (estado de cada una, ofertas para abrirlas, sus actualizaciones) y las órdenes de casa con confirmación. */
    final SelfFeaturesDesk mesaFunciones = new SelfFeaturesDesk(this);
    /** Quién le habla: verificación con el teléfono, puntos críticos antes de lo privado, presentaciones de otras personas y datos personales que Bryan le cuenta. */
    final IdentityDesk mesaIdentidad = new IdentityDesk(this);
    /** Acciones en el móvil: órdenes explícitas, rutinas verificadas, acciones pendientes de confirmar y su ejecución aprobada. */
    final PhoneActionsDesk mesaAcciones = new PhoneActionsDesk(this);
    /** Escribir código cuando Bryan lo pide: autor y revisor, con el código anterior como contexto. */
    final CodeDesk mesaCodigo = new CodeDesk(this);
    final HtmlDraftDesk mesaHtml = new HtmlDraftDesk(this);
    volatile java.util.function.Consumer<salve.core.conversation.HtmlPageDraft.Draft> htmlDraftListener;
    volatile java.util.function.Consumer<salve.core.conversation.HtmlPageDraft.Receipt> htmlReceiptListener;

    /** Typed public exercises bypass the normal chat, memory, tools, audit and export pipeline. */
    public void previewPublicHtml(String input, salve.core.conversation.HtmlGuestPreview.Scope scope,
                                 java.util.function.BooleanSupplier uiCurrent,
                                 java.util.function.Consumer<salve.core.conversation.HtmlGuestPreview.Preview> completed) {
        salve.core.identity.SessionIdentity identity = salve.core.identity.IdentityManager.get(context).session();
        java.util.function.BooleanSupplier current = () -> !closed
                && uiCurrent.getAsBoolean() && scope != null && scope.current(identity,System.currentTimeMillis());
        if (!current.getAsBoolean() || llm == null) { completed.accept(null); return; }
        try {
            conversationExecutor.execute(() -> {
                if (!current.getAsBoolean()) { completed.accept(null); return; }
                goalAutonomy.beginUserTurn();
                salve.core.conversation.HtmlGuestPreview.Preview preview = null;
                try {
                    preview = salve.core.conversation.HtmlGuestPreview.propose(input, current,
                            prompt -> llm.generateResidentPublicHtmlPreview(prompt, current));
                } catch (RuntimeException ignored) {
                    // Nothing was written or published.
                } finally {
                    goalAutonomy.endUserTurn();
                }
                completed.accept(current.getAsBoolean() ? preview : null);
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) { completed.accept(null); }
    }

    /** Native scene uses a dedicated resident typed grammar, never the HTML-only model system. */
    public void previewInteractiveScene(String input,salve.core.conversation.HtmlGuestPreview.Scope scope,
                   java.util.function.BooleanSupplier uiCurrent,
                   java.util.function.Consumer<salve.core.scene.CoverScene.Attempt> completed){
        salve.core.identity.IdentityManager identity=salve.core.identity.IdentityManager.get(context);
        java.util.function.BooleanSupplier current=()->!closed&&uiCurrent.getAsBoolean()&&scope!=null
            &&scope.current(identity.session(),System.currentTimeMillis())
            &&(scope.kind!=salve.core.conversation.HtmlGuestPreview.Scope.Kind.VERIFIED_OWNER||identity.privateAccess());
        if(!current.getAsBoolean()){
            completed.accept(salve.core.scene.CoverScene.Attempt.failure(salve.core.scene.CoverScene.Status.CANCELLED));return;
        }
        if(llm==null){completed.accept(salve.core.scene.CoverScene.Attempt.failure(salve.core.scene.CoverScene.Status.MODEL_NOT_RESIDENT));return;}
        try{conversationExecutor.execute(()->{
            if(!current.getAsBoolean()){completed.accept(salve.core.scene.CoverScene.Attempt.failure(salve.core.scene.CoverScene.Status.CANCELLED));return;}
            goalAutonomy.beginUserTurn();
            salve.core.scene.CoverScene.Attempt attempt;
            try{attempt=salve.core.scene.CoverScene.proposeDiagnostic(input,current,
                (prompt,grammar)->llm.generateResidentSceneText(prompt,grammar,current));}
            catch(RuntimeException ignored){attempt=salve.core.scene.CoverScene.Attempt.failure(salve.core.scene.CoverScene.Status.ERROR);}
            finally{goalAutonomy.endUserTurn();}
            completed.accept(current.getAsBoolean()?attempt:salve.core.scene.CoverScene.Attempt.failure(salve.core.scene.CoverScene.Status.CANCELLED));
        });}catch(java.util.concurrent.RejectedExecutionException ignored){completed.accept(salve.core.scene.CoverScene.Attempt.failure(salve.core.scene.CoverScene.Status.CANCELLED));}
    }

    public void previewObjectLab(String input,salve.core.conversation.HtmlGuestPreview.Scope scope,
                   java.util.function.BooleanSupplier uiCurrent,
                   java.util.function.Consumer<salve.core.scene.ObjectLabModel.Attempt> completed){
        salve.core.identity.IdentityManager identity=salve.core.identity.IdentityManager.get(context);
        java.util.function.BooleanSupplier current=()->!closed&&uiCurrent.getAsBoolean()&&scope!=null
            &&scope.current(identity.session(),System.currentTimeMillis())
            &&(scope.kind!=salve.core.conversation.HtmlGuestPreview.Scope.Kind.VERIFIED_OWNER||identity.privateAccess());
        if(!current.getAsBoolean()){
            completed.accept(salve.core.scene.ObjectLabModel.Attempt.failure(salve.core.scene.CoverScene.Status.CANCELLED));return;
        }
        if(llm==null){completed.accept(salve.core.scene.ObjectLabModel.Attempt.failure(salve.core.scene.CoverScene.Status.MODEL_NOT_RESIDENT));return;}
        try{conversationExecutor.execute(()->{
            if(!current.getAsBoolean()){completed.accept(salve.core.scene.ObjectLabModel.Attempt.failure(salve.core.scene.CoverScene.Status.CANCELLED));return;}
            goalAutonomy.beginUserTurn();
            salve.core.scene.ObjectLabModel.Attempt attempt;
            try{attempt=salve.core.scene.ObjectLabModel.proposeDiagnostic(input,current,
                (prompt,grammar)->llm.generateResidentSceneText(prompt,grammar,current));}
            catch(RuntimeException ignored){attempt=salve.core.scene.ObjectLabModel.Attempt.failure(salve.core.scene.CoverScene.Status.ERROR);}
            finally{goalAutonomy.endUserTurn();}
            completed.accept(current.getAsBoolean()?attempt:salve.core.scene.ObjectLabModel.Attempt.failure(salve.core.scene.CoverScene.Status.CANCELLED));
        });}catch(java.util.concurrent.RejectedExecutionException ignored){completed.accept(salve.core.scene.ObjectLabModel.Attempt.failure(salve.core.scene.CoverScene.Status.CANCELLED));}
    }

    /** One explicit live-lab action proposal. Snapshot contains only temporary object coordinates and IDs.
     * Model output is a proposal; only the live card's revision-checked engine can apply it. */
    public void previewObjectLabAction(salve.core.scene.ObjectLabActionModel.Prepared prepared,
                   salve.core.conversation.HtmlGuestPreview.Scope scope,
                   java.util.function.BooleanSupplier uiCurrent,
                   java.util.function.Consumer<salve.core.scene.ObjectLabActionModel.Proposal> completed){
        salve.core.identity.IdentityManager identity=salve.core.identity.IdentityManager.get(context);
        java.util.function.BooleanSupplier current=()->!closed&&uiCurrent.getAsBoolean()&&scope!=null
            &&scope.current(identity.session(),System.currentTimeMillis())
            &&(scope.kind!=salve.core.conversation.HtmlGuestPreview.Scope.Kind.VERIFIED_OWNER||identity.privateAccess());
        if(!current.getAsBoolean()){
            completed.accept(salve.core.scene.ObjectLabActionModel.Proposal.failure(salve.core.scene.CoverScene.Status.CANCELLED));return;
        }
        if(llm==null){completed.accept(salve.core.scene.ObjectLabActionModel.Proposal.failure(salve.core.scene.CoverScene.Status.MODEL_NOT_RESIDENT));return;}
        try{conversationExecutor.execute(()->{
            if(!current.getAsBoolean()){completed.accept(salve.core.scene.ObjectLabActionModel.Proposal.failure(salve.core.scene.CoverScene.Status.CANCELLED));return;}
            goalAutonomy.beginUserTurn();
            salve.core.scene.ObjectLabActionModel.Proposal proposal;
            try{proposal=salve.core.scene.ObjectLabActionModel.propose(prepared,current,
                (prompt,grammar)->llm.generateResidentSceneText(prompt,grammar,current));}
            catch(RuntimeException ignored){proposal=salve.core.scene.ObjectLabActionModel.Proposal.failure(salve.core.scene.CoverScene.Status.ERROR);}
            finally{goalAutonomy.endUserTurn();}
            completed.accept(current.getAsBoolean()?proposal:salve.core.scene.ObjectLabActionModel.Proposal.failure(salve.core.scene.CoverScene.Status.CANCELLED));
        });}catch(java.util.concurrent.RejectedExecutionException ignored){completed.accept(salve.core.scene.ObjectLabActionModel.Proposal.failure(salve.core.scene.CoverScene.Status.CANCELLED));}
    }

    final IsolatedReportDesk mesaInformeAislado=new IsolatedReportDesk(this);
    volatile java.util.function.BiConsumer<salve.core.reports.IsolatedReportDraft.Draft,Long> isolatedPdfDraftListener;
    volatile java.util.function.BiConsumer<salve.core.reports.IsolatedReportReceipt,Long> isolatedPdfReceiptListener;
    public void setIsolatedPdfDraftListener(java.util.function.BiConsumer<salve.core.reports.IsolatedReportDraft.Draft,Long> listener) {
        isolatedPdfDraftListener=listener;
    }
    public void setIsolatedPdfReceiptListener(java.util.function.BiConsumer<salve.core.reports.IsolatedReportReceipt,Long> listener) {
        isolatedPdfReceiptListener=listener;
    }
    /** Dedicated source-only request. No normal conversation, trace input, agent dispatch,
     * cloud event, model call or memory lookup is needed. Authority comes from the session. */
    public void requestIsolatedPdf(String input,boolean voice) {
        if(closed||!salve.core.reports.IsolatedReportDraft.handles(input))return;
        final long proof=salve.core.identity.IdentityManager.get(context).session()
                .memoryVerificationStamp(System.currentTimeMillis());
        try { conversationExecutor.execute(()->{
            if(closed)return;
            String header=salve.core.reports.IsolatedReportDraft.intentHeader(input);
            long now=System.currentTimeMillis();
            // The supplied body cannot create a fictional role, declare an identity or authorize an action.
            boolean verified=salve.core.identity.IdentityManager.get(context).privateAccess()
                    &&salve.core.reports.SelfReport.authorized(
                            salve.core.identity.IdentityManager.get(context).session(),proof,false,now);
            boolean fictional=verified&&(salve.core.conversation.StoryMode.fictionalTurn(storyState(),header,now)
                    ||TurnFocus.freshScenario(header)||MemoryWritePolicy.nonFactualNarrative(header));
            mesaInformeAislado.propose(input,voice,proof,fictional);
        }); } catch(java.util.concurrent.RejectedExecutionException ignored) {}
    }
    public void confirmIsolatedPdf(String id) {
        if(!closed)try{conversationExecutor.execute(()->mesaInformeAislado.confirm(id));}
        catch(java.util.concurrent.RejectedExecutionException ignored){}
    }
    public void discardIsolatedPdf(String id) {
        if(!closed)try{conversationExecutor.execute(()->mesaInformeAislado.discard(id));}
        catch(java.util.concurrent.RejectedExecutionException ignored){}
    }

    final WordDraftDesk mesaWord = new WordDraftDesk(this);
    volatile java.util.function.BiConsumer<salve.core.reports.WordWorkshop.Draft,Long> wordDraftListener;
    volatile java.util.function.BiConsumer<salve.core.reports.WordWorkshop.Receipt,Long> wordReceiptListener;
    public void setWordDraftListener(java.util.function.BiConsumer<salve.core.reports.WordWorkshop.Draft,Long> listener) {
        wordDraftListener=listener;
    }
    public void setWordReceiptListener(java.util.function.BiConsumer<salve.core.reports.WordWorkshop.Receipt,Long> listener) {
        wordReceiptListener=listener;
    }
    public void confirmWordDraft(String id) {
        if (!closed) try { conversationExecutor.execute(() -> mesaWord.confirm(id)); }
        catch (java.util.concurrent.RejectedExecutionException ignored) { }
    }
    public void discardWordDraft(String id) {
        if (!closed) try { conversationExecutor.execute(() -> mesaWord.discard(id)); }
        catch (java.util.concurrent.RejectedExecutionException ignored) { }
    }
    final ExcelDraftDesk mesaExcel = new ExcelDraftDesk(this);
    volatile java.util.function.BiConsumer<salve.core.reports.ExcelWorkshop.Draft,Long> excelDraftListener;
    volatile java.util.function.BiConsumer<salve.core.reports.ExcelWorkshop.Receipt,Long> excelReceiptListener;
    public void setExcelDraftListener(java.util.function.BiConsumer<salve.core.reports.ExcelWorkshop.Draft,Long> listener) {
        excelDraftListener=listener;
    }
    public void setExcelReceiptListener(java.util.function.BiConsumer<salve.core.reports.ExcelWorkshop.Receipt,Long> listener) {
        excelReceiptListener=listener;
    }
    public void confirmExcelDraft(String id) {
        if (!closed) try { conversationExecutor.execute(() -> mesaExcel.confirm(id)); }
        catch (java.util.concurrent.RejectedExecutionException ignored) { }
    }
    public void discardExcelDraft(String id) {
        if (!closed) try { conversationExecutor.execute(() -> mesaExcel.discard(id)); }
        catch (java.util.concurrent.RejectedExecutionException ignored) { }
    }
    public void setHtmlDraftListener(java.util.function.Consumer<salve.core.conversation.HtmlPageDraft.Draft> listener) {
        htmlDraftListener=listener;
    }
    public void setHtmlReceiptListener(java.util.function.Consumer<salve.core.conversation.HtmlPageDraft.Receipt> listener) {
        htmlReceiptListener=listener;
    }
    public void confirmHtmlDraft(String id) {
        if (!closed) try { conversationExecutor.execute(() -> mesaHtml.confirm(id)); }
        catch (java.util.concurrent.RejectedExecutionException ignored) { }
    }
    public void discardHtmlDraft(String id) {
        if (!closed) try { conversationExecutor.execute(() -> mesaHtml.discard(id)); }
        catch (java.util.concurrent.RejectedExecutionException ignored) { }
    }
    /** Fotos en la conversación: analizarlas, elegir una guardada, reconocer a quien aparece y el entorno visual. */
    final PhotoDesk mesaFotos = new PhotoDesk(this);
    final ReadingDesk lectura = new ReadingDesk(this);
    final SelfInspectionDesk mesaMente = new SelfInspectionDesk(this);
    final CloudMemoryDesk mesaNube = new CloudMemoryDesk(this);
    final VoiceCommandsDesk mesaVoz = new VoiceCommandsDesk(this);

    /**
     * Un documento para leer. @param mode «cuento» (entenderlo, ilustrarlo y guardarlo en sus cuentos),
     * «aprender» (guardar lo importante) u «opinar» (analizar y opinar sin guardar nada)
     */
    public void leerDocumento(String name, String text, String mode) {
        salve.core.reading.DocumentReading.Mode m = modoLectura(mode);
        lectura.leer(name, text, m);
    }

    /** Con opciones combinables: ilustrarlo, opinar y guardarlo (o no). */
    public void leerDocumento(String name, String text, String mode, boolean illustrate, boolean opinion, boolean save) {
        lectura.leer(name, text, modoLectura(mode), illustrate, opinion, save);
    }

    private static salve.core.reading.DocumentReading.Mode modoLectura(String mode) {
        return "cuento".equals(mode) ? salve.core.reading.DocumentReading.Mode.STORY
                : "aprender".equals(mode) ? salve.core.reading.DocumentReading.Mode.LEARN : salve.core.reading.DocumentReading.Mode.OPINION;
    }

    private volatile boolean leyendoTexto;

    /**
     * Lee un texto en voz alta párrafo a párrafo, cada uno entero y en cola (sin cortar el anterior
     * ni pasar por el filtro de bucles, que quitaba palabras repetidas como «de» o «la»). En el chat
     * aparece una sola vez, con sus párrafos. Si Bryan habla o Salve responde, se detiene.
     */
    public synchronized void leerEnVozAlta(String title, String text) {
        java.util.List<String> paras = salve.core.reading.DocumentReading.paragraphs(text);
        if (paras.isEmpty() || closed) return;
        SalveListener l = listener;
        if (l != null) l.onHablar("Te lo leo: «" + salve.core.ReadingDesk.cleanTitle(title) + "»\n\n" + String.join("\n\n", paras));
        if (tts == null || !ttsReady || listening) return;
        leyendoTexto = true;
        routeSpeech();
        int max = Math.min(3500, TextToSpeech.getMaxSpeechInputLength());
        for (String p : paras)
            for (String piece : salve.core.reading.DocumentReading.speechPieces(p, max)) {
                try { tts.speak(piece, TextToSpeech.QUEUE_ADD, null, "salve_read_" + (++utteranceSequence)); }
                catch (RuntimeException unavailable) { leyendoTexto = false; return; }
            }
    }

    /** ¿Sigue leyendo en voz alta un documento? */
    boolean leyendoEnVozAlta() {
        if (!leyendoTexto) return false;
        boolean speaking;
        try { speaking = tts != null && tts.isSpeaking(); } catch (RuntimeException e) { speaking = false; }
        if (!speaking) leyendoTexto = false;
        return speaking;
    }









    private String withSketches(String visible) {
        String[] display = sketchDisplay.get();
        if (display == null) return visible;
        // Conserva cualquier aviso añadido al texto hablado (p. ej. la voz privada).
        return visible.startsWith(display[1]) ? display[0] + visible.substring(display[1].length()) : display[0];
    }

    private boolean hasOfflineVoice() {
        try {
            android.speech.tts.Voice voice = tts == null ? null : tts.getVoice();
            return voice != null && !voice.isNetworkConnectionRequired();
        } catch (RuntimeException unavailable) { return false; }
    }

    private long currentAvatarTurn() {
        Long turn = avatarTurn.get();
        return turn == null ? 0L : turn;
    }

    synchronized long beginConversationTurn(String input) {
        if (liveVoiceTurn.get() == null && liveVoiceChannel.isActive()) {
            // An old queued chat/photo cannot revoke a live session's utterance.
            voiceTurn.set(0L);
            return 0L;
        }
        long generation = beginVoiceTurn();
        voiceTurn.set(generation);
        AvatarMotionController.Session session = avatarSession;
        return session != null && voiceTurnGate.maySpeak(generation)
                ? AvatarMotionController.get().beginTurn(session, input) : 0L;
    }

    /** Called under this motor's lock before the corresponding visual turn can start. */
    private long beginVoiceTurn() {
        cancelTypedSpeechMonitor();
        long generation = voiceTurnGate.beginTurn();
        String previous = activeUtterance;
        if (previous != null) salve.core.voice.VoicePlaybackJournal.event(previous, "APP_NEW_TURN_STOP", 0);
        activeUtterance = null;
        activeUtteranceOwner = null;
        if (previous != null && avatarSession != null) AvatarMotionController.get().speechEnd(avatarSession, previous);
        stopVoicePlayback();
        return generation;
    }

    // ── Voz por el coche (Android Auto) ─────────────────────────────────────────────────────────
    private volatile Boolean speechRouteDriving;
    /** Último uso de audio aplicado al TTS (null: el de Android por defecto, multimedia). */
    private volatile Integer speechRouteUsage;
    private final Object carFocusLock = new Object();
    private android.media.AudioFocusRequest carSpeechFocus;
    private final android.os.Handler speechRouteHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable carFocusCheck = new Runnable() {
        @Override public void run() {
            TextToSpeech t = tts;
            boolean speaking = false;
            try { speaking = t != null && t.isSpeaking(); } catch (RuntimeException ignored) { }
            if (speaking) { speechRouteHandler.postDelayed(this, 600); return; }
            releaseCarSpeechFocus();
        }
    };

    /**
     * Antes de cada frase. En Android Auto la voz sale con el mismo uso que el foco (guía) para que
     * el coche la ponga por sus altavoces; sin conversación por voz abierta pide un foco breve propio.
     * Fuera del coche no toca nada (la voz sigue como multimedia, igual que siempre).
     */
    private void routeSpeech() { routeSpeech(null); }
    private boolean routeSpeech(salve.core.voice.LiveVoiceChannel.Ticket owner) {
        TextToSpeech t = tts;
        if (t == null) return false;
        boolean driving;
        try { driving = salve.core.driving.DrivingModeManager.get(context).isActive(); }
        catch (RuntimeException unavailable) { driving = false; }
        // Manos libres solo con la conversación por voz abierta (y si el teléfono aceptó el modo comunicación).
        boolean handsFree = owner != null && liveVoiceChannel.owns(owner) && salve.core.voice.SpeechAudioPolicy.handsFree();
        int usage = salve.core.voice.SpeechAudioPolicy.speechUsage(driving, handsFree);
        Integer previousUsage = speechRouteUsage;
        boolean changed = previousUsage == null ? usage != salve.core.voice.SpeechAudioPolicy.USAGE_MEDIA
                : previousUsage != usage;
        boolean applied=!changed;
        if (changed) {
            try {
                applied=t.setAudioAttributes(new android.media.AudioAttributes.Builder()
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                        .setUsage(usage).build())==TextToSpeech.SUCCESS;
                if(applied) speechRouteUsage = usage;
            } catch (RuntimeException ignored) { /* sigue con la ruta anterior */ }
        }
        speechRouteDriving = driving;
        if (salve.core.voice.SpeechAudioPolicy.needsOwnFocus(driving, liveVoiceChannel.isActive())) holdCarSpeechFocus();
        if(owner!=null) {
            final boolean routeApplied=applied;
            toolHandler.post(() -> liveVoiceChannel.diagnostic(owner,routeApplied
                    ? salve.core.voice.VoiceDiagnosticLog.Event.TTS_AUDIO_USAGE
                    : salve.core.voice.VoiceDiagnosticLog.Event.TTS_AUDIO_USAGE_REJECTED,usage));
        }
        // Do not fall back to media silently when this exact live call requested call audio.
        return !handsFree || applied;
    }

    private void holdCarSpeechFocus() {
        if (android.os.Build.VERSION.SDK_INT < 26) return;
        android.media.AudioManager am = (android.media.AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        speechRouteHandler.removeCallbacks(carFocusCheck);
        synchronized (carFocusLock) {
            if (carSpeechFocus != null) return;
            try {
                android.media.AudioFocusRequest request = new android.media.AudioFocusRequest.Builder(
                        android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                        .setAudioAttributes(new android.media.AudioAttributes.Builder()
                                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                                .setUsage(salve.core.voice.SpeechAudioPolicy.USAGE_GUIDANCE).build())
                        .setOnAudioFocusChangeListener(change -> { }, speechRouteHandler).build();
                if (am.requestAudioFocus(request) == android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
                    carSpeechFocus = request;
            } catch (RuntimeException ignored) { /* sin foco: suena como antes */ }
        }
    }

    private void scheduleCarFocusRelease() {
        synchronized (carFocusLock) { if (carSpeechFocus == null) return; }
        speechRouteHandler.removeCallbacks(carFocusCheck);
        speechRouteHandler.postDelayed(carFocusCheck, 600);
    }

    private void releaseCarSpeechFocus() {
        android.media.AudioFocusRequest request;
        synchronized (carFocusLock) { request = carSpeechFocus; carSpeechFocus = null; }
        if (request == null || android.os.Build.VERSION.SDK_INT < 26) return;
        android.media.AudioManager am = (android.media.AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        try { if (am != null) am.abandonAudioFocusRequest(request); } catch (RuntimeException ignored) { }
    }

    /**
     * The isolated service can die or a terminal callback can be lost. Never
     * claim playback completed from isSpeaking alone. Only an owned typed
     * reply, after a generous length-adjusted deadline and two idle samples,
     * can be marked unconfirmed. This does not stop audio, replay text,
     * change the selected voice, or interfere with a live session.
     */
    private synchronized void monitorTypedSpeech(TextToSpeech engine,String utteranceId,int chars) {
        cancelTypedSpeechMonitor();
        if(engine==null||utteranceId==null)return;
        long now=android.os.SystemClock.elapsedRealtime();
        salve.core.voice.TypedSpeechDeadline deadline=new salve.core.voice.TypedSpeechDeadline(chars,now);
        Runnable probe=new Runnable() {
            @Override public void run() {
                synchronized(MotorConversacional.this) {
                    if(typedSpeechProbe!=this)return;
                    if(closed||listening||tts!=engine||!utteranceId.equals(activeUtterance)
                            ||activeUtteranceOwner!=null||liveVoiceChannel.isActive()||!streamUtterances.isEmpty()) { typedSpeechProbe=null;return; }
                    salve.core.voice.TypedSpeechDeadline.State state;
                    try { state=engine.isSpeaking()?salve.core.voice.TypedSpeechDeadline.State.SPEAKING
                            :salve.core.voice.TypedSpeechDeadline.State.IDLE; }
                    catch(RuntimeException unavailable) { state=salve.core.voice.TypedSpeechDeadline.State.UNKNOWN; }
                    long current=android.os.SystemClock.elapsedRealtime();
                    if(deadline.observe(current,state)) {
                        typedSpeechProbe=null;
                        salve.core.voice.VoicePlaybackJournal.finishTypedUnconfirmed(utteranceId);
                        finishSpeech(utteranceId,false,null,0);
                        return;
                    }
                    toolHandler.postDelayed(this,Math.max(salve.core.voice.TypedSpeechDeadline.PROBE_MS,deadline.delay(current)));
                }
            }
        };
        typedSpeechProbe=probe;
        toolHandler.postDelayed(probe,deadline.delay(now));
    }

    private synchronized void cancelTypedSpeechMonitor() {
        if(typedSpeechProbe!=null)toolHandler.removeCallbacks(typedSpeechProbe);
        typedSpeechProbe=null;
    }

    private void finishSpeech(String utteranceId, boolean completed,
                              salve.core.voice.VoiceDiagnosticLog.Event reason, long detail) {
        scheduleCarFocusRelease();
        dispatchSpeechEvent(utteranceId,
                () -> AvatarMotionController.get().speechEnd(avatarSession, utteranceId),
                completed ? 2 : 3, reason, detail);
    }

    /** event: 0 range, 1 started, 2 completed, 3 stopped/failed. */
    private void dispatchSpeechEvent(String utteranceId, Runnable callback, int event) {
        dispatchSpeechEvent(utteranceId, callback, event, null, 0);
    }

    private void dispatchSpeechEvent(String utteranceId, Runnable callback, int event,
                                     salve.core.voice.VoiceDiagnosticLog.Event reason, long detail) {
        if (utteranceId == null) return;
        toolHandler.post(() -> {
            salve.core.voice.LiveVoiceChannel.Ticket owner;
            synchronized (MotorConversacional.this) {
                Long streamTurn = event >= 2 ? streamUtterances.remove(utteranceId) : streamUtterances.get(utteranceId);
                if (closed || listening) return;
                if (streamTurn != null && event == 1) {
                    // Cada frase leída por flujo pasa a ser el enunciado activo al empezar a sonar.
                    activeUtterance = utteranceId;
                    activeUtteranceOwner = null;
                    if (avatarSession != null) AvatarMotionController.get().speechPending(avatarSession, streamTurn, utteranceId);
                }
                if (!utteranceId.equals(activeUtterance)) return;
                owner = activeUtteranceOwner;
                if (event >= 2) {
                    cancelTypedSpeechMonitor();
                    activeUtterance = null;
                    activeUtteranceOwner = null;
                }
                if (avatarSession != null) callback.run();
            }
            // These lifecycle events do not depend on a visible avatar session.
            if (event == 1) {
                liveVoiceChannel.diagnostic(owner, salve.core.voice.VoiceDiagnosticLog.Event.TTS_STARTED, 0);
                liveVoiceChannel.started(owner);
            } else if (event >= 2) {
                if (reason != null) liveVoiceChannel.diagnostic(owner, reason, detail);
                liveVoiceChannel.finished(owner, event == 2);
            }
        });
    }

    public synchronized void setListening(boolean value) {
        listening = value;
        voiceTurnGate.listening(value);
        if (value) {
            goalAutonomy.userActivity();
            cancelTypedSpeechMonitor();
            if (activeUtterance != null)
                salve.core.voice.VoicePlaybackJournal.event(activeUtterance, "APP_LISTEN_STOP", 0);
            activeUtterance = null;
            activeUtteranceOwner = null;
            stopVoicePlayback();
        }
        if (avatarSession != null) AvatarMotionController.get().listening(avatarSession, value);
    }

    public String getVoiceStatus() {
        return activeVoiceDescription;
    }

    private void stopVoicePlayback() {
        if (tts == null) return;
        try { tts.stop(); }
        catch (RuntimeException unavailable) { Log.w(TAG, "No se pudo detener el motor de voz."); }
    }

    public VoiceProfile getVoiceProfile() { return voiceProfile; }

    public synchronized void previewVoice() {
        String sample = "Hola. Esta es una prueba de voz. Puedes escuchar el ritmo de las palabras y las pausas entre frases.";
        chatReadAloud.withInput(true, () -> deliverResponse(sample, AvatarMotionProtocol.parse(sample), false));
    }

    public synchronized List<VoiceSelectionPolicy.Choice> getVoiceChoices() {
        List<VoiceSelectionPolicy.Choice> choices = new ArrayList<>();
        if (tts == null || closed) return choices;
        try {
            Set<android.speech.tts.Voice> voices = tts.getVoices();
            if (voices != null) for (android.speech.tts.Voice voice : voices) {
                Set<String> features = voice.getFeatures();
                choices.add(new VoiceSelectionPolicy.Choice(voice.getName(), voice.getLocale().getLanguage(),
                        voice.getLocale().getCountry(), voice.isNetworkConnectionRequired(),
                        features == null || !features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED),
                        voice.getQuality(), voice.getLatency()));
            }
        } catch (RuntimeException unavailable) { Log.w(TAG, "No se pudo consultar el catálogo de voces"); }
        return choices;
    }

    public synchronized boolean setVoiceProfile(VoiceProfile value) {
        if (closed || value == null || !voiceProfiles.save(value)) return false;
        voiceProfile = value;
        beginVoiceTurn();
        applyConfiguredVoice();
        return true;
    }

    private synchronized void applyConfiguredVoice() {
        ttsReady = false;
        if (tts == null || closed) return;
        VoiceSelectionPolicy.Choice selected = VoiceSelectionPolicy.select(getVoiceChoices(), voiceProfile);
        if (selected == null) {
            activeVoiceDescription = voiceProfile.allowNetwork ? "Voz: instala una voz en español en Android"
                    : "Voz: no hay una voz española sin red instalada; el texto sigue disponible";
            return;
        }
        try {
            Set<android.speech.tts.Voice> voices = tts.getVoices();
            if (voices != null) for (android.speech.tts.Voice voice : voices) {
                if (!selected.name.equals(voice.getName())) continue;
                ttsReady = tts.setVoice(voice) == TextToSpeech.SUCCESS
                        && tts.setSpeechRate(voiceProfile.rate) == TextToSpeech.SUCCESS
                        && tts.setPitch(voiceProfile.pitch) == TextToSpeech.SUCCESS;
                activeVoiceDescription = ttsReady ? "Voz: " + selected.label() : "Voz: Android no aceptó la configuración";
                return;
            }
        } catch (RuntimeException unavailable) { activeVoiceDescription = "Voz: no se pudo aplicar la configuración"; }
    }

    public synchronized void shutdown() {
        closed = true;
        mesaInvestigacion.forgetRecentVisual();
        dibujo.clearDrawingReference();
        salve.sketch.Sketches.clearTemporaryPreviews();
        conversationSession.close();
        activePhoto = null;
        photoListener = null;
        conversationForeground = false;
        liveVoiceChannel.cancel();
        pendingTone=null;
        activeUtteranceOwner = null;
        sensores.detenerSesion();
        avatarDesignTool.close();
        cancelTypedSpeechMonitor();
        voiceTurnGate.close();
        activeUtterance = null;
        AvatarMotionController.Session session = avatarSession;
        avatarSession = null;
        if (session != null) AvatarMotionController.get().closeSession(session);
        cerebelo.cancelarHabilidad();
        cancelarPasoRutina();
        conversationExecutor.shutdownNow();
        cloudExecutor.shutdownNow();
        lectura.close();
        speechRouteHandler.removeCallbacks(carFocusCheck);
        releaseCarSpeechFocus();
        salve.core.voice.NeuralVoice.removeChangeListener(neuralVoiceChanged);
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
    }


    private void responderYRegistrarCalidad(String entrada, String respuesta,
                                            TurnQualityAssessment assessment, AvatarMotionProtocol.Result motion,
                                            boolean entradaPorVoz) {
        hablarPreparado(respuesta, motion);
        salve.core.synergy.SynergyRuntime.get(context).record(assessment.passed()
                ? salve.core.synergy.SynergyCore.Event.ANSWER
                : salve.core.synergy.SynergyCore.Event.FAILED);
        mensajesEnSesion++;
        if (creatorSide()) mind().afterReplyToCreator();
        // Anticipa la siguiente intervención para medir sorpresa. En voz se omite: la latencia manda.
        mind().predictNextAsync(entrada, respuesta, entradaPorVoz || liveVoiceTurn.get() != null);
        Log.i(TAG, assessment.toMetricsLog());
        if (diario != null && !assessment.passed()) {
            diario.escribirAutoCritica(assessment.toMetricsLog());
        }
    }


     void comprobarAppAbierta(long version, String targetPackage, long deadline) {
        SkillLab.Forecast predicted = null;
        try {
            if (!mind().journal().isPaused() && salve.core.identity.IdentityManager.get(context).privateAccess())
                predicted = mind().skills().forecast(SkillLab.EFFECT, "visible");
        } catch (RuntimeException unavailable) { /* observación opcional */ }
        comprobarAppAbierta(version, targetPackage, deadline, predicted);
    }

    private void comprobarAppAbierta(long version, String targetPackage, long deadline, SkillLab.Forecast predicted) {
        if (version != routineStepVersion || routineStepCompletion == null) return;
        SalveAccessibilityService service = SalveAccessibilityService.getInstance();
        if (closed || activeRoutineEpoch != routineCancellationEpoch.get()
                || service == null || !service.isControlEnabled()) { terminarPasoRutina(version, false); return; }
        String visible = service.getActivePackageName();
        boolean reached = targetPackage.equals(visible);
        if (reached || android.os.SystemClock.elapsedRealtime() >= deadline) {
            terminarPasoRutina(version, reached);
            if (predicted != null && visible != null && !visible.isEmpty()) {
                try {
                    conversationExecutor.execute(() -> {
                        if (!closed && !mind().journal().isPaused()
                                && salve.core.identity.IdentityManager.get(context).privateAccess()) predicted.finish(reached);
                    });
                } catch (java.util.concurrent.RejectedExecutionException closing) { /* sesión cerrada */ }
            }
            return;
        }
        toolHandler.postDelayed(() -> comprobarAppAbierta(version, targetPackage, deadline, predicted), 200);
    }

     void terminarPasoRutina(long version, boolean success) {
        if (version != routineStepVersion || routineStepCompletion == null) return;
        java.util.function.Consumer<Boolean> completed = routineStepCompletion;
        routineStepCompletion = null;
        completed.accept(success && !closed && activeRoutineEpoch == routineCancellationEpoch.get());
    }

    public void cancelarPasoRutina() {
        final long revoked = routineCancellationEpoch.incrementAndGet();
        toolHandler.post(() -> {
            // A cancellation queued by an older routine cannot cancel a newly started one.
            if (activeRoutineEpoch >= revoked) return;
            long version = routineStepVersion;
            SalveAccessibilityService service = SalveAccessibilityService.getInstance();
            if (service != null) service.cancelarConfirmacion();
            terminarPasoRutina(version, false);
        });
    }




    private void anclarRealidadVisual(String original) {
        List<Bitmap> frames = VideoAnalysisManager.getInstance().getRecentFrames();
        if (frames == null || frames.isEmpty()) { hablar("Usa IA y cámara para tomar una foto y analizarla."); return; }
        Bitmap foto = frames.get(frames.size() - 1);
        String concepto = extraerConcepto(original);
        if (hipocampo != null) hipocampo.aprenderConceptoNuevo(concepto, original, foto);
        hablar("He asimilado visualmente '" + concepto + "'.");
    }


    private String extraerConcepto(String frase) {
        return REGEX_7.matcher(frase.toLowerCase()).replaceAll("").trim();
    }

    public void reiniciarContextoLLM() {
        try { conversationExecutor.execute(() -> {
            if (closed) return;
            limpiarContextoConversacional();
            deliverResponse("He reiniciado el contexto de conversación a corto plazo.",
                    AvatarMotionProtocol.parse(""), false, true, true);
        }); } catch (java.util.concurrent.RejectedExecutionException ignored) { }
    }

     void limpiarContextoConversacional() {
        salve.core.conversation.StoryMode.State story = storyState();
        salve.core.conversation.StoryMode.pause(story, System.currentTimeMillis());
        saveStory(story);
        conversationSession.clear();
        conversationSession.selectContext(story.contextStartAt);
        researchConversation.clear();
        setActivePhoto(null);
        Log.i(TAG, "Contexto conversacional de corto plazo reiniciado.");
    }


    private String checkedHistoryAnswer(String input) {
        long previous = 0, now = System.currentTimeMillis();
        for (salve.core.conversation.ChatMessage msg : conversationSession.snapshot()) {
            if (msg.getRole() == salve.core.conversation.ChatMessage.Role.ASSISTANT) previous = msg.getTimestamp();
            else now = msg.getTimestamp();
        }
        String activity = mind().actions().activity(input, previous, now);
        if (activity != null) return activity;
        boolean teach = LessonVocabulary.lesson(input);
        boolean revise = LessonVocabulary.correction(input);
        boolean translate = salve.core.text.FastText.foldWords(input).matches("^¿?(traduce|que significa)\\b.*");
        if (!teach && !revise && !translate && (LessonVocabulary.contextual(input) || !LessonVocabulary.lookup(input))) return null;
        LessonVocabulary view = memoria.vocabulary();
        if (view == null && !teach && !revise) return null;
        if (view == null) return "No pude verificar el vocabulario en el móvil. La lectura sigue pendiente o falló.";
        if (teach && !salve.core.text.FastText.foldWords(input).matches(".*\\b(guarda\\w*|recuerda\\w*|memoriz\\w*)\\b.*")) return null;
        if (revise && view.ambiguousCorrection(input))
            return "No he aplicado la corrección. Comprueba que cada término figure en el glosario actual y tenga una sola definición.";
        if (teach || view.matchesCorrection(input)) {
            if (closed || !creatorSide() || !salve.core.identity.IdentityManager.get(context).privateAccess())
                return "No puedo confirmar acceso a los recuerdos.";
            memoria.guardarRecuerdo(input, "neutro", 7,
                    teach ? Arrays.asList(LessonVocabulary.LESSON, "declaracion_directa", "hecho_usuario")
                            : Arrays.asList(LessonVocabulary.LESSON, "declaracion_directa", "hecho_usuario", view.sourceTag()));
            if (!memoria.confirmarPersistenciaPendiente()) return "No puedo confirmar que se haya guardado el cambio.";
            mind().indexNewMemoriesAsync();
            view = memoria.vocabulary();
            String summary = view == null ? null : view.answer("¿Recuerdas el vocabulario?");
            return summary == null ? "La escritura terminó pero no pude reconstruir el vocabulario." : summary;
        }
        String answer = view.gloss(input);
        if (answer == null) answer = view.answer(input);
        if (answer != null && salve.data.sync.CloudSyncManager.isPCloudConfigured(context)
                && !salve.data.sync.CloudSyncManager.memoryRestoreComplete(context))
            answer += "\nLa restauración de pCloud aún está en curso.";
        return answer;
    }

    private void responderGuardadoExplicito(String texto, String entrada, long stamp,
            salve.core.memory.EpisodeOrigin origin, boolean fictional, boolean alreadyInHistory) {
        salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(context);
        // Capture the current ticket before switching to the ordered memory executor.
        salve.core.voice.LiveVoiceChannel.Ticket ticket = liveVoiceTurn.get();
        java.util.function.BooleanSupplier gate = () -> !closed
                && (ticket == null || liveVoiceChannel.owns(ticket))
                && !cortexSeguridad.estaEnBloqueo()
                && identity.privateAccess()
                && salve.core.memory.ExplicitMemorySave.authorized(
                        identity.session(), stamp, fictional, System.currentTimeMillis());
        turnFeatureOffer.set(null);
        salve.core.memory.ExplicitMemorySave.Receipt receipt =
                memoria.guardarNotaExplicita(texto, "no evaluada", origin, gate);
        // Trace the result/UUID, never the private text. This is emitted by the
        // controller, not generated by Gemma, and is not a pCloud upload certificate.
        salve.core.trace.ExecutionTrace.note("RECIBO GUARDADO EXPLÍCITO",
                receipt.name() + " | episodio_orden=" + origin.id());
        if (receipt.confirmed()) mind().indexNewMemoriesAsync();
        if (closed || !isVoiceContextCurrent()) return;
        if (receipt.confirmed() && gate.getAsBoolean() && !alreadyInHistory) conversationSession.addUser(entrada);
        deliverResponse(receipt.message(), AvatarMotionProtocol.parse(""), true, true, false);
    }

    private String manejarBuscarTexto(IntentRecognizer.Intent intent) {
        String palabra = intent.slots.get("palabraClave");
        if (palabra != null) { List<String> res = memoria.recordarPorTexto(palabra); return res.isEmpty() ? null : "Recordé: " + res.get(res.size() - 1); }
        return null;
    }

    private String manejarBuscarEmocion(IntentRecognizer.Intent intent) {
        String emo = intent.slots.get("emocion");
        if (emo != null) { List<String> res = memoria.recordarPorEmocion(emo); return res.isEmpty() ? null : "Recuerdo emocional: " + res.get(res.size() - 1); }
        return null;
    }


    private String manejarAgregarMision(IntentRecognizer.Intent intent) {
        String m = intent.slots.get("mision");
        if (m != null) { memoria.agregarMision(m); return "Nueva misión aceptada: " + m; }
        return null;
    }

    private void ejecutarReinicioMente() {
        reiniciarContextoLLM();
    }


    // Delegados para quien llama desde fuera (la lógica vive en DrawingStudio).
    public void aprenderDibujoAMano(String nombre, List<float[]> trazos, float proporcion) { dibujo.aprenderDibujoAMano(nombre, trazos, proporcion); }
    static String origen(salve.sketch.SketchScene scene) { return DrawingStudio.origen(scene); }

    // Delegados para quien llama desde fuera (la lógica vive en ResearchDesk).
    WikipediaResearchClient researchReader(String question) { return mesaInvestigacion.researchReader(question); }

    // Delegados para quien llama desde fuera (la lógica vive en PhoneActionsDesk).
    public void ejecutarPasoRutina(String json, java.util.function.Consumer<Boolean> completed) { mesaAcciones.ejecutarPasoRutina(json, completed); }
    void prepararAccion(PendingToolAction action) { mesaAcciones.prepararAccion(action); }

    // Delegados para quien llama desde fuera (la lógica vive en CodeDesk).
    public String getReviewerModel() { return mesaCodigo.getReviewerModel(); }

    // Delegados para quien llama desde fuera (la lógica vive en PhotoDesk).
    public void identificarFoto(String id, String name, String relation, String position) { mesaFotos.identificarFoto(id, name, relation, position); }
    public void procesarImagen(String pregunta, Bitmap foto) { mesaFotos.procesarImagen(pregunta, foto); }
    public void procesarImagen(String pregunta, Bitmap foto, boolean localOnly) { mesaFotos.procesarImagen(pregunta, foto, localOnly); }
    public void procesarImagen(String pregunta, Bitmap foto, boolean localOnly,
                              String personName, String relationship, String position) { mesaFotos.procesarImagen(pregunta, foto, localOnly, personName, relationship, position); }
    /** @param objectHints lo que Bryan dice que hay («libro, tijeras, reloj»), vacío si nada; @param scene separar sus objetos */
    public void procesarImagen(String pregunta, Bitmap foto, boolean localOnly, String personName, String relationship,
                               String position, String objectHints, boolean scene) {
        mesaFotos.procesarImagen(pregunta, foto, localOnly, personName, relationship, position, objectHints, scene);
    }
    public void seleccionarFotoGuardada(String id) { mesaFotos.seleccionarFotoGuardada(id); }
}
