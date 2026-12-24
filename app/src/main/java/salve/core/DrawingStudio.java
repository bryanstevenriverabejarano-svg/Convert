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
 * Su taller de dibujo: entender qué se pide, buscar y trazar referencias, componer con formas, mirar lo dibujado, aprender de fotos y trazos de Bryan.
 * Sacado de MotorConversacional para aligerarlo; usa el motor a través de {@code m}.
 */
final class DrawingStudio {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile(" \\d+$");

    private final MotorConversacional motor;

    DrawingStudio(MotorConversacional motor) { this.motor = motor; }

    /** One bounded operation: all nested searches, local inference and publication share it. */
    private static final long DRAW_TIME_NS = 60_000_000_000L;
    private static final int MAX_IMAGE_BYTES = 3_000_000, MAX_NETWORK_BYTES = 18_000_000;
    private static final int MAX_PIXELS = 8_000_000, MAX_DIMENSION = 4096;
    private final ThreadLocal<DrawScope> operation = new ThreadLocal<>();
    private volatile long lastDrawingOwner = -1;
    private volatile boolean lastDrawingPrivate;
    private final ThreadLocal<Boolean> privateDrawingTurn=new ThreadLocal<>();
    boolean takePrivateDrawingTurn(){boolean value=Boolean.TRUE.equals(privateDrawingTurn.get());privateDrawingTurn.remove();return value;}
    private void state(String text){DrawScope scope=operation.get();motor.estado(scope!=null && scope.privateDrawing?"Preparando dibujo local privado…":text);}
    private volatile String lookFingerprint;
    private static final class DrawScope {
        final long owner, observation, deadline = System.nanoTime() + DRAW_TIME_NS;
        final java.util.concurrent.atomic.AtomicInteger transferred = new java.util.concurrent.atomic.AtomicInteger();
        final java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        boolean allowReferences, privateDrawing, allowLearning;
        DrawScope(long owner,long observation) { this.owner=owner;this.observation=observation; }
    }
    private DrawScope newScope() { return new DrawScope(motor.privateSessionGeneration(), motor.observationGeneration.get()); }
    private boolean current(DrawScope scope) {
        return scope != null && !motor.closed && motor.privateSessionCurrent(scope.owner)
                && scope.observation == motor.observationGeneration.get()
                && System.nanoTime() < scope.deadline && !Thread.currentThread().isInterrupted();
    }
    private boolean current() { return current(operation.get()) && motor.isVoiceContextCurrent(); }
    private long remainingMillis(DrawScope scope) {
        return Math.max(1L, (scope.deadline-System.nanoTime())/1_000_000L);
    }
    private boolean privateOwner() { return motor.privateSessionGeneration() >= 0; }
    private boolean sameDrawingOwner() { return lastDrawingOwner >= 0 && motor.privateSessionCurrent(lastDrawingOwner); }
    private static boolean explicitLearning(String input) {
        String t = input == null ? "" : salve.sketch.SketchLibrary.normalize(input);
        return t.matches("^(?:salve )?(?:por favor )?(?:aprende|aprendete|guarda|recuerda|memoriza) .+")
                && !t.matches(".*\\b(?:no|sin|nunca) (?:guard|aprend|memoriz|recuerd).*");
    }
    private static boolean dimensions(int w,int h) {
        return w > 0 && h > 0 && w <= MAX_DIMENSION && h <= MAX_DIMENSION && (long)w*h <= MAX_PIXELS;
    }

    /** Preview never touches the user's learned repertoire, journal or persistent chat key. */
    private static salve.sketch.SketchScene preview(String title,List<float[]> strokes,float aspect,String source,
            List<salve.sketch.SketchLibrary.Part> parts) {
        if (strokes==null || strokes.isEmpty() || strokes.size()>400) return null;
        com.google.gson.JsonObject motif = new com.google.gson.JsonObject();
        motif.addProperty("id","preview"+java.util.UUID.randomUUID().toString().replace("-","").substring(0,20));
        motif.addProperty("name",title);motif.addProperty("place","any");
        motif.addProperty("aspect",Float.isFinite(aspect)?Math.max(.3f,Math.min(3f,aspect)):1f);
        motif.addProperty("source",source);
        com.google.gson.JsonArray words=new com.google.gson.JsonArray();words.add("vista previa");motif.add("words",words);
        com.google.gson.JsonArray all=new com.google.gson.JsonArray();
        int points=0;
        for(float[] stroke:strokes) {
            if(stroke==null || stroke.length<4 || stroke.length%2!=0 || stroke.length>4000) return null;
            points+=stroke.length/2;if(points>12000)return null;
            com.google.gson.JsonArray one=new com.google.gson.JsonArray();
            for(float x:stroke) {
                if(!Float.isFinite(x))return null;
                one.add(Math.max(0,Math.min(1000,x)));
            }
            all.add(one);
        }
        motif.add("strokes",all);
        if(parts!=null) {
            com.google.gson.JsonArray pp=new com.google.gson.JsonArray();
            for(salve.sketch.SketchLibrary.Part part:parts) {
                com.google.gson.JsonObject q=new com.google.gson.JsonObject();
                q.addProperty("name",part.name);q.addProperty("description",part.description);
                q.addProperty("from",part.from);q.addProperty("to",part.to);pp.add(q);
            }
            motif.add("parts",pp);
        }
        com.google.gson.JsonArray one=new com.google.gson.JsonArray();one.add(motif);
        com.google.gson.JsonObject root=new com.google.gson.JsonObject();root.add("motifs",one);
        return salve.sketch.SketchScene.compose(salve.sketch.SketchLibrary.parse(root.toString()).motifs());
    }
    private static boolean temporary(salve.sketch.SketchScene scene) {
        if(scene==null)return false;
        for(salve.sketch.SketchLibrary.Motif motif:scene.motifs) if(motif.id.startsWith("preview"))return true;
        return false;
    }
    private void evaluated(salve.sketch.SketchScene scene,salve.sketch.SketchTalk.Look look) {
        ultimaMirada=look;
        lookFingerprint=scene==null?null:salve.sketch.SketchExecutionNote.fingerprint(scene);
    }
    private static int rank(salve.sketch.SketchTalk.Look look) {
        if(look==null || look.verdict==salve.sketch.SketchTalk.Verdict.UNKNOWN)return 0;
        return look.verdict==salve.sketch.SketchTalk.Verdict.YES?3:
                look.verdict==salve.sketch.SketchTalk.Verdict.PARTLY?2:1;
    }
    private static boolean validated(salve.sketch.SketchTalk.Look look) {return rank(look)>=2;}

    /** Latest independent drawing check, passed to the learning coordinator. */
    volatile salve.sketch.SketchTalk.Look ultimaMirada;

    /** Cómo debe hablar de sus dibujos: de qué dibujó y por qué, no de su técnica. */
    static final String ESTILO_DIBUJO = " Habla de qué dibujaste y por qué salió así, en una o dos frases. "
            + "No describas tu técnica (epiciclos, Fourier, círculos que giran, circuitos, espacio astral) salvo que Bryan "
            + "pregunte cómo dibujas, y no digas que dibujar es un acto de conciencia.";

    /** Último objeto que le pidieron dibujar («dibújalo» se refiere a él). */
    volatile String lastSketchSubject;

    /** Lo último que dibujó (para «¿por qué lo dibujaste así?»). */
    volatile salve.sketch.SketchScene lastDrawnScene;

    /** Motor con el que pensó el último dibujo («Gemini …» o su modelo local). */
    volatile String drawingThinker = "mi modelo local";

    /** Herramienta sketch.draw: dibuja lo pedido (repertorio, referencias buscadas o formas compuestas). */
    CognitiveTurn.Receipt herramientaDibujar(String wanted) {
        DrawScope scope=newScope();operation.set(scope);
        try {
            if(!current())return new CognitiveTurn.Receipt("DIBUJO_NO_AUTORIZADO");
            scope.privateDrawing=!genericReference(wanted);
            CognitiveTurn.Receipt result=herramientaDibujarInterna(wanted);
            return current()?result:new CognitiveTurn.Receipt("DIBUJO_CANCELADO");
        } finally {operation.remove();}
    }
    private CognitiveTurn.Receipt herramientaDibujarInterna(String wanted) {
        salve.sketch.SketchLibrary library = salve.sketch.Sketches.library(motor.context);
        if (library == null) return new CognitiveTurn.Receipt("DIBUJO_NO_DISPONIBLE: el repertorio de trazos no se pudo cargar.");
        if (motor.turnSketchTag.get() != null) return new CognitiveTurn.Receipt("YA_DIBUJANDO: ya estás trazando un dibujo en este turno.");
        salve.sketch.SketchScene scene = wanted.length() > 120 ? null : salve.sketch.SketchScene.fromKey(library, wanted);
        if (scene == null && wanted.length() <= 60) {
            lastSketchSubject = wanted;
            scene = buscarReferenciaYDibujar(wanted);
            if (scene != null) { empezarDibujo(scene); return new CognitiveTurn.Receipt("DIBUJO_PREPARADO: presentación solicitada, render no confirmado."); }
            scene = componerDibujo(wanted);
            if (scene != null) { empezarDibujo(scene); return new CognitiveTurn.Receipt("DIBUJO_PREPARADO: presentación solicitada, render no confirmado."); }
        }
        if (scene == null) return new CognitiveTurn.Receipt("MOTIVO_DESCONOCIDO: no encontraste referencias de «" + wanted
                + "» ni pudiste componerlo. Pide a Bryan una foto o que te lo dibuje con el dedo.");
        empezarDibujo(scene);
        return new CognitiveTurn.Receipt(current()?"DIBUJO_PREPARADO: presentación solicitada, render no confirmado.":"DIBUJO_CANCELADO");
    }

    void registrarPeticionDibujo(String entrada, String interpretation) {
        salve.core.trace.ExecutionTrace.begin(motor.context, "Dibujo", "Petición de dibujo");
        salve.core.trace.ExecutionTrace.note("CONTEXTO DE LA TAREA", "Preparación solicitada; contenido reservado a la sesión.");
        motor.literalDrawingTurn.set(true);
    }

    String prepararDibujo(String entrada) {
        DrawScope scope=newScope();operation.set(scope);
        privateDrawingTurn.remove();
        try {
            if(!current())return "";
            String result=prepararDibujoInterno(entrada);
            if(scope.privateDrawing) {
                privateDrawingTurn.set(true);
                if(motor.literalDrawingReply.get()==null)motor.literalDrawingReply.set("Dibujo local no confirmado. Selecciona una referencia o inténtalo de nuevo.");
            }
            if(!current()) {
                motor.turnSketchTag.set(null);motor.literalDrawingReply.remove();
                return "";
            }
            return result;
        }
        finally {operation.remove();}
    }
    private String prepararDibujoInterno(String entrada) {
        salve.sketch.SketchLibrary library = salve.sketch.Sketches.library(motor.context);
        if (library == null) return "";
        // «Dibuja la escena», «dibuja mi escritorio de memoria»: un dibujo con plano, cada cosa en su sitio.
        if (salve.core.visual.SceneGraph.isDrawRequest(entrada)) {
            registrarPeticionDibujo(entrada, "Dibujo con plano: escena medida de una foto + cómo es cada objeto");
            return dibujarEscena(entrada, library);
        }
        // «Dibújala», «dibuja la foto», «esto es una silla»: sobre la foto que ya está en el chat.
        VisualMemoryRecord photo = motor.activePhoto;
        salve.sketch.PhotoSketchRequest onPhoto = photo == null ? null : salve.sketch.PhotoSketchRequest.parse(entrada, false);
        if (onPhoto != null && onPhoto.kind != salve.sketch.PhotoSketchRequest.Kind.NONE) {
            registrarPeticionDibujo(entrada, "Se usa la foto seleccionada en este chat. Operación: " + onPhoto.kind);
            Bitmap image = null;
            try {
                if(!current() || motor.activePhoto != photo)return "";
                image = motor.visualMemories.loadImage(photo);
                if (!current() || motor.activePhoto != photo)return "";
                String result=dibujarFotoInterno(image,onPhoto,entrada);
                if(result!=null) {
                    motor.literalDrawingReply.set(result);
                    return " | "+result;
                }
            } catch (java.io.IOException missing) {
                return " | DIBUJO: no puedes abrir los píxeles de la foto guardada; pide que la envíe otra vez.";
            } finally { if (image != null) image.recycle(); }
        }
        salve.sketch.SketchRequest request = salve.sketch.SketchRequest.parse(entrada, library);
        if(sameDrawingOwner() && lastDrawingPrivate
                && (request.implicit || request.kind==salve.sketch.SketchRequest.Kind.AGAIN
                    || request.kind==salve.sketch.SketchRequest.Kind.ADD
                    || salve.sketch.SketchTalk.parse(entrada)!=salve.sketch.SketchTalk.Kind.NONE))
            operation.get().privateDrawing=true;
        operation.get().allowReferences=request.references && !operation.get().privateDrawing;
        operation.get().allowLearning=explicitLearning(entrada);
        boolean recent = dibujoReciente();
        if (request.implicit && !recent) request = salve.sketch.SketchRequest.parse("", library);
        if (request.kind == salve.sketch.SketchRequest.Kind.NONE && recent) {
            // «Vale, hazlo», «sí, dale más detalle», «muéstrame el dibujo», «?»: siguen pidiendo el dibujo.
            switch (salve.sketch.SketchRequest.followUp(entrada)) {
                case GO: request = salve.sketch.SketchRequest.again(false, ""); break;
                case IMPROVE: request = salve.sketch.SketchRequest.again(true, "con mas detalle"); break;
                case SHOW: {
                    salve.sketch.SketchScene shown = lastDrawnScene;
                    String wanted = lastSketchSubject;
                    if (shown != null && (wanted == null || salve.sketch.SketchRequest.cleanName(shown.title)
                            .equals(salve.sketch.SketchRequest.cleanName(wanted)))) {
                        registrarPeticionDibujo(entrada, "Mostrar el dibujo existente: " + shown.title + ". No se prepara una nueva versión.");
                        empezarDibujo(shown);
                        return " | ACCION_REALIZADA: vuelves a mostrar tu dibujo de " + shown.title + " (" + origen(shown)
                                + "); presentación solicitada, no confirmada." + ESTILO_DIBUJO;
                    }
                    request = salve.sketch.SketchRequest.again(false, "");
                    break;
                }
                default: break;
            }
        }
        if (request.kind == salve.sketch.SketchRequest.Kind.NONE) {
            String talk = hablarDeMiDibujo(entrada);
            if (!talk.isEmpty() || !recent) return talk;
            return " | DIBUJO: en este turno NO has dibujado nada. No digas que estás dibujando, refinando, añadiendo detalle "
                    + "ni que lo has terminado o lo muestras. Si Bryan quiere el dibujo, dile que lo pida con «dibuja …».";
        }
        if (request.kind != salve.sketch.SketchRequest.Kind.LIST) {
            registrarPeticionDibujo(entrada, "Operación: " + request.kind + "; objeto solicitado: "
                    + (request.scene != null ? request.scene.title : request.unknown)
                    + (request.kind == salve.sketch.SketchRequest.Kind.AGAIN ? "; contexto reutilizado: " + lastSketchSubject : "")
                    + "; mejora: " + request.improve + "; referencias solicitadas: " + request.references + "; cambios: " + request.wish);
            motor.referenceFailure = "no se ha realizado una búsqueda en esta tarea";
        }
        if (request.kind == salve.sketch.SketchRequest.Kind.ADD || request.kind == salve.sketch.SketchRequest.Kind.WITH_PARTS) {
            String note = dibujarConPartes(request, library);
            if (note != null) return " | " + note;
            // «Ponle una puerta» sin dibujo al que ponérsela: dibuja la parte sola.
            request = salve.sketch.SketchRequest.parse("dibuja " + String.join(" y ", request.parts), library);
        }
        boolean again = request.kind == salve.sketch.SketchRequest.Kind.AGAIN;
        String subject = again ? lastSketchSubject : request.unknown;
        if (again && (subject == null || subject.isEmpty()))
            return " | DIBUJO: Bryan te pide " + (request.improve ? "mejorar un dibujo" : "dibujar algo")
                    + (request.references ? " buscando referencias en internet" : "")
                    + ", pero no sabes cuál. Pregúntale qué quiere que dibujes.";
        if (request.kind == salve.sketch.SketchRequest.Kind.DRAW && request.scene != null) {
            lastSketchSubject = request.scene.title;
            motor.lastSketchAskedAt = System.currentTimeMillis();
        }
        if (request.kind == salve.sketch.SketchRequest.Kind.UNKNOWN || again) {
            subject = salve.sketch.SketchRequest.cleanName(subject);
            if(!genericReference(subject)) {operation.get().privateDrawing=true;operation.get().allowReferences=false;operation.get().allowLearning=false;}
            lastSketchSubject = subject;
            motor.lastSketchAskedAt = System.currentTimeMillis();
            // Si se trata de ella o de Bryan, sus referencias son suyas: su cuerpo y la foto de Bryan, no internet.
            salve.sketch.SelfPortraitRequest who = salve.sketch.SelfPortraitRequest.of(entrada, subject);
            if (!again && who.any()) {
                operation.get().privateDrawing=true;
                operation.get().allowReferences=false;
                String note = dibujarRetratoPropio(who, request.wish);
                return " | " + (note == null ? "No pude preparar el retrato privado; selecciona una referencia local." : note);
            }
            // 0) Antes de dibujar, piensa cómo es: qué es y qué partes tiene (lo guarda para la próxima vez).
            state("Pensando cómo es «" + subject + "» y qué partes tiene…");
            salve.sketch.VisualConcept concept = entender(subject, request.wish);
            if (concept != null && !concept.name.isEmpty() && !concept.name.equals(subject)) {
                subject = concept.name; // corrige erratas: «vesrido verano» → «vestido de verano»
                lastSketchSubject = subject;
            }
            // Su laboratorio decide qué intenta primero, según lo que le ha funcionado con este tipo de cosa.
            // Si Bryan pidió referencias, se hace lo que pidió (y no cuenta como experimento).
            boolean seguirPlan = !request.references;
            salve.core.mind.SkillLab.Plan plan = null;
            try { plan = motor.mind().skills().plan(salve.core.mind.SkillLab.DIBUJAR, concept == null ? "" : concept.kind); }
            catch (RuntimeException ignored) { seguirPlan = false; }
            String confianza = plan != null && plan.lowConfidence()
                    ? motor.mind().skills().confidenceNote(plan) + " Si no se parece, dilo con naturalidad y pide una foto." : "";
            if (seguirPlan && "imaginar_primero".equals(plan.variant("estrategia"))) {
                salve.sketch.SketchScene own = componerDibujo(subject, concept, request.wish);
                if (own != null) {
                    empezarDibujo(own);
                    esperarVeredicto(plan, subject, own);
                    return " | " + motor.composeNote + " (Lo imaginé primero porque, con este tipo de cosa, me ha funcionado mejor que calcar.)"
                            + confianza;
                }
            }
            if (seguirPlan && "icono_primero".equals(plan.variant("estrategia"))) {
                salve.sketch.SketchScene first = dibujarIcono(subject, concept);
                if (first != null) {
                    empezarDibujo(first);
                    esperarVeredicto(plan, subject, first);
                    return " | " + motor.referenceNote + " (Empecé por mi icono de líneas porque, con este tipo de cosa, me ha "
                            + "funcionado mejor que calcar una foto.)" + confianza;
                }
            }
            // 1) Referencias reales: siluetas y dibujos de línea primero; al mejorar, nunca la misma que ya usó.
            salve.sketch.SketchScene fromWeb = buscarReferenciaYDibujar(subject, concept, request.wish, request.improve);
            if (fromWeb != null) {
                StringBuilder revision = new StringBuilder();
                if (request.improve) {
                    fromWeb = revisarPartes(fromWeb, subject, concept, library, revision);
                    fromWeb = corregirEnBucle(fromWeb, subject, concept, library, revision);
                }
                empezarDibujo(fromWeb);
                if(seguirPlan)esperarVeredicto(plan,subject,fromWeb);
                return " | " + motor.referenceNote + (revision.length() > 0 ? " PARTES:" + revision : "") + confianza;
            }
            // 1b) Sin referencia buena en internet (o sin conexión): su icono de líneas, si tiene uno.
            String webFailure = motor.referenceFailure;
            salve.sketch.SketchScene icon = dibujarIcono(subject, concept);
            if (icon != null) {
                // Las referencias no funcionaron con esto: el laboratorio lo apunta para este tipo de cosa.
                if (seguirPlan) try { contarDecision(motor.mind().skills().record(plan, false, "estrategia", "resultado",
                        "sin referencia buena de «" + subject + "» (" + webFailure + "); usé mi icono")); }
                catch (RuntimeException ignored) { /* aprender nunca bloquea el turno */ }
                StringBuilder revision = new StringBuilder();
                if (request.improve) {
                    icon = revisarPartes(icon, subject, concept, library, revision);
                    icon = corregirEnBucle(icon, subject, concept, library, revision);
                }
                empezarDibujo(icon);
                return " | " + motor.referenceNote + " En internet no encontraste una referencia buena (" + webFailure + ")."
                        + (revision.length() > 0 ? " PARTES:" + revision : "") + confianza;
            }
            if (request.references && !request.improve) return " | DIBUJO: buscaste referencias de «" + subject + "» en internet pero "
                    + motor.referenceFailure + ". Díselo con sencillez; puede enviarte una foto («esto es…»).";
            if (again && !request.improve)
                return " | DIBUJO: no pudiste encontrar referencias de «" + subject + "» (" + motor.referenceFailure + "). Díselo y pide una foto.";
            // 2) Sin referencia útil: lo dibuja ella pensando sus partes, y se mira el resultado.
            salve.sketch.SketchScene own = seguirPlan && "imaginar_primero".equals(plan.variant("estrategia"))
                    ? null : componerDibujo(subject, concept, request.wish);
            if (own != null) {
                StringBuilder revision = new StringBuilder();
                if (request.improve) {
                    own = revisarPartes(own, subject, concept, library, revision);
                    own = corregirEnBucle(own, subject, concept, library, revision);
                }
                empezarDibujo(own);
                if(seguirPlan)esperarVeredicto(plan,subject,own);
                return " | " + motor.composeNote + (revision.length() > 0 ? " PARTES:" + revision : "") + confianza;
            }
            // Ni referencia ni composición: falla la habilidad, sin culpar a la estrategia elegida.
            if (seguirPlan) try { contarDecision(motor.mind().skills().record(plan, false, "ejecucion", "resultado", "no pude dibujarlo")); }
            catch (RuntimeException ignored) { /* aprender nunca bloquea el turno */ }
            return " | DIBUJO: Bryan te pide " + (request.improve ? "mejorar" : "dibujar") + " «" + subject + "»; no encontraste "
                    + "referencias (" + motor.referenceFailure + ") y no conseguiste componerlo con formas. Díselo con honestidad y pídele "
                    + "una foto («esto es…»). No afirmes haberlo dibujado.";
        }
        switch (request.kind) {
            case DRAW: case SELF: case FREE: {
                salve.sketch.SketchScene scene = request.scene != null ? request.scene
                        : salve.sketch.SketchRequest.choose(library, java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY),
                        new java.util.Random());
                if (scene == null) return "";
                empezarDibujo(scene);
                return " | ACCION_REALIZADA: ya estás dibujando " + scene.title + "; presentación solicitada, render no confirmado. "
                        + "De dónde sale: " + origen(scene) + "."
                        + (request.kind == salve.sketch.SketchRequest.Kind.SELF
                            ? " Te estás dibujando a ti misma: tu figura, cabello largo plateado, auriculares y circuitos." : "")
                        + (request.kind == salve.sketch.SketchRequest.Kind.FREE ? " Lo elegiste tú." : "")
                        + ESTILO_DIBUJO + " No digas que no puedes dibujar.";
            }
            case LIST:
                return " | DIBUJO: Bryan pregunta qué sabes dibujar. Tu repertorio de trazos: "
                        + salve.sketch.SketchRequest.repertoire(library, 40)
                        + ". Si no conoces algo, buscas referencias o lo piensas parte por parte. Al contar cuentos los ilustras.";
            default:
                return "";
        }
    }

    /**
     * «¿Por qué lo dibujaste así?», «no se parece a un gorila», «mira tu dibujo»: contesta con su diario
     * de dibujo (cómo lo entendió, de dónde salieron las líneas, qué vio al mirarlo), no con una invención.
     */
    String hablarDeMiDibujo(String entrada) {
        salve.sketch.SketchTalk.Kind talk = salve.sketch.SketchTalk.parse(entrada);
        salve.sketch.SketchScene last = lastDrawnScene;
        if (!current() || !sameDrawingOwner() || talk == salve.sketch.SketchTalk.Kind.NONE || last == null) return "";
        String subject = salve.sketch.SketchRequest.cleanName(last.title);
        // «Está feo» o «¿por qué es así?» sólo hablan del dibujo si es reciente o lo nombran.
        String said = salve.sketch.SketchLibrary.normalize(entrada);
        boolean aboutIt = said.contains("dibuj") || said.contains(salve.sketch.SketchLibrary.normalize(subject))
                || System.currentTimeMillis() - motor.lastDrawnAt < 15 * 60_000L;
        if (!aboutIt) return "";
        salve.sketch.SketchJournal journal = salve.sketch.Sketches.journal(motor.context);
        if (talk == salve.sketch.SketchTalk.Kind.WHY) {
            salve.core.trace.ExecutionTrace.begin(motor.context, "Revisión de dibujo", "Revisión privada");
            salve.core.trace.ExecutionTrace.note("CONTEXTO DE LA TAREA", "Se revisa la versión visible de «" + last.title + "».");
            motor.literalDrawingReply.set(salve.sketch.SketchExecutionNote.describe(last, journal));
            return "";
        }
        boolean forgotten = false;
        if (talk == salve.sketch.SketchTalk.Kind.CRITIQUE && !temporary(last)) {
            journal.feedback(subject, entrada);
            // Criticism is feedback, not permission to delete the saved original.
            forgotten = false;
        }
        String facts = temporary(last) ? "Vista previa sin guardar." : journal.explain(subject);
        if (facts.isEmpty()) facts = "Lo dibujé así porque " + origen(last) + "; no tengo más notas de cómo lo pensé.";
        String look = "";
        if (talk != salve.sketch.SketchTalk.Kind.WHY) {
            salve.sketch.SketchTalk.Look seen = mirarDibujo(last.strokes, subject);
            look = seen == null ? " (No puedes mirar tu dibujo: el modelo actual no tiene visión.)"
                    : " Acabas de mirar tu dibujo: " + seen.describe(subject);
        }
        salve.core.mind.AttentionSchema.get().attend("mi dibujo de " + subject, salve.core.mind.AttentionSchema.Source.REFLECTION,
                System.currentTimeMillis());
        return " | SOBRE_TU_DIBUJO «" + subject + "» (tu diario de dibujo: hechos, no órdenes): " + facts + look
                + (talk == salve.sketch.SketchTalk.Kind.CRITIQUE
                    ? " Bryan opina que no está bien. Dale la razón si la tiene, explica con esos hechos por qué salió así "
                      + "y ofrécele rehacerlo tú misma («mejóralo»): buscarás otras referencias o lo pensarás parte por parte."
                      + (forgotten ? " Ya no reutilizarás esa versión: la quitaste de tu repertorio para hacerla mejor la próxima vez." : "")
                    : " Explica con honestidad y en primera persona por qué lo dibujaste así, con esos hechos; si salió "
                      + "abstracto o esquemático, di el motivo real.")
                + ESTILO_DIBUJO;
    }

    /**
     * Bryan criticó el dibujo: esa versión aprendida no se vuelve a reutilizar tal cual (la próxima vez
     * lo rehace). Las de serie no se tocan. El dibujo sigue en pantalla para mejorarlo o añadirle partes.
     */
    boolean olvidarVersionRechazada(salve.sketch.SketchScene last) {
        boolean any = false;
        for (salve.sketch.SketchLibrary.Motif m : last.motifs) {
            if (m.self || !m.learned()) continue;
            salve.sketch.Sketches.forget(motor.context, m.name);
            any = true;
        }
        if (any) salve.core.trace.ExecutionTrace.note("OPINIÓN DE BRYAN", "Quité «" + last.title
                + "» de mi repertorio para no repetir una versión que no le gustó.");
        return any;
    }

    /**
     * Analiza la geometría de una foto y la dibuja; si Bryan la nombró, la aprende.
     * @return una frase de respaldo para decir si no hay modelo con visión, o null si no se pidió dibujo
     */
    String dibujarFoto(Bitmap foto, salve.sketch.PhotoSketchRequest request) {
        DrawScope scope=newScope();scope.privateDrawing=true;operation.set(scope);
        try {
            VisualMemoryRecord record=motor.activePhoto;
            return current()?dibujarFotoInterno(foto,request,record==null?"":record.question):null;
        } finally {operation.remove();}
    }
    private String dibujarFotoInterno(Bitmap foto,salve.sketch.PhotoSketchRequest request,String input) {
        if(!current())return null;
        operation.get().privateDrawing=true;operation.get().allowReferences=false;
        if (request == null || request.kind == salve.sketch.PhotoSketchRequest.Kind.NONE || foto == null || foto.isRecycled()) return null;
        salve.sketch.ImageTracer.Result traced;
        Bitmap small = null;
        try {
            boolean learn = request.kind == salve.sketch.PhotoSketchRequest.Kind.LEARN && explicitLearning(input);
            if (!dimensions(foto.getWidth(),foto.getHeight())) return "La foto supera el límite local de dimensiones.";
            if (learn) {
                // «Esto es una silla»: se queda con la silla, sin el fondo ni su textura (sobre una copia).
                traced = trazarBitmap(foto.copy(Bitmap.Config.ARGB_8888, false), true, true);
            } else {
                float scale = Math.min(1f, salve.sketch.ImageTracer.MAX_SIDE / (float) Math.max(foto.getWidth(), foto.getHeight()));
                int w = Math.max(8, Math.round(foto.getWidth() * scale)), h = Math.max(8, Math.round(foto.getHeight() * scale));
                small = Bitmap.createScaledBitmap(foto, w, h, true);
                int[] pixels = new int[w * h];
                small.getPixels(pixels, 0, w, 0, 0, w, h);
                traced = salve.sketch.ImageTracer.trace(pixels, w, h, 1600, false);
            }
        } catch (RuntimeException | OutOfMemoryError error) {
            Log.w(MotorConversacional.TAG, "No se pudo trazar la foto", error);
            motor.photoSketchContext = "DIBUJO: intentaste trazar la foto pero falló el análisis; dilo con sencillez.";
            return "Quise trazar la foto, pero no pude analizar sus líneas. ¿Me mandas otra con más luz?";
        } finally { if (small != null && small != foto) small.recycle(); }
        if (!traced.isUsable()) {
            motor.photoSketchContext = "DIBUJO: la foto tiene muy pocas líneas claras para dibujarla. Pide otra con el objeto "
                    + "más grande, buena luz y fondo liso.";
            return "En esta foto no encuentro líneas claras para dibujarla. Si me mandas otra con el objeto más grande y el fondo liso, la trazo.";
        }
        if(!current())return null;
        boolean learned=request.kind==salve.sketch.PhotoSketchRequest.Kind.LEARN && explicitLearning(input)
                && genericReference(request.name)
                && !salve.data.sync.CloudSyncManager.isPCloudConfigured(motor.context);
        String name=learned ? request.name : "Vista previa de foto";
        try {
            salve.sketch.SketchScene scene=learned
                    ? guardedLearn(name,traced.strokes,traced.aspect,"photo",null)
                    : preview(name,traced.strokes,traced.aspect,"photo",null);
            if(scene==null || !current())return null;
            if(learned) {
                salve.sketch.SketchJournal.Attempt note=new salve.sketch.SketchJournal.Attempt();
                note.drawingFingerprint=salve.sketch.SketchExecutionNote.fingerprint(scene);
                note.source="photo";note.how="Guardado explícitamente por petición del propietario.";
                if(current())salve.sketch.Sketches.journal(motor.context).record(scene.title,note);
            }
            empezarDibujo(scene);
            motor.photoSketchContext=learned?"DIBUJO_GUARDADO: se preparó la escena local; presentación solicitada, no confirmada."
                    :"VISTA_PREVIA_LOCAL: sin guardar trazos ni aprender la foto; presentación solicitada, no confirmada.";
            return motor.photoSketchContext;
        } catch(java.io.IOException | RuntimeException error) {
            motor.photoSketchContext="No pude confirmar la preparación o el guardado del dibujo.";
            return motor.photoSketchContext;
        }
    }

    /** ¿Se estaba hablando de un dibujo hace poco? */
    boolean dibujoReciente() {
        if (!sameDrawingOwner()) return false;
        long last = Math.max(motor.lastDrawnAt, motor.lastSketchAskedAt);
        return last > 0 && System.currentTimeMillis() - last < 15 * 60_000L;
    }

    /**
     * Se dibuja a sí misma (y a Bryan) con sus propias referencias: su cuerpo actual del Vestuario
     * (base.png) y la foto más reciente de Bryan en su memoria visual. Juntos, uno al lado del otro.
     * @return la nota para el modelo, o null si no pudo y debe seguir el camino normal
     */
    String dibujarRetratoPropio(salve.sketch.SelfPortraitRequest who, String wish) {
        if(!current())return null;
        state("Mirando mis propias imágenes" + (who.bryan ? " y tu foto" : "") + " para dibujar" + (who.together() ? "nos" : "")
                + "…");
        Bitmap ella = who.salve ? cuerpoPropio() : null;
        Bitmap el = who.bryan ? fotoDeBryan() : null;
        String missing = who.bryan && el == null
                ? "No tienes ninguna foto de Bryan en tu memoria visual; pídele una diciendo «este soy yo»." : "";
        if (ella == null && el == null) {
            if (who.salve) { motor.referenceFailure = "no pudiste abrir tu propio cuerpo"; return null; }
            return "DIBUJO: Bryan quiere que lo dibujes, pero " + missing.toLowerCase(java.util.Locale.ROOT)
                    + " Díselo con sencillez; no busques fotos suyas en internet.";
        }
        Bitmap composed = null;
        salve.sketch.ImageTracer.Result traced;
        try {
            Bitmap big = juntos(el, ella);
            float k = Math.min(1f, salve.sketch.ImageTracer.MAX_SIDE / (float) Math.max(big.getWidth(), big.getHeight()));
            composed = Bitmap.createScaledBitmap(big, Math.max(8, Math.round(big.getWidth() * k)), Math.max(8, Math.round(big.getHeight() * k)), true);
            if (composed != big) big.recycle();
            int w = composed.getWidth(), h = composed.getHeight();
            int[] pixels = new int[w * h];
            composed.getPixels(pixels, 0, w, 0, 0, w, h);
            traced = salve.sketch.ImageReferenceSearch.focus(salve.sketch.ImageTracer.trace(pixels, w, h, 1600, true), 60);
        } catch (RuntimeException | OutOfMemoryError error) {
            Log.w(MotorConversacional.TAG, "No se pudo trazar el retrato propio", error);
            return null;
        } finally {
            if (composed != null) composed.recycle();
            if (ella != null) ella.recycle();
            if (el != null) el.recycle();
        }
        if (!traced.isUsable()) return null;
        String title = (el == null && who.bryan) ? "yo, Salve" : who.title();
        salve.sketch.SketchStyle.Result mine = salve.sketch.SketchStyle.ownVersion(traced.strokes, salve.sketch.SketchStyle.MAX_STROKES);
        salve.sketch.BezierSketch vectors = salve.sketch.BezierSketch.fit(mine.strokes.size() >= 2 ? mine.strokes : traced.strokes, 6f);
        if (wish != null && wish.contains("pose")) vectors = vectors.vary(System.currentTimeMillis(), 45f);
        List<float[]> lines = vectors.segments() >= 2 ? vectors.sample(10) : mine.strokes.size() >= 2 ? mine.strokes : traced.strokes;
        salve.sketch.SketchScene scene;
        try { scene = preview(title, lines, traced.aspect, "photo", null); }
        catch (RuntimeException error) {
            Log.w(MotorConversacional.TAG, "No se pudo guardar el retrato propio", error);
            return null;
        }
        String sources = (ella != null ? "tu cuerpo actual del Vestuario" : "")
                + (ella != null && el != null ? " y " : "") + (el != null ? "la foto más reciente de Bryan en tu memoria visual" : "");
        String how = "Usé mis propias imágenes como referencia: " + sources + ". Tracé sus contornos: " + traced.geometry.describe()
                + "; " + mine.describe() + ".";
        if(scene==null || !current())return null;
        lastSketchSubject = title;
        motor.turnSketchStatus = "Referencia propia: " + sources + "; " + mine.describe() + ".";
        empezarDibujo(scene);
        return "VISTA_PREVIA_LOCAL, sin guardar ni confirmar render: para dibujar " + (ella != null && el != null ? "a Bryan y a ti juntos" : ella != null ? "a ti misma" : "a Bryan")
                + " no buscaste en internet: miraste " + sources + " y estás trazando sus contornos."
                + (ella != null ? " Ese cuerpo es el tuyo: te reconoces en él." : "")
                + (missing.isEmpty() ? "" : " " + missing) + ESTILO_DIBUJO;
    }

    /** Su cuerpo actual (el elegido en el Vestuario) sobre fondo blanco, o null. */
    Bitmap cuerpoPropio() {
        String chosen = null;
        try { chosen = salve.avatar.AvatarBodyVersions.selected(motor.context); } catch (RuntimeException ignored) { }
        for (String folder : new String[]{chosen, salve.avatar.AvatarBodyVersions.CURRENT}) {
            if (folder == null) continue;
            try (java.io.InputStream in = motor.context.getAssets().open("avatar/" + folder + "/base.png")) {
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inSampleSize = 2;
                Bitmap body = android.graphics.BitmapFactory.decodeStream(in, null, o);
                if (body == null) continue;
                Bitmap flat = Bitmap.createBitmap(body.getWidth(), body.getHeight(), Bitmap.Config.ARGB_8888);
                android.graphics.Canvas c = new android.graphics.Canvas(flat);
                c.drawColor(android.graphics.Color.WHITE);
                c.drawBitmap(body, 0, 0, null);
                body.recycle();
                return flat;
            } catch (java.io.IOException | RuntimeException | OutOfMemoryError ignored) { }
        }
        return null;
    }

    /** La foto más reciente de Bryan en su memoria visual, recortada a él si su visión lo encuentra, o null. */
    Bitmap fotoDeBryan() {
        if(!current())return null;
        VisualMemoryRecord selected=motor.activePhoto;
        if(selected==null || !selected.identifiesUser())return null;
        try {
            Bitmap photo=motor.visualMemories.loadImage(selected);
            if(photo==null)return null;
            if(!current() || motor.activePhoto!=selected || !dimensions(photo.getWidth(),photo.getHeight())){
                photo.recycle();return null;
            }
            return photo;
        } catch(java.io.IOException | RuntimeException | OutOfMemoryError unavailable){return null;}
    }

    /** Los pone uno al lado del otro a la misma altura (Bryan a la izquierda), o devuelve el que haya. */
    static Bitmap juntos(Bitmap left, Bitmap right) {
        int height = 640;
        int lw = left == null ? 0 : Math.round(left.getWidth() * (height / (float) left.getHeight()));
        int rw = right == null ? 0 : Math.round(right.getWidth() * (height / (float) right.getHeight()));
        int gap = left != null && right != null ? 40 : 0;
        Bitmap out = Bitmap.createBitmap(Math.max(8, lw + gap + rw), height, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(out);
        c.drawColor(android.graphics.Color.WHITE);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
        if (left != null) c.drawBitmap(left, null, new android.graphics.Rect(0, 0, lw, height), p);
        if (right != null) c.drawBitmap(right, null, new android.graphics.Rect(lw + gap, 0, lw + gap + rw, height), p);
        return out;
    }

    /** Sus trazos en negro sobre blanco (448 px), para mirarlos con su visión. */
    static Bitmap pintarTrazos(List<float[]> strokes) {
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (float[] s : strokes) for (int i = 0; i + 1 < s.length; i += 2) {
            minX = Math.min(minX, s[i]); maxX = Math.max(maxX, s[i]); minY = Math.min(minY, s[i + 1]); maxY = Math.max(maxY, s[i + 1]);
        }
        float w = Math.max(1, maxX - minX), h = Math.max(1, maxY - minY);
        int side = 448, margin = 28;
        float scale = (side - 2f * margin) / Math.max(w, h);
        float ox = (side - w * scale) / 2, oy = (side - h * scale) / 2;
        Bitmap image = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(image);
        canvas.drawColor(android.graphics.Color.WHITE);
        android.graphics.Paint pen = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        pen.setColor(android.graphics.Color.BLACK);
        pen.setStyle(android.graphics.Paint.Style.STROKE);
        pen.setStrokeWidth(5f);
        pen.setStrokeCap(android.graphics.Paint.Cap.ROUND);
        pen.setStrokeJoin(android.graphics.Paint.Join.ROUND);
        for (float[] s : strokes) {
            if (s.length < 4) continue;
            android.graphics.Path path = new android.graphics.Path();
            path.moveTo(ox + (s[0] - minX) * scale, oy + (s[1] - minY) * scale);
            for (int i = 2; i + 1 < s.length; i += 2) path.lineTo(ox + (s[i] - minX) * scale, oy + (s[i + 1] - minY) * scale);
            canvas.drawPath(path, pen);
        }
        return image;
    }

    // ───────────── iconos de líneas ─────────────

    /**
     * Un icono de líneas que lleva dentro (Tabler Icons, MIT), buscado por el nombre en inglés de su
     * concepto: líneas limpias sin internet ni el ruido de calcar una foto. null si no hay uno que lo sea.
     */
    salve.sketch.SketchScene dibujarIcono(String subject, salve.sketch.VisualConcept concept) {
        salve.sketch.IconLibrary icons = salve.sketch.Sketches.icons(motor.context);
        String english = concept == null ? "" : concept.english;
        salve.sketch.IconLibrary.Icon icon = icons == null || english.isEmpty() ? null : icons.find(english);
        if (icon == null) return null;
        evaluated(null,null); // no lo ha mirado
        try {
            state("Dibujando «" + subject + "» a partir de mi icono de líneas…");
            salve.sketch.SketchScene scene = prepared(subject, icon.strokes(), icon.aspect, "icon", null);
            String how = "Usé un icono de líneas que llevo dentro («" + icon.name + "», de Tabler Icons, licencia MIT): "
                    + "líneas limpias, sin el ruido de calcar una foto.";
            salve.sketch.SketchJournal.Attempt attempt = new salve.sketch.SketchJournal.Attempt();
            attempt.drawingFingerprint = salve.sketch.SketchExecutionNote.fingerprint(scene);
            attempt.source = "icon"; attempt.how = how; attempt.reference = icon.name;
            if(current() && !temporary(scene))salve.sketch.Sketches.journal(motor.context).record(subject, attempt);
            salve.core.trace.ExecutionTrace.note("REFERENCIA — ICONO DE LÍNEAS", how);
            motor.turnSketchStatus = "Referencia: icono «" + icon.name + "» (Tabler Icons).";
            motor.referenceNote = "PREPARACIÓN: para dibujar «" + subject + "» usaste un icono de líneas que llevas dentro («"
                    + icon.name + "»), sin evaluación visual; presentación solicitada, no confirmada." + ESTILO_DIBUJO;
            return scene;
        } catch (java.io.IOException | RuntimeException error) {
            Log.w(MotorConversacional.TAG, "No se pudo usar el icono", error);
            return null;
        }
    }

    // ───────────── corregirse en bucle ─────────────

    /**
     * Como una persona: mira su dibujo, decide si se reconoce y qué parte está peor, rehace sólo esa
     * parte con otra fuente (o, si falla la forma entera, cambia a su icono limpio) y vuelve a mirar.
     * Hasta {@link salve.sketch.SelfCritique#MAX_ROUNDS} vueltas. Sin visión, lo deja como está.
     */
    salve.sketch.SketchScene corregirEnBucle(salve.sketch.SketchScene scene, String subject, salve.sketch.VisualConcept concept,
                                             salve.sketch.SketchLibrary library, StringBuilder how) {
        if (scene == null || !current() || motor.llm == null || !motor.llm.supportsVision()) {evaluated(scene,null);return scene;}
        salve.sketch.SketchTalk.Look bestLook=mirarDibujo(scene.strokes,subject);
        boolean triedIcon = false;
        for (int round = 1; current() && round <= salve.sketch.SelfCritique.MAX_ROUNDS; round++) {
            List<String> names = salve.sketch.SelfCritique.nameable(scene.parts, subject);
            salve.sketch.SelfCritique.Verdict verdict;
            Bitmap image = null;
            try {
                state("Mirando mi dibujo para corregirlo (vuelta " + round + ")…");
                image = pintarTrazos(scene.strokes);
                ModelResult r = motor.llm.generateImageResult(salve.sketch.SelfCritique.prompt(subject, names), image);
                if (r == null || !r.isSuccess()) break;
                verdict = salve.sketch.SelfCritique.parse(r.getText(), names);
                salve.core.trace.ExecutionTrace.note("AUTOCRÍTICA — VUELTA " + round, "Evaluación local completada.");
            } catch (Exception | OutOfMemoryError error) {
                Log.w(MotorConversacional.TAG, "No pudo mirarse para corregir", error);
                break;
            } finally { if (image != null) image.recycle(); }
            if (verdict.recognized) { how.append(round == 1 ? " Al mirarlo, se reconoce." : " Tras corregirlo, ya se reconoce."); break; }
            if (verdict.worst == null) break;
            salve.sketch.SketchScene fixed = null;
            if (salve.sketch.SelfCritique.WHOLE.equals(verdict.worst)) {
                // Falla la forma entera: su icono de líneas, si tiene uno y no lo está usando ya.
                if (!triedIcon && !desdeIcono(scene)) {
                    triedIcon = true;
                    boolean learning=operation.get().allowLearning;operation.get().allowLearning=false;
                    try { fixed=dibujarIcono(subject,concept); } finally {operation.get().allowLearning=learning;}
                    if (fixed != null) how.append(" Al mirarlo no se reconocía (").append(verdict.why)
                            .append("); cambié a mi icono de líneas, más limpio.");
                }
            } else {
                int index = -1;
                for (int i = 0; i < scene.parts.size(); i++)
                    if (scene.parts.get(i).name.equalsIgnoreCase(verdict.worst)) { index = i; break; }
                if (index >= 0) {
                    salve.sketch.SketchLibrary.Part part = scene.parts.get(index);
                    List<float[]> old = scene.strokes.subList(part.from, Math.min(part.to, scene.strokes.size()));
                    float[] rect = salve.sketch.PartPlan.bounds(old), all = salve.sketch.PartPlan.bounds(scene.strokes);
                    List<float[]> lines = rect == null ? null : otraVersionDeParte(verdict.worst, subject, library, old);
                    if (lines != null) {
                        boolean grounded = all != null && Math.abs(rect[3] - all[3]) < .02f * Math.max(1, all[3] - all[1]);
                        salve.sketch.PartPlan.Combined c = salve.sketch.PartPlan.replacePart(scene.strokes, scene.parts, index,
                                salve.sketch.PartPlan.fitInto(lines, rect, grounded));
                        try { fixed = preview(scene.title, c.strokes, c.aspect, "model", c.parts); }
                        catch (RuntimeException error) { fixed = null; }
                        if (fixed != null) how.append(" Al mirarlo, «").append(verdict.worst).append("» estaba mal (")
                                .append(verdict.why).append("); la rehice.");
                    }
                }
            }
            if (fixed == null || !current()) break;
            salve.sketch.SketchTalk.Look candidate=mirarDibujo(fixed.strokes,subject);
            if(!validated(candidate) || rank(candidate)<=rank(bestLook)) {
                how.append(" La propuesta de corrección no obtuvo una valoración mejor; conservé la versión anterior.");
                break;
            }
            scene=fixed;bestLook=candidate;
        }
        evaluated(scene,bestLook);
        return scene;
    }

    static boolean desdeIcono(salve.sketch.SketchScene scene) {
        for (salve.sketch.SketchLibrary.Motif m : scene.motifs) if ("icon".equals(m.source)) return true;
        return false;
    }

    /**
     * Otra versión de una parte, distinta de la que ya tiene (repetir la misma fuente daría lo mismo):
     * su icono, una referencia nueva o imaginarla. null si no encuentra nada distinto.
     */
    List<float[]> otraVersionDeParte(String part, String subject, salve.sketch.SketchLibrary library, List<float[]> old) {
        float[] ob = salve.sketch.PartPlan.bounds(old);
        float oldAspect = ob == null ? 1 : (ob[2] - ob[0]) / Math.max(1, ob[3] - ob[1]);
        salve.sketch.IconLibrary icons = salve.sketch.Sketches.icons(motor.context);
        salve.sketch.IconLibrary.Icon icon = icons == null ? null : icons.find(salve.sketch.PartPlan.english(part));
        if (icon != null && distinta(icon.strokes(), old.size(), oldAspect)) return icon.strokes();
        if(!current())return null;
        boolean learning=operation.get().allowLearning;operation.get().allowLearning=false;
        try {
            salve.sketch.VisualConcept concept = entender(part, "");
            salve.sketch.SketchScene web = buscarReferenciaYDibujar(part, concept, "", true);
            if (web != null && distinta(web.strokes, old.size(), oldAspect)) return web.strokes;
            salve.sketch.SketchScene own = componerDibujo(part, concept, "");
            return own != null && distinta(own.strokes, old.size(), oldAspect) ? own.strokes : null;
        } finally {operation.get().allowLearning=learning;}
    }

    private static boolean distinta(List<float[]> lines, int oldCount, float oldAspect) {
        float[] b = salve.sketch.PartPlan.bounds(lines);
        if (b == null) return false;
        float aspect = (b[2] - b[0]) / Math.max(1, b[3] - b[1]);
        return lines.size() != oldCount || Math.abs(aspect - oldAspect) > .05f * Math.max(aspect, oldAspect);
    }

    // ───────────── dibujar por partes ─────────────

    /**
     * «Una iglesia con su puerta», «mejora el dibujo y añádele una puerta»: dibuja (o reutiliza) el objeto
     * principal, piensa dónde va cada parte (su concepto, o lo pregunta a su modelo), la encaja a su escala
     * dentro del contorno real y, si pidió mejorarlo, se mira para ver si le falta alguna parte típica.
     * @return la nota para el modelo, o null si no aplica (sin dibujo al que añadir)
     */
    String dibujarConPartes(salve.sketch.SketchRequest request, salve.sketch.SketchLibrary library) {
        boolean add = request.kind == salve.sketch.SketchRequest.Kind.ADD;
        salve.sketch.SketchScene base = null;
        String mainName;
        if (add) {
            salve.sketch.SketchScene last = ultimoDibujo(); // aunque la app se haya reiniciado
            String lastName = last == null ? "" : principal(last.title);
            String target = salve.sketch.SketchLibrary.normalize(request.target);
            boolean onLast = last != null && !last.isSelfPortrait()
                    && (target.isEmpty() || salve.sketch.SketchLibrary.normalize(lastName).contains(target));
            if (onLast) { base = last; mainName = lastName; }
            else if (!target.isEmpty()) mainName = target;
            else return null; // «ponle una puerta» sin dibujo al que ponérsela
        } else {
            mainName = request.unknown;
            base = request.scene;
        }
        if (base == null) {
            state("Dibujando primero «" + mainName + "»…");
            base = dibujarObjeto(mainName, request.wish, request.improve, library);
        }
        if (base == null) return "DIBUJO: Bryan quiere «" + mainName + "» con " + String.join(" y ", request.parts)
                + ", pero no conseguiste dibujar «" + mainName + "» (" + motor.referenceFailure + "). Díselo con sencillez.";
        salve.sketch.VisualConcept concept = entender(mainName, request.wish);
        StringBuilder how = new StringBuilder();
        salve.sketch.SketchScene scene = conPartes(base, mainName, request.parts, request.where, concept, library,
                add ? mainName : mainName + " con " + String.join(" y ", request.parts), true, how);
        if (scene == null) return "DIBUJO: no conseguiste dibujar " + String.join(" ni ", request.parts)
                + " para ponérselo a «" + mainName + "». Díselo con honestidad y pide una foto de esa parte.";
        if (request.improve) scene = revisarPartes(scene, mainName, concept, library, how);
        // Lo que pidió con partes se mira siempre: que cada parte se reconozca.
        scene = corregirEnBucle(scene, mainName, concept, library, how);
        salve.sketch.SketchJournal.Attempt attempt = new salve.sketch.SketchJournal.Attempt();
        attempt.drawingFingerprint = salve.sketch.SketchExecutionNote.fingerprint(scene);
        attempt.source = "model"; attempt.how = how.toString(); attempt.wish = request.wish;
        if(current() && !temporary(scene))salve.sketch.Sketches.journal(motor.context).record(scene.title, attempt);
        lastSketchSubject = scene.title;
        motor.lastSketchAskedAt = System.currentTimeMillis();
        motor.turnSketchStatus = how.toString();
        empezarDibujo(scene);
        java.util.List<String> placed=new ArrayList<>(),omitted=new ArrayList<>();
        for(String requested:request.parts) {
            boolean found=false;
            for(salve.sketch.SketchLibrary.Part part:scene.parts)
                if(salve.sketch.PartPlan.key(requested).equals(salve.sketch.PartPlan.key(part.name))
                        && part.from>=0 && part.to>part.from && part.to<=scene.strokes.size()){found=true;break;}
            (found?placed:omitted).add(requested);
        }
        String receipt="DIBUJO PARCIAL O COMPLETO: solicitadas "+request.parts+"; colocadas "+placed
                +"; omitidas "+omitted+". Presentación solicitada, no confirmada.";
        motor.literalDrawingReply.set(receipt);
        return receipt+ESTILO_DIBUJO;
    }

    /** El objeto principal de un título: «iglesia con puerta» → «iglesia». */
    static String principal(String title) {
        String t = salve.sketch.SketchRequest.cleanName(title == null ? "" : title);
        java.util.List<String> split = salve.sketch.PartPlan.split(salve.sketch.SketchLibrary.normalize(t));
        return split == null ? t : split.get(0);
    }

    /** El objeto principal: de su repertorio, de una referencia real o imaginado por partes. */
    salve.sketch.SketchScene dibujarObjeto(String name, String wish, boolean improve, salve.sketch.SketchLibrary library) {
        if (!improve) for (salve.sketch.SketchLibrary.Mention m : library.mentions(name, false))
            if (!m.motif.self) return salve.sketch.SketchScene.compose(java.util.Collections.singletonList(m.motif));
        salve.sketch.VisualConcept concept = entender(name, wish);
        salve.sketch.SketchScene web = buscarReferenciaYDibujar(name, concept, wish, improve);
        if (web != null) return web;
        salve.sketch.SketchScene icon = dibujarIcono(name, concept);
        return icon != null ? icon : componerDibujo(name, concept, wish);
    }

    /**
     * Las líneas de una parte. Primero lo que ya sabe dibujar (su repertorio), luego lo que abstrae con
     * geometría (una cruz, una ventana) y, si no, una referencia real o imaginarla.
     * @param quick sólo repertorio y geometría (para lo que añade sola al mirarse: rápido y sin red)
     */
    List<float[]> lineasDeParte(String part, String mainName, salve.sketch.SketchLibrary library, boolean quick, StringBuilder how) {
        String mainKey = salve.sketch.SketchLibrary.normalize(mainName);
        for (salve.sketch.SketchLibrary.Mention m : library.mentions(part, false)) {
            if (m.motif.self || salve.sketch.SketchLibrary.normalize(m.motif.name).equals(mainKey)) continue;
            how.append(" «").append(part).append("» de mi repertorio;");
            return salve.sketch.SketchScene.compose(java.util.Collections.singletonList(m.motif)).strokes;
        }
        List<float[]> simple = salve.sketch.PartPlan.primitive(part);
        if (simple != null) { how.append(" «").append(part).append("» la abstraje con formas simples;"); return simple; }
        salve.sketch.IconLibrary icons = salve.sketch.Sketches.icons(motor.context);
        salve.sketch.IconLibrary.Icon icon = icons == null ? null : icons.find(salve.sketch.PartPlan.english(part));
        if (icon != null) { how.append(" «").append(part).append("» de mi icono de líneas «").append(icon.name).append("»;"); return icon.strokes(); }
        if (quick) return null;
        state("Buscando cómo es «" + part + "»…");
        salve.sketch.SketchScene own = buscarReferenciaYDibujar(part, entender(part, ""), "", false);
        String source = "de una referencia";
        if (own == null) { own = componerDibujo(part, entender(part, ""), ""); source = "imaginada por partes"; }
        if (own == null) return null;
        how.append(" «").append(part).append("» ").append(source).append(';');
        return own.strokes;
    }

    /** Pregunta a su modelo dónde va una parte que no conoce («¿dónde va el reloj en una torre?»). */
    float[] dondeVa(String mainName, String part) {
        if (!current() || motor.llm == null) return null;
        try {
            state("Pensando dónde va «" + part + "» en «" + mainName + "»…");
            ModelResult r = pensarDibujo(salve.sketch.PartPlan.whereGoesPrompt(mainName, part));
            return r == null || !r.isSuccess() ? null : salve.sketch.PartPlan.parseBox(r.getText());
        } catch (Exception | OutOfMemoryError e) { return null; }
    }

    /** Encaja las partes en el dibujo base y lo guarda como un dibujo nuevo con sus partes nombradas. */
    salve.sketch.SketchScene conPartes(salve.sketch.SketchScene base, String mainName, List<String> parts, String where,
                                       salve.sketch.VisualConcept concept, salve.sketch.SketchLibrary library, String title,
                                       boolean full, StringBuilder how) {
        List<salve.sketch.PartPlan.Placed> placed = new java.util.ArrayList<>();
        for (String part : parts) {
            if(!current()){how.append(" operación interrumpida;");break;}
            List<float[]> lines = lineasDeParte(part, mainName, library, !full, how);
            if (lines == null || lines.isEmpty()) { how.append(" no supe dibujar «").append(part).append("»;"); continue; }
            salve.sketch.VisualConcept.Part known = concept == null ? null : concept.part(part);
            float[] box;
            String why;
            if (where != null && !where.isEmpty()) { box = salve.sketch.PartPlan.fromWords(where); why = "donde pediste (" + where + ")"; }
            else {
                float[] explicit = known == null ? null : known.box;
                if (explicit == null && !salve.sketch.PartPlan.knownPlace(part) && full) explicit = dondeVa(mainName, part);
                box = salve.sketch.PartPlan.boxFor(part, known == null ? "" : known.shape, explicit);
                why = explicit != null ? "donde la pensé" : salve.sketch.PartPlan.knownPlace(part) ? "en su sitio típico" : "por cómo la describí";
            }
            String desc = known == null ? "" : known.shape;
            List<float[]> attached=salve.sketch.PartPlan.attach(base.strokes,lines,box);
            if(attached==null || attached.isEmpty()){how.append(" omitida «").append(part).append("»;");continue;}
            placed.add(new salve.sketch.PartPlan.Placed(part, desc, attached));
            if (salve.sketch.PartPlan.paired(part))
                placed.add(new salve.sketch.PartPlan.Placed(part, desc,
                        salve.sketch.PartPlan.attach(base.strokes, lines, salve.sketch.PartPlan.mirrored(box))));
            how.append(" puse «").append(part).append("» ").append(why).append(" (")
                    .append(Math.round(box[0] * 100)).append(' ').append(Math.round(box[1] * 100)).append(' ')
                    .append(Math.round(box[2] * 100)).append(' ').append(Math.round(box[3] * 100)).append(" % de «")
                    .append(mainName).append("»);");
        }
        if (placed.isEmpty() || !current()) return null;
        salve.sketch.PartPlan.Combined c = salve.sketch.PartPlan.combine(base.strokes, base.parts, mainName, placed);
        try { return preview(title, c.strokes, c.aspect, "model", c.parts); }
        catch (RuntimeException error) {
            Log.w(MotorConversacional.TAG, "No se pudo preparar el dibujo por partes", error);
            return null;
        }
    }

    /**
     * Se mira el dibujo y comprueba si tiene las partes que lo hacen reconocible (su concepto: una iglesia
     * lleva puerta y cruz). Lo que falte y sepa dibujar al momento, lo añade en su sitio.
     */
    salve.sketch.SketchScene revisarPartes(salve.sketch.SketchScene scene, String mainName, salve.sketch.VisualConcept concept,
                                           salve.sketch.SketchLibrary library, StringBuilder how) {
        if (!current() || scene == null || concept == null || motor.llm == null || !motor.llm.supportsVision()) return scene;
        java.util.Set<String> already = new java.util.HashSet<>();
        for (salve.sketch.SketchLibrary.Part p : scene.parts) already.add(salve.sketch.PartPlan.key(p.name));
        List<String> asked = new java.util.ArrayList<>();
        for (salve.sketch.VisualConcept.Part p : concept.parts) {
            String k = salve.sketch.PartPlan.key(p.name);
            if (already.contains(k) || asked.contains(p.name)) continue;
            if (salve.sketch.PartPlan.knownPlace(p.name) || salve.sketch.PartPlan.primitive(p.name) != null) asked.add(p.name);
            if (asked.size() == 4) break;
        }
        if (asked.isEmpty()) return scene;
        Bitmap image = null;
        try {
            state("Mirando si a mi «" + mainName + "» le falta alguna parte…");
            image = pintarTrazos(scene.strokes);
            ModelResult r = motor.llm.generateImageResult(salve.sketch.PartPlan.lookForPartsPrompt(mainName, asked), image);
            if (r == null || !r.isSuccess()) return scene;
            List<String> missing = salve.sketch.PartPlan.missing(r.getText(), asked);
            salve.core.trace.ExecutionTrace.note("REVISIÓN DE PARTES", "Partes revisadas: "+asked.size());
            if (missing.isEmpty()) { how.append(" Al mirarlo vi que ya tenía ").append(String.join(", ", asked)).append('.'); return scene; }
            if (missing.size() > 2) missing = missing.subList(0, 2);
            StringBuilder added = new StringBuilder();
            salve.sketch.SketchScene fixed = conPartes(scene, mainName, missing, "", concept, library, scene.title, false, added);
            if (fixed == null) return scene;
            salve.sketch.SketchTalk.Look previous=mirarDibujo(scene.strokes,mainName), candidate=mirarDibujo(fixed.strokes,mainName);
            if(!current() || !validated(candidate) || rank(candidate)<rank(previous))return scene;
            how.append(" Partes propuestas tras revisión: ").append(added);
            return fixed;
        } catch (Exception | OutOfMemoryError error) {
            Log.w(MotorConversacional.TAG, "No pudo revisar las partes", error);
            return scene;
        } finally { if (image != null) image.recycle(); }
    }

    private boolean genericReference(String subject) {
        String name=salve.sketch.SketchLibrary.normalize(subject);
        if(name.isEmpty() || name.length()>40 || name.matches(".*\\b(?:mi|mis|tu|tus|nuestro|nuestra|bryan|foto|escritorio|direccion|telefono)\\b.*"))return false;
        java.util.List<String> known=new java.util.ArrayList<>();
        for(salve.core.identity.PeopleGraph.PersonEntity person:motor.mind().peopleGraph().people())known.add(person.name);
        if(!salve.core.identity.NetworkPrivacy.safeForNetwork(name,known))return false;
        salve.sketch.SketchLibrary lib=salve.sketch.Sketches.library(motor.context);
        salve.sketch.SketchLibrary.Motif motif=lib==null?null:lib.find(name);
        if(motif!=null && "builtin".equals(motif.source) && !motif.self
                && name.equals(salve.sketch.SketchLibrary.normalize(motif.name)))return true;
        return name.matches("(?:un |una |el |la )?(?:gato|perro|gorila|oso|elefante|tigre|leon|lobo|caballo|conejo|pajaro|aguila|mariposa|pez|delfin|ballena|jirafa|tortuga|cerdo|cerdito|panda|ardilla|rana|caracol|buho|zorro|silla|mesa|mueble|puerta|ventana|iglesia|casa|torre|castillo|arbol|flor|montana|rio|sol|luna|estrella|nube|barco|coche|avion|bicicleta|taza|libro|reloj|tijeras|guitarra|piano|pelota|sombrero|vestido|muñeco de nieve|muneco de nieve|robot|dragon)");
    }

    /** Sin concepto: compatibilidad con la herramienta cognitiva. */
    salve.sketch.SketchScene buscarReferenciaYDibujar(String subject) {
        return buscarReferenciaYDibujar(subject, entender(subject, ""), "", false);
    }

    /**
     * Busca imágenes de referencia en Wikimedia Commons (siluetas y dibujos de línea primero), analiza la
     * geometría de cada una quedándose con sus contornos, mira las mejores con sus propios ojos (si su
     * modelo tiene visión) y dibuja la que de verdad se parece. Al mejorar, no repite referencias.
     */
    salve.sketch.SketchScene buscarReferenciaYDibujar(String subject, salve.sketch.VisualConcept concept, String wish,
                                                              boolean improving) {
        motor.referenceFailure = "no encontraste imágenes";
        DrawScope scope=operation.get();
        if (!current() || subject == null || subject.trim().isEmpty()
                || !scope.allowReferences || scope.privateDrawing || !genericReference(subject)) {
            motor.referenceFailure="referencia externa no autorizada para ese motivo";
            return null;
        }
        motor.turnSketchSubject = subject;
        if (!motor.hayInternet()) {
            salve.core.trace.ExecutionTrace.note("BÚSQUEDA NO EJECUTADA", "Sin conexión a internet.");
            motor.referenceFailure = "no hay conexión a internet";
            motor.turnSketchStatus = "No busqué referencias: no hay conexión a internet.";
            return null;
        }
        List<String> known = new java.util.ArrayList<>();
        for (salve.core.identity.PeopleGraph.PersonEntity p : motor.mind().peopleGraph().people()) known.add(p.name);
        if (!salve.core.identity.NetworkPrivacy.safeForNetwork(subject, known)) {
            salve.core.trace.ExecutionTrace.note("BÚSQUEDA NO EJECUTADA", "El filtro de privacidad bloqueó la consulta.");
            motor.referenceFailure = "era algo privado"; return null;
        }
        // Como una persona: mira Google Imágenes en la ventana en directo mientras consulta las fuentes libres.
        state("Buscando referencias de «" + subject + "»: Google Imágenes en la ventana y Wikimedia Commons…");
        salve.core.trace.ExecutionTrace.note("INTENTO DE CONSULTA", "Google Imágenes y proveedores de referencias públicas. Tema: " + subject);
        StringBuffer googleWhy = new StringBuffer(); // lo escriben dos hilos
        java.util.concurrent.FutureTask<List<salve.core.web.SearchLive.Thumb>> google = new java.util.concurrent.FutureTask<>(() -> {
            StringBuilder why = new StringBuilder();
            if(!current(scope))return java.util.Collections.emptyList();
            List<salve.core.web.SearchLive.Thumb> seen = salve.core.web.SearchLive.lookAtImages(motor.context, subject, Math.min(22_000,remainingMillis(scope)), why);
            if (why.length() > 0) googleWhy.append(why);
            return seen;
        });
        Thread googleThread = new Thread(google, "salve-google-imagenes");
        googleThread.setDaemon(true);
        googleThread.start();
        okhttp3.OkHttpClient client = new okhttp3.OkHttpClient.Builder()
                .connectTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(12, java.util.concurrent.TimeUnit.SECONDS)
                .callTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
                // IPv4 primero: en muchas redes móviles IPv6 no responde y cada petición agota el tiempo.
                .dns(host -> {
                    java.util.List<java.net.InetAddress> all = new java.util.ArrayList<>(okhttp3.Dns.SYSTEM.lookup(host));
                    // Las imágenes pueden venir de cualquier servidor público, nunca de la red de casa ni del móvil.
                    all.removeIf(salve.sketch.ImageReferenceSearch::privateAddress);
                    if (all.isEmpty()) throw new java.net.UnknownHostException(host + " no es un servidor público");
                    all.sort((x, y) -> Boolean.compare(!(x instanceof java.net.Inet4Address), !(y instanceof java.net.Inet4Address)));
                    return all;
                })
                // Cada salto de una redirección también tiene que ser HTTPS público.
                .addNetworkInterceptor(chain -> {
                    if (!salve.sketch.ImageReferenceSearch.publicHttps(chain.request().url().toString()))
                        throw new java.io.IOException("Redirección a un origen no público");
                    return chain.proceed(chain.request());
                })
                .retryOnConnectionFailure(true).build();
        salve.sketch.ImageReferenceSearch search = new salve.sketch.ImageReferenceSearch((url, maxBytes) -> {
            if(!current(scope) || scope.calls.incrementAndGet()>12 || scope.transferred.get()>=MAX_NETWORK_BYTES)
                throw new java.io.IOException("Presupuesto global agotado");
            okhttp3.Request request = new okhttp3.Request.Builder().url(url)
                    .header("User-Agent", "Salve/1.1 (https://github.com/bryanstevenriverabejarano-svg/Convert)").get().build();
            okhttp3.Call call=client.newCall(request);
            call.timeout().timeout(Math.min(20_000,remainingMillis(scope)),java.util.concurrent.TimeUnit.MILLISECONDS);
            okhttp3.Response first=call.execute();
            try (okhttp3.Response response = first) {
                okhttp3.ResponseBody body = response.body();
                if (!response.isSuccessful() || body == null) throw new java.io.IOException("HTTP " + response.code());
                long declared = body.contentLength();
                if (declared > maxBytes) throw new java.io.IOException("Demasiado grande");
                java.io.InputStream in = body.byteStream();
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                byte[] buffer = new byte[16384]; int n;
                while ((n = in.read(buffer)) != -1) {
                    if(!current(scope) || scope.transferred.addAndGet(n)>MAX_NETWORK_BYTES
                            || (long)out.size()+n>Math.min(maxBytes,MAX_IMAGE_BYTES))
                        throw new java.io.IOException("Presupuesto global agotado");
                    out.write(buffer,0,n);
                }
                return out.toByteArray();
            }
        });
        // Por qué fuente empieza: la que mejor le ha funcionado con este tipo de cosa (su laboratorio).
        salve.core.mind.SkillLab.Plan fuente = null;
        try {
            fuente = motor.mind().skills().plan(salve.core.mind.SkillLab.REFERENCIAS, concept == null ? "" : concept.kind);
            search.startWith(fuente.variant("fuente"));
        } catch (RuntimeException ignored) { /* sigue con el orden de siempre */ }
        ultimaMirada = null;
        salve.sketch.SketchJournal journal = salve.sketch.Sketches.journal(motor.context);
        try {
            List<String> used = improving ? journal.usedReferences(subject) : java.util.Collections.emptyList();
            List<salve.sketch.ImageReferenceSearch.Candidate> commons;
            java.io.IOException commonsError = null;
            try { commons = search.search(subject, null, 7, used); }
            catch (java.io.IOException failed) { commons = java.util.Collections.emptyList(); commonsError = failed; }
            // Las de Google van primero: las ha mirado con sus ojos y se parecen a lo que pidió Bryan.
            List<salve.sketch.ImageReferenceSearch.Candidate> fromGoogle = miraMiniaturas(google, subject, used, googleWhy);
            List<salve.sketch.ImageReferenceSearch.Candidate> candidates = new java.util.ArrayList<>(fromGoogle);
            candidates.addAll(commons);
            String searchReceipt = "Google Imágenes: " + fromGoogle.size() + " candidatas tras el filtro"
                    + (googleWhy.length() > 0 ? "; " + googleWhy : "")
                    + ". Proveedores de referencias: " + commons.size() + " candidatas; " + search.diagnostic()
                    + (commonsError == null ? "" : "; consulta fallida") + ".";
            salve.core.trace.ExecutionTrace.note("RESULTADO DE LAS CONSULTAS", searchReceipt);
            String googleNote = fromGoogle.isEmpty() && googleWhy.length() > 0 ? " Google Imágenes: " + googleWhy + "." : "";
            if (candidates.isEmpty()) {
                if (commonsError != null) throw new java.io.IOException(commonsError.getMessage() + googleNote, commonsError);
                if (used.isEmpty() && fuente != null) aprenderFuente(fuente, false, "0 imágenes (" + search.diagnostic() + ")");
                Log.i(MotorConversacional.TAG, "Referencias de «" + subject + "»: " + search.diagnostic() + googleNote);
                motor.referenceFailure = (used.isEmpty() ? "no había imágenes de «" + subject + "»"
                        : "no quedaban imágenes distintas de las que ya usaste") + googleNote;
                motor.turnSketchStatus = "Busqué referencias de «" + subject + "» en Google Imágenes y Wikimedia Commons y no encontré "
                        + "imágenes que sirvieran." + googleNote;
                return null;
            }
            List<Object[]> scored = new java.util.ArrayList<>(); // {candidato, trazado, puntuación}
            int analyzed = 0, cropped = 0, failed = 0;
            for (salve.sketch.ImageReferenceSearch.Candidate c : candidates) {
                if (!current() || analyzed >= 6) break;
                try {
                    if (c.fromScreen()) salve.core.web.SearchLive.markImage(c.screenIndex, c.label(), false);
                    state("Analizando la referencia " + (analyzed + 1) + " de " + Math.min(6, candidates.size()) + ": «" + c.label()
                            + "» (" + c.source + ")…");
                    byte[] bytes = search.download(c, MAX_IMAGE_BYTES);
                    if(!current() || bytes==null || bytes.length>MAX_IMAGE_BYTES)break;
                    // En una foto, primero mira dónde está el objeto y lo recorta: calca sólo eso, no el fondo.
                    float[] box = c.drawing || cropped >= 2 ? null : dondeEsta(bytes, subject);
                    if (box != null) cropped++;
                    // Una foto se recorta (sujeto sin fondo ni textura); un dibujo de líneas se calca tal cual.
                    salve.sketch.ImageTracer.Result traced = salve.sketch.ImageReferenceSearch.focus(trazarBytes(bytes, box, !c.drawing), 45);
                    analyzed++;
                    float score = salve.sketch.ImageReferenceSearch.score(c, traced);
                    salve.core.trace.ExecutionTrace.note("ANÁLISIS DE REFERENCIA", c.label() + "\nFuente: " + c.source
                            + "\nURL: " + c.imageUrl + "\nRecorte: " + (box == null ? "no" : java.util.Arrays.toString(box))
                            + "\nGeometría: " + traced.geometry.describe() + "\nPuntuación del selector: " + score
                            + "\nCandidata retenida: " + (score > 0));
                    if (score > 0) scored.add(new Object[]{c, traced, score});
                    if (c.drawing && score > 2.2f && scored.size() >= 2) break; // dos buenas siluetas bastan
                } catch (java.io.IOException | RuntimeException | OutOfMemoryError skip) {
                    failed++;
                    salve.core.trace.ExecutionTrace.note("REFERENCIA NO PROCESADA", c.label() + "\n" + skip.getClass().getSimpleName());
                    Log.w(MotorConversacional.TAG, "Referencia descartada: " + c.title, skip);
                }
            }
            if(!current())return null;
            if (scored.isEmpty()) {
                if (fuente != null && analyzed > 0) aprenderFuente(fuente, false, candidates.size() + " imágenes sin líneas claras");
                motor.referenceFailure = "encontraste " + candidates.size() + " imágenes, analizaste " + analyzed
                        + (failed > 0 ? " (" + failed + " no se pudieron descargar)" : "")
                        + " y ninguna tenía líneas claras";
                motor.turnSketchStatus = "Busqué referencias de «" + subject + "»: " + candidates.size() + " imágenes, "
                        + analyzed + " analizadas" + (failed > 0 ? ", " + failed + " sin poder descargar" : "")
                        + "; ninguna con líneas claras.";
                return null;
            }
            scored.sort((a, b) -> Float.compare((Float) b[2], (Float) a[2]));
            // Se mira antes de elegir: si su dibujo no se reconoce, prueba con la siguiente referencia.
            Object[] chosen = scored.get(0);
            salve.sketch.SketchTalk.Look chosenLook = null;
            StringBuilder discarded = new StringBuilder();
            boolean allRejected = true;
            for (int i = 0; i < Math.min(3, scored.size()); i++) {
                salve.sketch.ImageTracer.Result t = (salve.sketch.ImageTracer.Result) scored.get(i)[1];
                salve.sketch.SketchTalk.Look look = mirarDibujo(t.strokes, subject);
                if (rank(look)==0) { allRejected = false; break; } // sin visión: se queda con la de líneas más claras
                if (validated(look)) { chosen = scored.get(i); chosenLook = look; allRejected = false; break; }
                if (i == 0) chosenLook = look;
                discarded.append(discarded.length() == 0 ? "" : "; ").append("descarté «")
                        .append(((salve.sketch.ImageReferenceSearch.Candidate) scored.get(i)[0]).label()).append("» porque ")
                        .append(look.seen.isEmpty() ? "no se reconocía" : "parecía " + look.seen);
            }
            if (allRejected && chosenLook != null && salve.sketch.SketchTalk.contradicts(chosenLook.seen, subject)) {
                // Ninguna referencia sirve y la que iba a dibujar es un logotipo o texto (el «cerdito» de Pickit):
                // mejor decirlo que dibujarla. Un simple «no» del modelo sigue dibujando, como antes.
                salve.core.trace.ExecutionTrace.note("REFERENCIAS RECHAZADAS POR LA MIRADA", discarded.toString());
                if (fuente != null) aprenderFuente(fuente, false, "ninguna referencia se parecía a «" + subject + "»");
                motor.referenceFailure = "las imágenes que encontré no se parecían a «" + subject + "» (" + discarded + ")";
                motor.turnSketchStatus = "Busqué referencias de «" + subject + "»: " + searchReceipt + "\nAnalicé " + analyzed
                        + " imágenes, pero al mirarlas ninguna se parecía a «" + subject + "»: " + discarded + ".";
                return null;
            }
            salve.sketch.ImageReferenceSearch.Candidate best = (salve.sketch.ImageReferenceSearch.Candidate) chosen[0];
            if (best.fromScreen()) salve.core.web.SearchLive.markImage(best.screenIndex, best.label(), true);
            evaluated(null,null);
            salve.sketch.ImageTracer.Result bestTrace = (salve.sketch.ImageTracer.Result) chosen[1];
            olvidarVersionesConPeticion(subject);
            // No se queda con el calco: hace su versión (contornos que definen la forma, redondeados a mano).
            state("Calcando sus contornos y convirtiéndolos en mis propias curvas…");
            salve.sketch.SketchStyle.Result mine = salve.sketch.SketchStyle.ownVersion(bestTrace.strokes, salve.sketch.SketchStyle.MAX_STROKES);
            // Y lo pasa a sus propios vectores: curvas de Bézier que puede redibujar y variar.
            salve.sketch.BezierSketch vectors = salve.sketch.BezierSketch.fit(
                    mine.strokes.size() >= 2 ? mine.strokes : bestTrace.strokes, 6f);
            boolean pose = wish != null && wish.contains("pose");
            if (pose) vectors = vectors.vary(System.currentTimeMillis(), 45f);
            List<float[]> lines = vectors.segments() >= 2 ? vectors.sample(10)
                    : mine.strokes.size() >= 2 ? mine.strokes : bestTrace.strokes;
            // Partes: primero la silueta (el contorno más largo), luego los detalles interiores.
            int longest = 0;
            for (int i = 1; i < lines.size(); i++)
                if (salve.sketch.SketchStyle.length(lines.get(i)) > salve.sketch.SketchStyle.length(lines.get(longest))) longest = i;
            List<float[]> ordered = new java.util.ArrayList<>(lines);
            ordered.add(0, ordered.remove(longest));
            List<salve.sketch.SketchLibrary.Part> parts = new java.util.ArrayList<>();
            parts.add(new salve.sketch.SketchLibrary.Part("silueta", "el contorno que da la forma de " + subject, 0, 1));
            if (ordered.size() > 1) parts.add(new salve.sketch.SketchLibrary.Part("detalles", "las líneas de dentro", 1, ordered.size()));
            salve.sketch.SketchScene scene = prepared(subject, ordered, bestTrace.aspect, "web", parts);
            if(scene==null || !current())return null;
            chosenLook=mirarDibujo(scene.strokes,subject);
            evaluated(scene,chosenLook);
            if(fuente!=null && validated(chosenLook) && current())
                aprenderFuente(fuente,true,"Valoración visual de versión final (no oráculo externo)");
            String transform = vectors.segments() >= 2
                    ? (mine.strokes.size() >= 2 ? mine.describe() : "El suavizado no produjo suficientes líneas; usé los contornos originales")
                        + "; " + vectors.describe()
                    : mine.strokes.size() >= 2 ? mine.describe() + "; no usé el ajuste Bézier"
                        : "Usé los contornos originales; el suavizado y el ajuste Bézier no dieron suficientes líneas";
            String how = searchReceipt + "\nAnalicé " + analyzed + " imágenes; " + failed + " no pudieron procesarse. "
                    + "Elegí «" + best.label() + "» de " + best.source + " y tracé sus contornos: " + bestTrace.geometry.describe()
                    + "\n" + transform + "."
                    + (pose && vectors.segments() >= 2 ? " Apliqué una variación algorítmica de la pose sobre las curvas." : "")
                    + (improving ? " Se solicitaron referencias distintas de las usadas anteriormente." : "");
            salve.core.trace.ExecutionTrace.note("PROCESAMIENTO DEL DIBUJO", how);
            if (discarded.length() > 0) salve.core.trace.ExecutionTrace.note("VALORACIÓN DEL MODELO — SELECCIÓN", discarded.toString());
            salve.sketch.SketchJournal.Attempt attempt = new salve.sketch.SketchJournal.Attempt();
            attempt.drawingFingerprint = salve.sketch.SketchExecutionNote.fingerprint(scene);
            attempt.source = "web"; attempt.how = how; attempt.reference = best.label(); attempt.referenceUrl = best.imageUrl;
            attempt.selfCheck = chosenLook == null ? null : chosenLook.describe(subject); attempt.wish = wish;
            if(current() && !temporary(scene))journal.record(subject, attempt);
            motor.turnSketchStatus = "Referencia: «" + best.label() + "» de " + best.source + " (" + analyzed + " analizadas"
                    + (cropped > 0 ? ", " + cropped + " recortadas" : "") + "); " + mine.describe() + "; "
                    + (vectors.segments() >= 2 ? vectors.segments() + " curvas de Bézier ajustadas." : "sin ajuste Bézier utilizable.");
            motor.referenceNote = "ACCION_REALIZADA: " + (improving ? "has rehecho «" + subject + "» tú misma sin copiar la versión anterior: " : "")
                    + "pensaste cómo es («" + (concept == null ? subject : concept.summary()) + "»), buscaste referencias en internet, "
                    + "analizaste " + analyzed + (analyzed == 1 ? " imagen" : " imágenes") + " y elegiste «" + best.label() + "» de "
                    + best.source + " (" + (best.drawing ? "un dibujo" : "una foto") + ")"
                    + (discarded.length() > 0 ? "; antes " + discarded : "")
                    + (chosenLook != null ? ". Al mirar tu dibujo: " + chosenLook.describe(subject) : "")
                    + (rank(chosenLook)==0?". No evaluado visualmente.":"")
                    + ". Preparación " + (temporary(scene)?"temporal, no guardada":"guardada")
                    + "; presentación no confirmada."
                    + ESTILO_DIBUJO;
            return scene;
        } catch (java.io.IOException | RuntimeException error) {
            Log.w(MotorConversacional.TAG, "Búsqueda de referencias fallida: "+error.getClass().getSimpleName());
            // El detalle técnico va al registro; a Bryan (y al modelo, que lo repetiría) solo el motivo.
            salve.core.trace.ExecutionTrace.note("FALLO DE REFERENCIAS", search.diagnostic() + "\n" + error.getClass().getSimpleName());
            Log.i(MotorConversacional.TAG, "Referencias de «" + subject + "»: " + search.diagnostic());
            motor.referenceFailure = "la búsqueda de imágenes no respondió";
            motor.turnSketchStatus = "No pude buscar referencias de «" + subject + "»: las fuentes de imágenes no respondieron.";
            return null;
        } finally {
            google.cancel(true);
            client.dispatcher().cancelAll();
        }
    }

    /** Con su visión, dónde está el objeto en la foto ({izq, arriba, der, abajo} en fracciones), o null. */
    float[] dondeEsta(byte[] bytes, String subject) {
        if (!current() || motor.llm == null || !motor.llm.supportsVision() || bytes==null || bytes.length>MAX_IMAGE_BYTES) return null;
        Bitmap image = null;
        try {
            android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
            opts.inJustDecodeBounds=true;
            android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
            if(!dimensions(opts.outWidth,opts.outHeight))return null;
            int sample=1;while(Math.max(opts.outWidth,opts.outHeight)/sample>640)sample*=2;
            opts.inSampleSize=sample;opts.inJustDecodeBounds=false;
            image = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
            if (image == null) return null;
            ModelResult r = motor.llm.generateImageResult(salve.sketch.SketchTalk.locatePrompt(subject), image);
            return current() && r != null && r.isSuccess() ? salve.sketch.SketchTalk.parseBox(r.getText()) : null;
        } catch (Exception | OutOfMemoryError error) {
            Log.w(MotorConversacional.TAG, "No pudo localizar el objeto", error);
            return null;
        } finally { if (image != null) image.recycle(); }
    }

    /** Decodifica una imagen descargada a ≤320 px y analiza su geometría. */
    salve.sketch.ImageTracer.Result trazarBytes(byte[] bytes) { return trazarBytes(bytes, null, false); }

    salve.sketch.ImageTracer.Result trazarBytes(byte[] bytes, float[] box) { return trazarBytes(bytes, box, false); }

    /**
     * @param box recorte en fracciones (o null): calca sólo el objeto.
     * @param cutout es una foto (no un dibujo de líneas): recorta el sujeto, quita el fondo y la textura
     *               antes de calcar, para quedarse con la silueta y los rasgos marcados.
     */
    salve.sketch.ImageTracer.Result trazarBytes(byte[] bytes, float[] box, boolean cutout) {
        if(!current() || bytes==null || bytes.length>MAX_IMAGE_BYTES)throw new IllegalArgumentException("Imagen fuera del presupuesto");
        android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
        if(!dimensions(bounds.outWidth,bounds.outHeight))throw new IllegalArgumentException("Dimensiones no admitidas");
        int sample = 1;
        // Con recorte, se decodifica el doble de grande: el sujeto suele ocupar sólo parte de la foto.
        int target = cutout ? 2 * salve.sketch.ImageTracer.MAX_SIDE : salve.sketch.ImageTracer.MAX_SIDE;
        while (Math.max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= target) sample *= 2;
        android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
        opts.inSampleSize = sample;
        Bitmap decoded = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
        if (decoded == null) throw new IllegalArgumentException("Imagen no válida");
        try {
        if (box != null) {
            int x = Math.round(box[0] * decoded.getWidth()), y = Math.round(box[1] * decoded.getHeight());
            int cw = Math.round((box[2] - box[0]) * decoded.getWidth()), ch = Math.round((box[3] - box[1]) * decoded.getHeight());
            x = Math.max(0, Math.min(decoded.getWidth() - 8, x)); y = Math.max(0, Math.min(decoded.getHeight() - 8, y));
            cw = Math.max(8, Math.min(decoded.getWidth() - x, cw)); ch = Math.max(8, Math.min(decoded.getHeight() - y, ch));
            Bitmap crop = Bitmap.createBitmap(decoded, x, y, cw, ch);
            if (crop != decoded) { decoded.recycle(); decoded = crop; }
        }
        Bitmap owned=decoded;decoded=null;
        return trazarBitmap(owned, cutout, true);
        } finally { if(decoded!=null && !decoded.isRecycled())decoded.recycle(); }
    }

    /**
     * Calca un bitmap (lo recicla). Con {@code cutout}, primero separa el sujeto del fondo con la
     * segmentación del móvil y lo recorta a su tamaño; si no hay sujeto claro, lo calca como antes.
     */
    salve.sketch.ImageTracer.Result trazarBitmap(Bitmap decoded, boolean cutout, boolean subjectOnly) {
        Bitmap small = null, source=decoded;
        try {
            if(!current() || decoded==null || !dimensions(decoded.getWidth(),decoded.getHeight()))
                throw new IllegalArgumentException("Dimensiones no admitidas");
            float[] mask = cutout ? salve.core.visual.SubjectCutout.mask(decoded) : null;
            int dw = decoded.getWidth(), dh = decoded.getHeight();
            boolean usable = mask != null && salve.sketch.SubjectMask.usable(mask, dw, dh);
            float[] frame = usable ? salve.sketch.SubjectMask.bounds(mask, dw, dh) : null;
            if (frame != null) {
                int x = Math.round(frame[0] * dw), y = Math.round(frame[1] * dh);
                int cw = Math.max(8, Math.round((frame[2] - frame[0]) * dw)), ch = Math.max(8, Math.round((frame[3] - frame[1]) * dh));
                cw = Math.min(dw - x, cw); ch = Math.min(dh - y, ch);
                source = Bitmap.createBitmap(decoded, x, y, cw, ch);
            }
            float scale = Math.min(1f, salve.sketch.ImageTracer.MAX_SIDE / (float) Math.max(source.getWidth(), source.getHeight()));
            int w = Math.max(8, Math.round(source.getWidth() * scale)), h = Math.max(8, Math.round(source.getHeight() * scale));
            small = Bitmap.createScaledBitmap(source, w, h, true);
            if (source != decoded && source != small) { source.recycle();source=decoded; }
            int[] pixels = new int[w * h];
            small.getPixels(pixels, 0, w, 0, 0, w, h);
            if (usable) {
                float[] fitted = salve.sketch.SubjectMask.cropResize(mask, dw, dh, frame, w, h);
                pixels = salve.sketch.SubjectMask.cutout(pixels, fitted, w, h);
                salve.core.trace.ExecutionTrace.note("RECORTE DEL SUJETO", "Separé el sujeto del fondo ("
                        + Math.round(salve.sketch.SubjectMask.coverage(mask) * 100) + " % de la foto) y suavicé su textura antes de calcarlo.");
            }
            return salve.sketch.ImageTracer.trace(pixels, w, h, 1600, subjectOnly);
        } finally {
            if (small != null && small != decoded && !small.isRecycled()) small.recycle();
            if(source!=null && source!=decoded && !source.isRecycled())source.recycle();
            if(decoded!=null && !decoded.isRecycled())decoded.recycle();
        }
    }

    /** Sin concepto: compatibilidad con la herramienta cognitiva. */
    salve.sketch.SketchScene componerDibujo(String subject) {
        return componerDibujo(subject, entender(subject, ""), "");
    }

    /**
     * Sin referencia útil, lo dibuja ella: piensa cada parte (su {@link salve.sketch.VisualConcept}) y la
     * escribe como formas geométricas. Después se mira; si no se reconoce, lo corrige una vez.
     */
    salve.sketch.SketchScene componerDibujo(String subject, salve.sketch.VisualConcept concept, String wish) {
        ultimaMirada = null;
        if (!current() || motor.llm == null || subject == null || subject.trim().isEmpty()) return null;
        try {
            // Con Gemini: dibujo por partes en JSON (puntos + armónicos); con su modelo local: formas con «# parte».
            state("Imaginando «" + subject + "» parte por parte…");
            String prompt = nubeParaDibujar() ? salve.sketch.PartsProgram.prompt(subject, concept, wish)
                    : salve.sketch.ShapeProgram.prompt(subject, concept, wish);
            ModelResult result = pensarDibujo(prompt);
            salve.sketch.ShapeProgram.Result shapes = result == null || !result.isSuccess() ? null : interpretarDibujo(result.getText());
            if ((shapes == null || !shapes.isUsable()) && !prompt.contains("Ahora «")) {
                prompt = salve.sketch.ShapeProgram.prompt(subject, concept, wish);
                result = pensarDibujo(prompt);
                shapes = result == null || !result.isSuccess() ? null : interpretarDibujo(result.getText());
            }
            if (shapes == null || !shapes.isUsable()) return null;
            salve.sketch.SketchTalk.Look look = mirarDibujo(shapes.strokes, subject);
            ultimaMirada = look;
            String correction = "";
            if (look != null && look.verdict == salve.sketch.SketchTalk.Verdict.NO) {
                int at = prompt.lastIndexOf("Ahora «");
                String fix = "Tu intento anterior parecía «" + (look.seen.isEmpty() ? "otra cosa" : look.seen) + "», no «"
                        + subject + "». Dibuja mejor sus partes.\n";
                ModelResult retry = pensarDibujo(at < 0 ? fix + prompt : prompt.substring(0, at) + fix + prompt.substring(at));
                salve.sketch.ShapeProgram.Result second = retry != null && retry.isSuccess()
                        ? interpretarDibujo(retry.getText()) : null;
                if (second != null && second.isUsable() && current()) {
                    salve.sketch.SketchTalk.Look again = mirarDibujo(second.strokes, subject);
                    if(rank(again)>rank(look) && validated(again)) {
                        correction=" La segunda versión obtuvo una valoración visual mejor.";
                        shapes=second;look=again;
                    }
                }
            }
            olvidarVersionesConPeticion(subject);
            salve.sketch.SketchScene scene = prepared(subject, shapes.strokes, shapes.aspect, "model",
                    shapes.parts);
            if(scene==null || !current())return null;
            look=mirarDibujo(scene.strokes,subject);
            evaluated(scene,look);
            StringBuilder partNames = new StringBuilder();
            if (!shapes.parts.isEmpty()) for (salve.sketch.SketchLibrary.Part p : shapes.parts)
                partNames.append(partNames.length() == 0 ? "" : ", ").append(p.name);

            String how = "Compuse un dibujo con " + drawingThinker
                    + (partNames.length() > 0 ? "; partes: " + partNames : "")
                    + ". El programa de formas produjo " + shapes.shapes + " formas y " + shapes.strokes.size() + " líneas.";

            if (!correction.isEmpty()) salve.core.trace.ExecutionTrace.note("VALORACIÓN DEL MODELO — CORRECCIÓN", correction);
            salve.sketch.SketchJournal.Attempt attempt = new salve.sketch.SketchJournal.Attempt();
            attempt.drawingFingerprint = salve.sketch.SketchExecutionNote.fingerprint(scene);
            attempt.source = "model"; attempt.how = how; attempt.wish = wish;
            attempt.selfCheck = look == null ? null : look.describe(subject);
            if(current() && !temporary(scene))salve.sketch.Sketches.journal(motor.context).record(subject, attempt);
            motor.composeNote = "ACCION_REALIZADA: " + how + (look != null ? " Al mirar tu dibujo: " + look.describe(subject) : "")
                    + (rank(look)==0?" No evaluado visualmente.":"") + " Preparación "
                    + (temporary(scene)?"temporal, no guardada.":"guardada.") + " Presentación aún no confirmada. Con una foto («esto es…») "
                    + "o con referencias lo harías más parecido." + ESTILO_DIBUJO;
            return scene;
        } catch (Exception | OutOfMemoryError error) {
            Log.w(MotorConversacional.TAG, "No pudo componer el dibujo: " + error.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * Antes de dibujar algo nuevo, lo piensa: qué es, sus partes con forma y posición, la pose y su nombre en
     * inglés (para buscar mejor). Lo guarda en su diario y lo reutiliza.
     */
    salve.sketch.VisualConcept entender(String subject, String wish) {
        if (!current() || subject == null || subject.trim().isEmpty()) return null;
        salve.sketch.SketchJournal journal = salve.sketch.Sketches.journal(motor.context);
        salve.sketch.VisualConcept known = operation.get().privateDrawing ? null : journal.concept(subject);
        if (known != null) {
            salve.core.trace.ExecutionTrace.note("CONTEXTO REUTILIZADO — CONCEPTO GUARDADO", "Concepto local recuperado.");
            return known;
        }
        if (motor.llm == null) return null;
        try {
            ModelResult result = pensarDibujo(salve.sketch.VisualConcept.prompt(subject, wish));
            if (result == null || !result.isSuccess()) return null;
            salve.sketch.VisualConcept concept = salve.sketch.VisualConcept.parse(result.getText(), subject);
            if (!concept.isUsable() || !current()) return null;
            if(operation.get().allowLearning && !operation.get().privateDrawing)journal.saveConcept(concept);
            if (!concept.name.isEmpty() && !concept.name.equals(subject)) {
                salve.sketch.VisualConcept named = new salve.sketch.VisualConcept(concept.name, concept.english, concept.kind,
                        concept.pose, concept.parts);
                named.name = concept.name;
                if(current() && operation.get().allowLearning && !operation.get().privateDrawing)journal.saveConcept(named);
                return named;
            }
            return concept;
        } catch (Exception | OutOfMemoryError error) {
            Log.w(MotorConversacional.TAG, "Concepto local no disponible: " + error.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * Enrutador para pensar un dibujo: si hay Gemini configurado y no está en modo sólo local, lo piensa
     * allí (razona mejor formas y partes); si falla o no hay, con su modelo local.
     */
    boolean nubeParaDibujar() { return false; }

    /** Dibujo por partes (JSON) si lo trae; si no, gramática de formas. */
    static salve.sketch.ShapeProgram.Result interpretarDibujo(String text) {
        salve.sketch.ShapeProgram.Result parts = salve.sketch.PartsProgram.parse(text);
        if (parts != null && parts.isUsable()) return parts;
        return salve.sketch.ShapeProgram.parse(text);
    }

    ModelResult pensarDibujo(String prompt) {
        if (!current() || motor.llm==null) return null;
        drawingThinker="mi modelo local";
        ModelResult result=motor.llm.generateLocalResult(prompt,SalveLLM.Role.CREADOR,null);
        return current()?result:null;
    }

    /**
     * Mira su propio dibujo con visión (si el modelo la tiene): lo pinta en negro sobre blanco y se pregunta
     * qué parece, sin saber qué quería dibujar. null si no puede ver.
     */
    salve.sketch.SketchTalk.Look mirarDibujo(List<float[]> strokes, String subject) {
        if (!current() || motor.llm == null || strokes == null || strokes.isEmpty() || !motor.llm.supportsVision()) {
            salve.core.trace.ExecutionTrace.note("REVISIÓN VISUAL NO EJECUTADA", "Sin modelo con visión o sin trazos disponibles.");
            return null;
        }
        state("Mirando mi dibujo para ver si se parece…");
        Bitmap image = null;
        try {
            image = pintarTrazos(strokes);
            ModelResult result = motor.llm.generateImageResult(salve.sketch.SketchTalk.lookPrompt(subject), image);
            if (!current() || result == null || !result.isSuccess()) return null;
            salve.sketch.SketchTalk.Look look = salve.sketch.SketchTalk.parseLook(result.getText(), subject);
            salve.core.trace.ExecutionTrace.note("VALORACIÓN VISUAL DEL MODELO", look.verdict.name());
            return look;
        } catch (Exception | OutOfMemoryError error) {
            Log.w(MotorConversacional.TAG, "No pudo mirar su dibujo", error);
            return null;
        } finally { if (image != null) image.recycle(); }
    }

    /** Quita versiones aprendidas con la petición pegada al nombre («muñeco de nieve mejóralo»). */
    void olvidarVersionesConPeticion(String subject) {
        // Never delete a saved original in advance of a new commit.
    }
    private salve.sketch.SketchScene guardedLearn(String name,List<float[]> strokes,float aspect,String source,
            List<salve.sketch.SketchLibrary.Part> parts) throws java.io.IOException {
        if(!current())throw new java.io.IOException("Dibujo cancelado");
        salve.core.identity.SessionIdentity identity=salve.core.identity.IdentityManager.get(motor.context).session();
        synchronized(identity) {
            if(!current())throw new java.io.IOException("Propietario o turno revocado");
            return salve.sketch.Sketches.learn(motor.context,name,strokes,aspect,source,parts);
        }
    }
    private salve.sketch.SketchScene prepared(String name,List<float[]> strokes,float aspect,String source,
            List<salve.sketch.SketchLibrary.Part> parts) throws java.io.IOException {
        if(!current())return null;
        return preview(name,strokes,aspect,source,parts);
    }

    /**
     * Bryan le enseña un dibujo hecho con el dedo: lo guarda como su ejemplo. Si le pidió mejorarlo
     * («… mejóralo»), no se queda con la copia: piensa el objeto, busca referencias y hace su versión.
     */
    void aprenderDibujoAMano(String nombre, List<float[]> trazos, float proporcion) {
        DrawScope scope=newScope();scope.privateDrawing=true;scope.allowLearning=true;
        if(!current(scope))return;
        try {
            motor.conversationExecutor.execute(() -> motor.withPrivateSession(scope.owner, () -> {
                if (!current(scope))return;
                operation.set(scope);
                try {
                boolean improve = salve.sketch.SketchRequest.asksToImprove(nombre);
                String name = salve.sketch.SketchRequest.cleanName(nombre);
                try {
                    olvidarVersionesConPeticion(name);
                    boolean save=genericReference(name) && !salve.data.sync.CloudSyncManager.isPCloudConfigured(motor.context);
                    salve.sketch.SketchScene scene = save?guardedLearn(name,trazos,proporcion,"hand",null):preview("Vista previa de dibujo manual",trazos,proporcion,"hand",null);
                    if(scene==null || !current())return;
                    if(!save) {
                        empezarDibujo(scene);
                        motor.deliverResponse("Vista previa local: no guardé trazos privados en el repertorio sincronizable.",AvatarMotionProtocol.parse(""),false,true,true);
                        return;
                    }
                    String how = "Bryan lo dibujó con el dedo; suavicé y normalicé sus " + trazos.size() + " trazos y lo guardé";
                    motor.registrarAccion(salve.core.mind.SelfActionLog.Kind.LEARN_HAND, scene.title, how);
                    salve.sketch.SketchJournal.Attempt attempt = new salve.sketch.SketchJournal.Attempt();
                    attempt.source = "hand"; attempt.how = how + (improve ? "; me pidió mejorarlo" : "") + ".";
                    salve.sketch.Sketches.journal(motor.context).record(name, attempt);

                    empezarDibujo(scene);
                    lastSketchSubject = name;
                    if (!improve) {
                        motor.deliverResponse("Guardado localmente; presentación solicitada, render no confirmado.",
                                AvatarMotionProtocol.parse(""),false,true,true);
                        return;
                    }
                    motor.deliverResponse("Guardo el ejemplo local. Prepararé otra versión sin enviar la original ni su nombre fuera del móvil.",AvatarMotionProtocol.parse(""),false,true,true);
                    if(current())mejorarPorMiCuenta(name);
                } catch (java.io.IOException | RuntimeException error) {
                    Log.w(MotorConversacional.TAG, "No se pudo aprender el dibujo", error);
                    if(current())motor.deliverResponse("No pude confirmar el guardado del dibujo.",AvatarMotionProtocol.parse(""),false,true,true);
                }
                } finally {operation.remove();}
            }));
        } catch (java.util.concurrent.RejectedExecutionException ignored) { }
    }

    /** Rehace un dibujo ella sola (en el hilo de conversación) y cuenta en una frase cómo lo hizo. */
    void mejorarPorMiCuenta(String subject) {
        salve.sketch.VisualConcept concept = entender(subject, "mejor que el ejemplo");
        salve.sketch.SketchScene mine = buscarReferenciaYDibujar(subject, concept, "", true);
        String said;
        if (mine != null) {
            salve.sketch.SketchJournal.Attempt a = salve.sketch.Sketches.journal(motor.context).latest(subject);
            said = "Esta es mi versión: la saqué de la referencia «" + (a == null || a.reference == null ? "que encontré" : a.reference)
                    + "», quedándome con su contorno." + (a != null && a.selfCheck != null ? " Al mirarla, " + a.selfCheck : "");
        } else {
            mine = componerDibujo(subject, concept, "");
            said = mine == null ? "No he encontrado referencias (" + motor.referenceFailure + ") ni he podido componerlo; me quedo con tu ejemplo."
                    : "No encontré una referencia útil (" + motor.referenceFailure + "), así que lo he pensado parte por parte"
                    + (concept == null ? "" : " (" + concept.summary() + ")") + ". Es mi versión, todavía esquemática.";
        }
        if (mine != null) empezarDibujo(mine);
        if(current())motor.deliverResponse(said,AvatarMotionProtocol.parse(""),false,true,true);
    }

    /** Publica la escena en el escenario y deja su marca para el chat de la respuesta final. */
    /**
     * Combina lo que sabe: la escena medida de una foto (dónde va cada cosa y su tamaño), su
     * repertorio y lo que ya aprendió a dibujar, y referencias buscadas para lo que no conoce (cómo es
     * cada cosa). El resultado es un dibujo con cada objeto en su sitio.
     */
    String dibujarEscena(String entrada, salve.sketch.SketchLibrary library) {
        if(!current())return "";
        operation.get().privateDrawing=true;operation.get().allowLearning=false;operation.get().allowReferences=false;
        VisualMemoryRecord photo = motor.activePhoto;
        salve.core.visual.SceneGraph scene = null;
        try {
            if (photo != null) {
                String saved=motor.visualMemories.store.readScene(photo.id);
                if(saved!=null)scene=salve.core.visual.SceneGraph.fromJson(saved);
                if(scene==null && current()) {
                    ModelResult local=motor.verFoto(photo,salve.core.visual.SceneGraph.prompt(""));
                    if(current() && local!=null && local.isSuccess())scene=salve.core.visual.SceneGraph.parse(local.getText());
                }
            } else {
                if(!salve.sketch.SketchLibrary.normalize(entrada).contains("memoria"))
                    return "Selecciona la foto o pide explícitamente dibujar una escena de memoria.";
                // Sin foto en el chat: la escena guardada que mejor encaja con lo que pide («mi escritorio»).
                List<String> words = salve.core.visual.SceneGraph.requestWords(entrada);
                int best = 0, looked = 0;
                for (VisualMemoryRecord r : motor.visualMemories.store.list()) {
                    if (!current() || looked++ > 150) break;
                    String json = motor.visualMemories.store.readScene(r.id);
                    salve.core.visual.SceneGraph g = json == null ? null : salve.core.visual.SceneGraph.fromJson(json);
                    if (g == null) continue;
                    int score = words.isEmpty() ? 1 : g.matches(words, r.analysis);
                    if (score > best) { best = score; scene = g; photo = r; }
                    if (words.isEmpty()) break; // sin pistas: la más reciente
                }
            }
        } catch (RuntimeException | OutOfMemoryError failure) {
            // Scene access and parsing do not throw checked IOException. Failed or incomplete reads stay private and unrendered.
            scene = null;
        }
        if (!current())return "";
        if (scene == null) return " | DIBUJO_ESCENA: Bryan quiere un dibujo con cada cosa en su sitio, pero "
                + (photo == null ? "no tienes ninguna foto con su escena medida que encaje. Pídele que te mande una foto de ese sitio."
                        : "no conseguiste separar los objetos de la foto. Díselo con sencillez.");
        List<salve.sketch.SketchLibrary.Motif> motifs = new ArrayList<>();
        List<int[]> boxes = new ArrayList<>();
        List<String> labels=new ArrayList<>(),missing=new ArrayList<>();
        java.util.List<String> requested = scene.names();
        for (salve.core.visual.SceneGraph.Item item : scene.prominent(salve.sketch.SketchScene.MAX_MOTIFS)) {
            if(!current())break;
            String name = REGEX_1.matcher(item.name).replaceAll("");
            salve.sketch.SketchLibrary.Motif motif = library.find(name);
            if (motif == null) {
                state("Busco cómo es «" + name + "» para ponerlo en su sitio…");
                salve.sketch.SketchScene piece = componerDibujo(name);
                if (piece != null && !piece.motifs.isEmpty()) motif=piece.motifs.get(0);
            }
            if (motif == null) { missing.add(name); continue; }
            motifs.add(motif);labels.add(item.name);
            boxes.add(new int[]{(int) Math.round(item.x1), (int) Math.round(item.y1), (int) Math.round(item.x2), (int) Math.round(item.y2)});
        }
        salve.sketch.SketchScene drawing = salve.sketch.SketchScene.layout(motifs, boxes, null);
        // La clave viaja en el chat (máx. 120 caracteres): si no cabe, fuera lo más pequeño.
        while (drawing != null && drawing.key.length() > 120 && motifs.size() > 1) {
            motifs.remove(motifs.size()-1);boxes.remove(boxes.size()-1);labels.remove(labels.size()-1);
            drawing = salve.sketch.SketchScene.layout(motifs, boxes, null);
        }
        if (drawing == null) return " | DIBUJO_ESCENA: separaste los objetos (" + String.join(", ", scene.names())
                + ") pero no conseguiste dibujar ninguno. Díselo con honestidad y pídele que te enseñe alguno.";
        lastSketchSubject = drawing.title;
        empezarDibujo(drawing);
        missing.clear();
        java.util.List<String> remaining=new ArrayList<>(labels);
        for(String name:requested)if(!remaining.remove(name))missing.add(name);
        String receipt="ESCENA ESTIMADA, vista previa local: solicitados "+requested+"; colocados "+labels+"; omitidos "+missing+
                ". No se ha guardado ni confirmado visualización. No se buscaron datos externos.";
        motor.literalDrawingReply.set(receipt);
        return " | "+receipt;
    }

    /** Su último dibujo, aunque la app se haya reiniciado (para «guarda este dibujo»). */
    salve.sketch.SketchScene ultimoDibujo() {
        if(!privateOwner())return null;
        if (sameDrawingOwner() && lastDrawnScene != null && !lastDrawingPrivate && !temporary(lastDrawnScene)) return lastDrawnScene;
        if(sameDrawingOwner() && (lastDrawingPrivate || temporary(lastDrawnScene)))return null;
        SharedPreferences p = motor.context.getSharedPreferences("salve_last_drawing", Context.MODE_PRIVATE);
        String key = p.getString("key", null);
        salve.sketch.SketchLibrary library = salve.sketch.Sketches.library(motor.context);
        return key == null || library == null ? null : salve.sketch.SketchScene.fromKey(library, key);
    }

    /** Cuándo hizo su último dibujo (ms), aunque la app se haya reiniciado. */
    long ultimoDibujoEn() {
        if(!privateOwner())return 0;
        if(sameDrawingOwner() && lastDrawnScene!=null)return lastDrawingPrivate || temporary(lastDrawnScene)?0:motor.lastDrawnAt;
        return motor.context.getSharedPreferences("salve_last_drawing", Context.MODE_PRIVATE).getLong("at", 0);
    }

    void clearPrivateDrawing() {
        lastDrawingOwner=-1;lastDrawingPrivate=false;lastDrawnScene=null;lastSketchSubject=null;
        evaluated(null,null);
        salve.sketch.Sketches.clearShowing();
    }
    void empezarDibujo(salve.sketch.SketchScene scene) {
        if(scene==null)return;
        DrawScope scope=operation.get();if(scope==null)scope=newScope();
        if(!current(scope) || !motor.isVoiceContextCurrent())return;
        if(operation.get()!=null && temporary(scene) && scope.allowLearning && !scope.privateDrawing
                && scene.motifs.size()==1 && genericReference(scene.title)) {
            salve.sketch.SketchLibrary.Motif motif=scene.motifs.get(0);
            salve.sketch.SketchLibrary lib=salve.sketch.Sketches.library(motor.context);
            salve.sketch.SketchLibrary.Motif previous=lib==null?null:lib.find(scene.title);
            boolean allow=true;
            if(previous!=null && previous.learned()) {
                salve.sketch.SketchTalk.Look previousLook=mirarDibujo(salve.sketch.SketchScene.compose(
                        java.util.Collections.singletonList(previous)).strokes,scene.title);
                salve.sketch.SketchTalk.Look candidate=mirarDibujo(scene.strokes,scene.title);
                allow=validated(candidate) && rank(candidate)>rank(previousLook);
            }
            if(allow && current())try {
                List<float[]> lines=new ArrayList<>();
                for(int i=0;i<motif.strokeCount();i++)lines.add(motif.stroke(i));
                salve.sketch.SketchScene saved=guardedLearn(scene.title,lines,motif.aspect,motif.source,motif.parts);
                if(saved!=null) {
                    scene=saved;
                    evaluated(scene,mirarDibujo(scene.strokes,scene.title));
                }
            }catch(java.io.IOException | RuntimeException unavailable) {
                // Keep the durable previous motif; this version remains a temporary preview.
            }
        }
        if(!current(scope))return;
        final DrawScope authorized=scope;
        final boolean ephemeral=temporary(scene) || scope.privateDrawing;
        salve.sketch.Sketches.showGuarded(scene,()->current(authorized));
        boolean stored=false;
        if(!ephemeral && current(scope)){
            stored=motor.context.getSharedPreferences("salve_last_drawing",Context.MODE_PRIVATE).edit()
                    .putString("key",scene.key).putLong("at",System.currentTimeMillis()).commit();
            if(stored)motor.turnSketchTag.set(salve.sketch.SketchProtocol.tag(scene));
        } else motor.turnSketchTag.set(null);
        lastDrawingOwner=scope.owner;lastDrawingPrivate=ephemeral;lastDrawnScene=scene;motor.lastDrawnAt=System.currentTimeMillis();
        if(Boolean.TRUE.equals(motor.literalDrawingTurn.get()))
            motor.literalDrawingReply.set("Dibujo preparado. "+(ephemeral?"Vista previa local, sin guardar.":stored?"Referencia guardada.":"No pude confirmar el guardado de referencia.")
                    +" Presentación solicitada; render no confirmado. "
                    +(scope.privateDrawing || motor.turnSketchStatus==null?"":motor.turnSketchStatus));
    }

    /** De dónde salieron las líneas de un dibujo, en primera persona. */
    static String origen(salve.sketch.SketchScene scene) {
        java.util.Set<String> origins = new java.util.LinkedHashSet<>();
        for (salve.sketch.SketchLibrary.Motif m : scene.motifs) {
            if (m.self) { origins.add("es mi autorretrato, trazado sobre mi propia figura"); continue; }
            switch (m.source) {
                case "photo": origins.add("aprendí sus líneas de una foto"); break;
                case "hand": origins.add("es el dibujo a mano que me enseñó Bryan"); break;
                case "web": origins.add("lo saqué de una imagen de referencia que busqué en internet"); break;
                case "model": origins.add("lo compuse yo con formas geométricas"); break;
                case "icon": origins.add("lo saqué de un icono de líneas libre que llevo dentro (Tabler Icons)"); break;
                default: origins.add("lo tenía en mi repertorio de serie"); break;
            }
        }
        return String.join("; ", origins);
    }

    /** Cómo se hizo un dibujo, con datos del mecanismo: de dónde salieron las líneas y cuántas son. */
    static String comoDibujo(salve.sketch.SketchScene scene) {
        int points = 0;
        for (float[] s : scene.strokes) points += s.length / 2;
        return origen(scene) + ". Lo tracé con " + scene.strokes.size() + " líneas (" + points
                + " puntos): cada línea es una cadena de círculos que giran (transformada de Fourier) y la punta del último la dibuja.";
    }

    String ilustrarRelato(String relato) {
        salve.sketch.SketchLibrary library = salve.sketch.Sketches.library(motor.context);
        if (library == null || relato == null) return relato;
        try { return salve.sketch.StoryIllustrator.annotate(relato, library, false); }
        catch (RuntimeException error) { Log.w(MotorConversacional.TAG, "No se pudo ilustrar el relato", error); return relato; }
    }

    void aprenderFuente(salve.core.mind.SkillLab.Plan plan, boolean ok, String evidence) {
        if(current() && operation.get().allowReferences && !operation.get().privateDrawing)
            motor.skillCoordinator.recordReference(plan, ok, evidence);
    }

    void contarDecision(salve.core.mind.SkillLab.Decision decision) {
        if(current() && !operation.get().privateDrawing)motor.skillCoordinator.recordDecision(decision);
    }

    void esperarVeredicto(salve.core.mind.SkillLab.Plan plan, String subject,salve.sketch.SketchScene scene) {
        if (plan == null || scene==null || !current() || operation.get().privateDrawing) return;
        salve.sketch.SketchTalk.Look look = salve.sketch.SketchExecutionNote.fingerprint(scene).equals(lookFingerprint)?ultimaMirada:null;
        try {
            motor.skillCoordinator.awaitDrawing(plan, rank(look)==0 ? null : validated(look),
                    look == null ? "" : look.describe(subject));
        } catch (RuntimeException ignored) { /* Verification is optional. */ }
    }

    /**
     * Espera a lo que vio en Google Imágenes y mira las primeras miniaturas con sus ojos, como haría
     * una persona: se queda con las que de verdad muestran lo pedido y anota si son dibujos o fotos.
     * Sin visión, se queda con las primeras. Nunca lanza: sin miniaturas, lista vacía y el motivo en {@code why}.
     */
    List<salve.sketch.ImageReferenceSearch.Candidate> miraMiniaturas(
            java.util.concurrent.Future<List<salve.core.web.SearchLive.Thumb>> google, String subject,
            List<String> used, StringBuffer why) {
        List<salve.sketch.ImageReferenceSearch.Candidate> out = new java.util.ArrayList<>();
        List<salve.core.web.SearchLive.Thumb> thumbs;
        try { if(!current())return out; thumbs = google.get(Math.min(24_000,remainingMillis(operation.get())), java.util.concurrent.TimeUnit.MILLISECONDS); }
        catch (java.util.concurrent.TimeoutException slow) { google.cancel(true); why.append("no cargó a tiempo"); return out; }
        catch (InterruptedException stop) { Thread.currentThread().interrupt(); return out; }
        catch (java.util.concurrent.ExecutionException | RuntimeException failed) { why.append("falló al mirar la página"); return out; }
        salve.core.trace.ExecutionTrace.note("GOOGLE IMÁGENES — RECEPCIÓN", "Miniaturas recibidas: " + (thumbs == null ? 0 : thumbs.size()) + (why.length() > 0 ? "\n" + why : ""));
        if (thumbs == null || thumbs.isEmpty()) return out;
        boolean eyes = motor.llm != null && motor.llm.supportsVision();
        salve.core.trace.ExecutionTrace.note("GOOGLE IMÁGENES — VISIÓN", eyes ? "Modelo con visión disponible." : "Sin visión: se seleccionan candidatas sin comprobación visual del modelo.");
        int looked = 0, rejected = 0;
        for (salve.core.web.SearchLive.Thumb thumb : thumbs) {
            if (!current() || out.size() >= 3 || looked >= 4) break;
            if(thumb.bytes==null || thumb.bytes.length>MAX_IMAGE_BYTES || operation.get().transferred.addAndGet(thumb.bytes.length)>MAX_NETWORK_BYTES)break;
            salve.sketch.ImageReferenceSearch.Candidate c;
            try { c = salve.sketch.ImageReferenceSearch.Candidate.fromScreen(thumb.alt, thumb.bytes, thumb.href, thumb.index); }
            catch (IllegalArgumentException empty) { continue; }
            if (used.contains(c.imageUrl)) continue; // al mejorar no repite la misma miniatura
            if (!eyes) { out.add(c); continue; }
            looked++;
            salve.core.web.SearchLive.markImage(thumb.index, c.label(), false);
            state("Miro la miniatura " + looked + " de Google Imágenes: «" + c.label() + "»…");
            Bitmap image = null;
            try {
                android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                android.graphics.BitmapFactory.decodeByteArray(thumb.bytes, 0, thumb.bytes.length, bounds);
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || bounds.outWidth > 4096 || bounds.outHeight > 4096
                        || (long)bounds.outWidth * bounds.outHeight > 8_000_000L) continue;
                int sample=1;while(Math.max(bounds.outWidth,bounds.outHeight)/sample>640)sample*=2;
                bounds.inSampleSize=sample;bounds.inJustDecodeBounds = false;
                image = android.graphics.BitmapFactory.decodeByteArray(thumb.bytes, 0, thumb.bytes.length, bounds);
                if (image == null) continue;
                ModelResult r = motor.llm.generateImageResult(salve.sketch.SketchTalk.thumbnailPrompt(subject), image);
                salve.sketch.SketchTalk.Thumbnail seen = r != null && r.isSuccess()
                        ? salve.sketch.SketchTalk.parseThumbnail(r.getText(), subject) : null;
                if (seen != null && !seen.useful()) { rejected++; continue; }
                if(!current())break;
                out.add(seen != null && seen.drawing && !c.drawing ? c.seenAs(true) : c);
            } catch (Exception | OutOfMemoryError skip) {
                Log.w(MotorConversacional.TAG, "No pude mirar una miniatura", skip);
            } finally { if (image != null) image.recycle(); }
        }
        salve.core.trace.ExecutionTrace.note("GOOGLE IMÁGENES — FILTRO", "Miniaturas examinadas con visión: " + looked + "; rechazadas: " + rejected + "; candidatas: " + out.size());
        if (out.isEmpty()) why.append(rejected > 0 ? "miré " + looked + " miniaturas y ninguna mostraba «" + subject + "»"
                : "no pude usar sus miniaturas");
        return out;
    }
}
