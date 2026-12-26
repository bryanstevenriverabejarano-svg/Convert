package salve.core;

import android.content.Context;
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
import salve.core.conversation.ConversationSession;
import salve.core.conversation.ReasoningPlan;
import salve.core.conversation.ReasoningPlanner;
import salve.core.conversation.ResponseLimiter;
import salve.core.evaluation.ConversationQualityEvaluator;
import salve.core.evaluation.TurnQualityAssessment;
import salve.core.memory.ConversationMemoryGrounding;
import salve.core.conversation.DeviceClockContext;
import salve.core.memory.MemoryWritePolicy;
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

/**
 * Fotos en la conversación: analizarlas, elegir una guardada, reconocer a quien aparece y el entorno visual.
 * Sacado de MotorConversacional para aligerarlo; usa el motor a través de {@code m}.
 */
final class PhotoDesk {
    private final MotorConversacional m;

    PhotoDesk(MotorConversacional m) { this.m = m; }

    /** The caller transfers ownership; a bounded private copy is retained as visual memory. */
    void procesarImagen(String pregunta, Bitmap foto) {
        procesarImagen(pregunta, foto, m.llm != null && m.llm.usesOwnedInference());
    }

    void procesarImagen(String pregunta, Bitmap foto, boolean localOnly) {
        procesarImagen(pregunta, foto, localOnly, "", "", "");
    }

    void procesarImagen(String pregunta, Bitmap foto, boolean localOnly,
                              String personName, String relationship, String position) {
        procesarImagen(pregunta, foto, localOnly, personName, relationship, position, "", true);
    }

    /**
     * @param objectHints lo que Bryan dice que hay en la foto (le ayuda a nombrar los objetos)
     * @param scene false en fotos que no son de cosas ni sitios (un documento, una pantalla…)
     */
    void procesarImagen(String pregunta, Bitmap foto, boolean localOnly, String personName, String relationship,
                        String position, String objectHints, boolean scene) {
        if (foto == null || foto.isRecycled()) { m.hablar("No recibí una foto válida."); return; }
        final String hints = salve.core.visual.SceneGraph.cleanHints(objectHints);
        m.goalAutonomy.userActivity();
        String entrada = pregunta == null || pregunta.trim().isEmpty() ? "Describe esta foto." : pregunta.trim();
        try {
            m.conversationExecutor.execute(() -> {
                AvatarMotionController.Session session = m.avatarSession;
                long turn = m.beginConversationTurn(entrada);
                m.avatarTurn.set(turn);
                m.goalAutonomy.beginUserTurn();
                try {
                    if (m.closed) return;
                    VisualMemoryRecord saved = m.visualMemories.capture(foto, entrada, personName, relationship, position, localOnly);
                    m.setActivePhoto(saved);
                    rememberDeclaredSelf(saved);
                    // «Esto es un mueble, dibújame uno»: analiza la geometría, aprende y dibuja.
                    m.turnSketchTag.set(null);
                    String photoSketch = m.dibujo.dibujarFoto(foto, salve.sketch.PhotoSketchRequest.parse(entrada, true));
                    if (!canAnalyzePhoto(saved) && photoSketch != null) {
                        m.conversationSession.addUser(entrada + " [Foto guardada: " + saved.id + "]");
                        m.hablar(photoSketch);
                        return;
                    }
                    if (!canAnalyzePhoto(saved)) {
                        m.conversationSession.addUser(entrada + " [Foto guardada: " + saved.id + "]");
                        m.hablar("He guardado la foto" + (saved.personName.isEmpty() ? "." : " con el nombre que confirmaste: " + saved.personName + ".")
                                + " El motor seleccionado no tiene visión disponible, así que no he analizado los píxeles. Puedes seguir hablando conmigo "
                                + "y usar los datos que has añadido; para analizar los píxeles hace falta un modelo con visión.");
                        return;
                    }
                    String visualInput = entrada + " [Foto guardada y adjunta: " + saved.id + "]";
                    m.conversationSession.addUser(visualInput);
                    ModelResult result;
                    boolean regional = photoSketch == null && salve.core.visual.VisualRegion.requested(entrada, true);
                    if (photoSketch == null && salve.core.visual.PhotoObservationQuestion.matchesAttached(entrada)) {
                        // OBSERVATION is not a memory/tool turn: give the small multimodal model the pixels
                        // and the question, not a long history that can replace the actual observation.
                        result = observe(saved, entrada);
                    } else {
                        CognitiveTurn.Outcome cognitive = m.runCognitiveTurn(visualInput,
                                "CONSULTA_VISUAL: describe sólo lo observable; los recuerdos no prueban lo que aparece en la foto."
                                        + (hints.isEmpty() ? "" : " | Bryan dice que en la foto hay: " + hints + ".")
                                        + (photoSketch == null ? "" : " | " + m.photoSketchContext),
                                null, false, m.memoria.recuperarContextoConversacional(entrada), true);
                        result = cognitive.result;
                    }
                    String respuesta = result.isSuccess() ? result.getText() : m.modelFailureMessage(result);
                    AvatarMotionProtocol.Result motion = AvatarMotionProtocol.parse("");
                    if (!result.isSuccess() && session != null) AvatarMotionController.get().error(session, turn);
                    if (result.isSuccess() && !regional) m.setActivePhoto(m.visualMemories.update(saved.withAnalysis(respuesta)));
                    m.hablarPreparado(ResponseLimiter.limit(respuesta, VoiceResponsePolicy.maxResponseChars(false)), motion);
                    // Después, con calma: los objetos, dónde está cada uno y cómo se relacionan.
                    if (result.isSuccess() && scene && !regional) mirarEscenaLuego(saved, hints);
                } catch (Exception failure) {
                    m.hablar("No pude completar el guardado o análisis de la foto. "
                            + "Revisa Fotos guardadas antes de volver a enviarla.");
                    Log.w(MotorConversacional.TAG, "Fallo del archivo visual", failure);
                } finally {
                    m.goalAutonomy.endUserTurn();
                    if (session != null) AvatarMotionController.get().endTurn(session, turn);
                    m.avatarTurn.remove();
                    m.voiceTurn.remove();
                    foto.recycle();
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            foto.recycle();
        }
    }

    /** Re-open actual pixels for each clear observation, without retrieving memories or invoking tools. */
    ModelResult observe(VisualMemoryRecord photo, String question) {
        m.estado("Miro los detalles de la foto…");
        if (salve.core.visual.VisualRegion.requested(question, true)) return observeRegion(photo, question);
        return m.verFoto(photo, salve.core.visual.PhotoObservationQuestion.prompt(question));
    }

    /** Two local-only passes at most: choose a region on the full frame, then analyze its original pixels. */
    private ModelResult observeRegion(VisualMemoryRecord photo, String question) {
        if (photo == null || m.llm == null || !m.llm.supportsVision())
            return ModelResult.failure(ModelResult.Status.UNAVAILABLE, "Necesito visión local para ampliar la foto sin enviarla a otros servicios.", 0L);
        Bitmap original = null, crop = null;
        try {
            original = m.visualMemories.loadImage(photo);
            if (original == null) return ModelResult.failure(ModelResult.Status.ERROR, "No pude abrir los píxeles originales.", 0L);
            String q = question == null ? "" : question.trim();
            if (q.length() > 900) q = q.substring(0, 900);
            salve.core.visual.VisualRegion region = salve.core.visual.VisualRegion.explicitCorner(q);
            boolean specifiedByUser = region != null;
            if (!specifiedByUser) {
                m.estado("Busco en la imagen completa qué zona conviene ampliar…");
                ModelResult selected = m.llm.generateImageRegionSelection(salve.core.visual.VisualRegion.selectionPrompt(q), original);
                if (m.closed || !m.isVoiceContextCurrent() || Thread.currentThread().isInterrupted())
                    return ModelResult.failure(ModelResult.Status.CANCELLED, "Se canceló la inspección de la foto.", 0L);
                if (selected == null) return ModelResult.failure(ModelResult.Status.ERROR, "No pude localizar una zona.", 0L);
                if (!selected.isSuccess()) return selected;
                region = salve.core.visual.VisualRegion.parse(selected.getText());
            }
            int[] box = region == null ? null : region.crop(original.getWidth(), original.getHeight());
            if (box == null) {
                ModelResult global = m.llm.generateImageResult(salve.core.visual.PhotoObservationQuestion.prompt(q), original);
                return global.isSuccess() ? global.withDisplayText("No pude localizar una zona adecuada para ampliarla; esta es mi observación general:\n" + global.getText()) : global;
            }
            crop = Bitmap.createBitmap(original, box[0], box[1], box[2], box[3]);
            m.estado("Examino el recorte de los píxeles originales…");
            ModelResult detail = m.llm.generateImageResult(salve.core.visual.VisualRegion.detailPrompt(q), crop);
            if (m.closed || !m.isVoiceContextCurrent() || Thread.currentThread().isInterrupted())
                return ModelResult.failure(ModelResult.Status.CANCELLED, "Se canceló la inspección de la foto.", 0L);
            if (!detail.isSuccess()) return detail;
            return detail.withDisplayText((specifiedByUser ? "Amplié la zona que indicaste de la imagen original (" : "Amplié una zona de la imagen original (") + region.coordinates() + "). "
                    + "No añadí píxeles ni reconstruí detalles.\n" + detail.getText());
        } catch (java.io.IOException | RuntimeException | OutOfMemoryError unavailable) {
            return ModelResult.failure(ModelResult.Status.ERROR, "No pude ampliar la imagen original de forma segura.", 0L);
        } finally {
            if (crop != null && crop != original) crop.recycle();
            if (original != null) original.recycle();
        }
    }

    /** En la cola de la conversación (no compite con ella por el modelo): mira la escena tras responder. */
    void mirarEscenaLuego(VisualMemoryRecord photo, String hints) {
        try {
            m.conversationExecutor.execute(() -> {
                try { if (!m.closed) mirarEscena(photo, hints); }
                catch (Exception failure) { Log.w(MotorConversacional.TAG, "Escena no disponible: " + failure.getClass().getSimpleName()); }
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) { }
    }

    /**
     * Mira la foto con calma: el modelo dice qué objetos ve y su caja; las relaciones se calculan con
     * geometría. Se guarda junto a la foto y como recuerdo (con vector) para poder preguntarle
     * después «¿dónde estaba la taza?». Si ya la miró, usa lo guardado. Hilo de la conversación.
     * @return la escena, o null si no pudo
     */
    salve.core.visual.SceneGraph mirarEscena(VisualMemoryRecord photo) throws java.io.IOException { return mirarEscena(photo, ""); }

    salve.core.visual.SceneGraph mirarEscena(VisualMemoryRecord photo, String hints) throws java.io.IOException {
        if (photo == null) return null;
        String cached = m.visualMemories.store.readScene(photo.id);
        if (cached != null) {
            salve.core.visual.SceneGraph known = salve.core.visual.SceneGraph.fromJson(cached);
            if (known != null) return known;
        }
        if (!canAnalyzePhoto(photo)) return null;
        m.estado("Miro la foto con calma: qué hay y dónde está cada cosa…");
        ModelResult seen = m.verFoto(photo, salve.core.visual.SceneGraph.prompt(hints));
        if (seen == null || !seen.isSuccess()) return null;
        salve.core.visual.SceneGraph scene = salve.core.visual.SceneGraph.parse(seen.getText());
        if (scene == null) return null;
        m.visualMemories.store.saveScene(photo.id, scene.json().toString());
        List<String> tags = new ArrayList<>(Arrays.asList("escena", "foto:" + photo.id));
        for (String name : scene.names()) if (tags.size() < 10) tags.add(name);
        // Con sus esquemas (soporte, contenedor…) y lo que se deduce de ellos: así lo abstracto que
        // lea después («la economía se cae») se apoya en lo que ha visto.
        String schemas = salve.core.schema.SceneSchemas.describe(scene);
        m.memoria.guardarRecuerdo(scene.summary(photo.id) + (schemas.isEmpty() ? "" : " " + schemas), "neutral", 4, tags);
        m.mind().indexNewMemoriesAsync();
        m.registrarAccion(salve.core.mind.SelfActionLog.Kind.SEE_SCENE, "una foto",
                scene.items.size() + " objetos y " + scene.relations.size() + " relaciones entre ellos");
        return scene;
    }

    /** Para el modelo cuando hay una foto en el chat: lo que se midió de ella. */
    String sceneContext(VisualMemoryRecord photo) {
        if (photo == null) return "";
        String json = m.visualMemories.store.readScene(photo.id);
        salve.core.visual.SceneGraph scene = json == null ? null : salve.core.visual.SceneGraph.fromJson(json);
        return scene == null ? "" : "ESCENA_MEDIDA (objetos de la foto; las posiciones y relaciones están calculadas, son fiables): "
                + scene.summary(photo.id) + " " + salve.core.schema.SceneSchemas.describe(scene);
    }

    boolean canAnalyzePhoto(VisualMemoryRecord photo) {
        boolean local = (m.llm != null && m.llm.usesOwnedInference()) || photo.localOnly;
        return local ? m.llm != null && m.llm.supportsVision() : true;
    }

    void seleccionarFotoGuardada(String id) {
        try { m.conversationExecutor.execute(() -> {
            if (m.closed) return;
            try {
                VisualMemoryRecord record = m.visualMemories.store.read(id);
                if (record == null) { m.hablar("No encuentro esa foto guardada."); return; }
                m.setActivePhoto(record);
                m.conversationSession.addUser("He seleccionado la foto guardada " + record.id + ": " + record.question);
                m.hablar("La foto seleccionada está en el contexto del chat. Puedes preguntarme sobre ella.");
            } catch (Exception error) { m.hablar("No pude recuperar esa foto guardada."); }
        }); } catch (java.util.concurrent.RejectedExecutionException ignored) { }
    }

    void identificarFoto(String id, String name, String relation, String position) {
        try { m.conversationExecutor.execute(() -> {
            if (m.closed) return;
            try {
                VisualMemoryRecord record = m.visualMemories.store.read(id);
                if (record == null) { m.hablar("No encuentro esa foto guardada."); return; }
                VisualMemoryRecord updated = m.visualMemories.update(record.identify(name, relation, position));
                rememberDeclaredSelf(updated);
                if (m.activePhoto != null && m.activePhoto.id.equals(id)) m.setActivePhoto(updated);
                m.conversationSession.addUser("Corrección de identidad declarada para la foto " + id + ": "
                        + updated.personName + "; relación: " + updated.relationship + "; posición: " + updated.position);
                m.hablar(name.trim().isEmpty() ? "He quitado la identidad de esa foto."
                        : "He guardado tu identificación de esa persona y actualizado su relación con la foto.");
            } catch (Exception error) { m.hablar("No pude guardar la identificación de esa foto."); }
        }); } catch (java.util.concurrent.RejectedExecutionException ignored) { }
    }

    void reconocerEntornoVisual() {
        // Ambient camera frames never become implicit cloud uploads.
        if (m.llm == null || !m.llm.usesOwnedInference()) {
            m.hablar("Usa IA y cámara para tomar una foto y confirmar su análisis con Gemini.");
            return;
        }
        List<Bitmap> frames = VideoAnalysisManager.getInstance().getRecentFrames();
        if (frames == null || frames.isEmpty()) { m.hablar("Usa IA y cámara para tomar una foto y analizarla."); return; }
        Bitmap snapshot = null;
        try {
            // The camera recycles its buffer while native model initialization may still be running.
            Bitmap frame = frames.get(frames.size() - 1);
            if (frame == null || frame.isRecycled()) throw new IllegalStateException("Frame no disponible");
            snapshot = frame.copy(Bitmap.Config.ARGB_8888, false);
            if (snapshot == null) throw new IllegalStateException("No se pudo copiar el frame");
            final Bitmap foto = snapshot;
            ModelResult result = ConversationModelRouter.generate(true, true, m.llm.supportsVision(), null,
                    () -> m.llm.generateImageResult("Nombra el objeto principal de la imagen con una sola palabra.", foto));
            String respuesta = result.isSuccess() ? "Detecto: " + result.getText() : m.modelFailureMessage(result);
            m.hablar(ResponseLimiter.limit(respuesta, VoiceResponsePolicy.maxResponseChars(false)));
        } catch (RuntimeException e) {
            Log.w(MotorConversacional.TAG, "No se pudo analizar el frame local", e);
            m.hablar("No pude analizar esa imagen. Usa IA y cámara para tomar una foto nueva.");
        } finally {
            if (snapshot != null) snapshot.recycle();
        }
    }

    void rememberDeclaredSelf(VisualMemoryRecord record) {
        if (record.identifiesUser() && m.creatorSide()) m.memoria.guardarDatoPerfil("Mi nombre es " + record.personName, "name");
    }
}
