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

    // Only the exact public raster selected for this drawing, retained in memory temporarily.
    private final salve.core.research.RecentPublicVisualReference lastDrawingReference =
            new salve.core.research.RecentPublicVisualReference(android.os.SystemClock::elapsedRealtime);
    private volatile String referenceDrawingFingerprint;

    void clearDrawingReference() {
        lastDrawingReference.clear(); referenceDrawingFingerprint = null;
    }

    private void rememberDrawingReference(salve.sketch.SketchScene scene,
            salve.sketch.ImageReferenceSearch.Candidate candidate, byte[] original) {
        clearDrawingReference();
        if (original == null || !motor.creatorSide() || !salve.core.identity.IdentityManager.get(motor.context).privateAccess()) return;
        String image = salve.core.research.PublicWebImage.publicRasterUrl(candidate.imageUrl);
        if (image == null) return; // screen-only IDs and non-public URLs cannot become public previews
        String page = salve.core.research.PublicWebImage.publicRasterUrl(candidate.pageUrl);
        if (page == null) page = image;
        for (String type : new String[]{"image/jpeg", "image/png", "image/webp"}) {
            if (!salve.core.research.PublicWebImage.validRaster(type, original)) continue;
            long token = lastDrawingReference.remember(new salve.core.research.PublicWebImage.Raster(page, image, type, original), candidate.label());
            referenceDrawingFingerprint = salve.sketch.SketchExecutionNote.fingerprint(scene);
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                    () -> lastDrawingReference.expire(token), salve.core.research.RecentPublicVisualReference.TTL_MS + 1);
            return;
        }
    }

    /** A painting is a temporary layer over the exact existing scene, never a new learned motif. */
    private String paintDrawing(String requested) {
        if (!motor.creatorSide() || !salve.core.identity.IdentityManager.get(motor.context).privateAccess())
            return "Necesito que Bryan abra su sesión para colorear un dibujo guardado.";
        salve.sketch.SketchScene original = lastDrawnScene;
        if (!requested.isEmpty()) {
            salve.sketch.SketchLibrary lib = salve.sketch.Sketches.library(motor.context);
            original = salve.sketch.SketchScene.fromKey(lib, requested);
            if (original != null && !salve.sketch.SketchPaintProgram.clean(original.title).equals(requested)) original = null;
        } else if (original == null) {
            String key = motor.context.getSharedPreferences("salve_last_drawing", Context.MODE_PRIVATE).getString("key", "");
            if (!key.isEmpty()) original = salve.sketch.SketchScene.fromKey(salve.sketch.Sketches.library(motor.context), key);
        }
        if (original == null || original.strokes.isEmpty()
                || (original.isObservedPreview() && salve.sketch.TransientSketchPreview.resolve(original.key)==null))
            return "No encuentro ese dibujo exacto. Dime su nombre completo.";
        if (motor.llm == null || !motor.llm.supportsVision() || DeviceModelMemory.severeHeat(motor.context))
            return "Ahora no puedo usar mis ojos para planificar la pintura. No cambiaré tu dibujo.";
        salve.core.research.RecentPublicVisualReference.Item ref = lastDrawingReference.latest();
        if (ref != null && !salve.sketch.SketchExecutionNote.fingerprint(original).equals(referenceDrawingFingerprint)) ref=null;
        boolean reopenedReference=false;
        Bitmap drawing=null, photo=null, input=null, gridInput=null;
        try {
            drawing=paintCanvas(original);
            byte[] referenceBytes=ref==null?null:ref.pixelsEncoded();
            if(referenceBytes==null && original.motifs.size()==1) {
                salve.sketch.SketchJournal.Attempt attempt=salve.sketch.Sketches.journal(motor.context).latest(original.title);
                if(attempt!=null && "web".equals(attempt.source) && attempt.referenceUrl!=null
                        && salve.sketch.SketchExecutionNote.fingerprint(original).equals(attempt.drawingFingerprint)) {
                    try {
                        salve.core.research.PublicWebImage.Raster restored=new WikipediaResearchClient()
                                .readRecordedPublicImage(attempt.referenceUrl,()->motor.closed||!motor.isVoiceContextCurrent()||DeviceModelMemory.severeHeat(motor.context));
                        referenceBytes=restored.bytes; reopenedReference=true;
                        salve.core.trace.ExecutionTrace.note("REFERENCIA REABIERTA PARA PINTURA","URL del dibujo registrado; no se repitió la búsqueda.");
                    } catch(java.io.IOException|RuntimeException unavailable) { /* Palette may be proposed instead. */ }
                }
            }
            if (referenceBytes!=null) {
                byte[] bytes=referenceBytes;
                android.graphics.BitmapFactory.Options bounds=new android.graphics.BitmapFactory.Options();
                bounds.inJustDecodeBounds=true;
                android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,bounds);
                int sample=1;while(Math.max(bounds.outWidth,bounds.outHeight)/sample>448)sample*=2;
                android.graphics.BitmapFactory.Options opts=new android.graphics.BitmapFactory.Options();opts.inSampleSize=sample;
                photo=android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
            }
            if (photo!=null) {
                input=Bitmap.createBitmap(896,448,Bitmap.Config.ARGB_8888);
                android.graphics.Canvas c=new android.graphics.Canvas(input);
                c.drawColor(android.graphics.Color.WHITE);
                float scale=Math.min(448f/photo.getWidth(),448f/photo.getHeight());
                float w=photo.getWidth()*scale,h=photo.getHeight()*scale;
                c.drawBitmap(photo,null,new android.graphics.RectF((448-w)/2,(448-h)/2,(448+w)/2,(448+h)/2),null);
                c.drawBitmap(drawing,448,0,null);
            } else input=drawing;
            motor.estado("Eligiendo regiones y colores para mi dibujo…");
            String prompt=salve.sketch.SketchPaintProgram.prompt(original.title,photo!=null);
            ModelResult result=motor.llm.generatePaintPlan(prompt,input,false);
            if (motor.closed || !motor.isVoiceContextCurrent() || !motor.creatorSide()
                || !salve.core.identity.IdentityManager.get(motor.context).privateAccess())
                return "He detenido la pintura sin cambiar el dibujo.";
            salve.sketch.SketchPaintProgram.Result plan=salve.sketch.SketchPaintProgram.parse(
                    result!=null&&result.isSuccess()?result.getText():null);
            boolean gridPlan=false;
            if(!plan.usable() && !DeviceModelMemory.severeHeat(motor.context) && !motor.closed && motor.isVoiceContextCurrent()){
                salve.core.trace.ExecutionTrace.note("REINTENTO PLAN DE PINTURA","El modelo elige celdas y colores; la geometría delimita esas zonas aproximadas.");
                gridInput=paintGrid(input,photo!=null);
                ModelResult retry=motor.llm.generatePaintPlan(salve.sketch.SketchPaintProgram.gridPrompt(original.title,photo!=null),gridInput,true);
                if(retry!=null && retry.isSuccess()) {
                    plan=salve.sketch.SketchPaintProgram.parseGrid(retry.getText());
                    gridPlan=plan.usable();
                }
            }
            if(motor.closed||!motor.isVoiceContextCurrent()||!motor.creatorSide()
                    ||!salve.core.identity.IdentityManager.get(motor.context).privateAccess())
                return "He detenido la pintura sin cambiar el dibujo.";
            salve.core.trace.ExecutionTrace.note("PLAN DE PINTURA","Regiones válidas: "+plan.regions.size()
                    +"; rechazadas: "+plan.rejected+"; fuente presente: "+(photo!=null)+"; reabierta: "+reopenedReference
                    +"; geometría por cuadrícula: "+gridPlan+"; estado inicial del modelo: "+(result==null?"sin resultado":result.getStatus()));
            if(!plan.usable()) return "No conseguí un plan de colores con regiones válidas. Dejo tu dibujo original intacto.";
            salve.sketch.SketchScene preview=salve.sketch.SketchScene.paintedPreview(original,plan);
            if(preview==null) return "No pude preparar la pintura. Tu dibujo no se ha cambiado.";
            salve.sketch.Sketches.show(preview);
            motor.turnSketchTag.set(salve.sketch.SketchProtocol.tag(preview));
            String key=preview.key;
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                    ()->salve.sketch.TransientSketchPreview.expire(key),salve.sketch.TransientSketchPreview.TTL_MS+1);
            salve.core.trace.ExecutionTrace.note("PINTURA TEMPORAL",plan.regions.size()+" regiones de color; trazos originales conservados");
            return "Aquí tienes mi propuesta de pintura sobre «"+original.title+"». "
                    +(photo!=null?(reopenedReference?"Elegí los colores mirando la imagen recuperada desde la URL registrada; no puedo garantizar que sus píxeles no hayan cambiado. ":"Elegí los colores mirando la referencia original. "):"Los colores son una propuesta mía porque no tengo los píxeles de la referencia exacta. ")
                    +(gridPlan?"Es una prueba aproximada por zonas de una cuadrícula, no un relleno fiel de los contornos. ":"")
                    +"Es una vista temporal; no cambié ni borré el dibujo original. Todavía no he validado la fidelidad de todos sus colores.";
        } catch(Exception|OutOfMemoryError unavailable) {
            return "No pude terminar la pintura sin errores; el dibujo original permanece intacto.";
        } finally {
            if(gridInput!=null)gridInput.recycle();if(input!=null&&input!=drawing)input.recycle();if(drawing!=null)drawing.recycle();if(photo!=null)photo.recycle();
        }
    }

    /** Label the actual right-hand drawing coordinate space without modifying the original. */
    private static Bitmap paintGrid(Bitmap input,boolean reference) {
        Bitmap grid=input.copy(Bitmap.Config.ARGB_8888,true);
        android.graphics.Canvas c=new android.graphics.Canvas(grid);
        android.graphics.Paint pen=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        float start=reference?grid.getWidth()/2f:0f, side=grid.getWidth()-start, height=grid.getHeight();
        pen.setColor(0x99687D96);pen.setStrokeWidth(1.5f);
        for(int i=1;i<5;i++){
            float x=start+side*i/5f,y=height*i/5f;
            c.drawLine(x,0,x,height,pen);c.drawLine(start,y,start+side,y,pen);
        }
        pen.setTextSize(15);pen.setColor(0xFF315F9C);
        for(int row=0;row<5;row++)for(int col=0;col<5;col++)
            c.drawText(""+(char)('A'+col)+(row+1),start+side*col/5f+3,height*row/5f+16,pen);
        return grid;
    }

    /** Exact 0..100 mapping for region coordinates; no cropping or independent normalization. */
    private static Bitmap paintCanvas(salve.sketch.SketchScene scene) {
        Bitmap image=Bitmap.createBitmap(448,448,Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c=new android.graphics.Canvas(image);c.drawColor(android.graphics.Color.WHITE);
        android.graphics.Paint pen=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        pen.setStyle(android.graphics.Paint.Style.STROKE);pen.setColor(android.graphics.Color.BLACK);pen.setStrokeWidth(3);
        float sx=447f/Math.max(1,scene.width),sy=447f/Math.max(1,scene.height);
        for(float[] s:scene.strokes) {
            if(s.length<4)continue; android.graphics.Path p=new android.graphics.Path();
            p.moveTo(s[0]*sx,s[1]*sy);
            for(int i=2;i<s.length;i+=2)p.lineTo(s[i]*sx,s[i+1]*sy);
            c.drawPath(p,pen);
        }
        return image;
    }

    private String showDrawingReference(String entrada) {
        salve.sketch.SketchScene scene = lastDrawnScene;
        salve.core.research.RecentPublicVisualReference.Item item = lastDrawingReference.latest();
        if (!motor.creatorSide() || !salve.core.identity.IdentityManager.get(motor.context).privateAccess()
                || scene == null || item == null || referenceDrawingFingerprint == null
                || !salve.sketch.SketchReferenceDisplayIntent.matchesLastSubject(entrada, scene.title)
                || !referenceDrawingFingerprint.equals(salve.sketch.SketchExecutionNote.fingerprint(scene))) {
            return "No tengo disponible la imagen exacta del último dibujo. No buscaré otra ni volveré a dibujarlo sin que me lo pidas.";
        }
        String key = salve.core.research.TransientPublicImagePreview.remember(item);
        if (key == null) return "No pude mostrar la referencia exacta; no la sustituiré por otra.";
        motor.setPublicImagePreviewTag(key);
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                () -> salve.core.research.TransientPublicImagePreview.expire(key),
                salve.core.research.TransientPublicImagePreview.TTL_MS + 1);
        salve.core.trace.ExecutionTrace.note("REFERENCIA DEL DIBUJO MOSTRADA", item.imageUrl);
        return "Esta es la imagen exacta que utilicé para mi dibujo de «" + scene.title
                + "». No he buscado otra ni he generado otro dibujo.\\nReferencia: " + item.imageUrl;
    }

    /** Motor con el que pensó el último dibujo («Gemini …» o su modelo local). */
    volatile String drawingThinker = "mi modelo local";

    /** Herramienta sketch.draw: dibuja lo pedido (repertorio, referencias buscadas o formas compuestas). */
    CognitiveTurn.Receipt herramientaDibujar(String wanted) {
        salve.sketch.SketchLibrary library = salve.sketch.Sketches.library(motor.context);
        if (library == null) return new CognitiveTurn.Receipt("DIBUJO_NO_DISPONIBLE: el repertorio de trazos no se pudo cargar.");
        if (motor.turnSketchTag.get() != null) return new CognitiveTurn.Receipt("YA_DIBUJANDO: ya estás trazando un dibujo en este turno.");
        salve.sketch.SketchScene scene = wanted.length() > 120 ? null : salve.sketch.SketchScene.fromKey(library, wanted);
        if (scene == null && wanted.length() <= 60) {
            lastSketchSubject = wanted;
            scene = buscarReferenciaYDibujar(wanted);
            if (scene != null) { empezarDibujo(scene); return new CognitiveTurn.Receipt(motor.referenceNote); }
            scene = componerDibujo(wanted);
            if (scene != null) { empezarDibujo(scene); return new CognitiveTurn.Receipt(motor.composeNote); }
        }
        if (scene == null) return new CognitiveTurn.Receipt("MOTIVO_DESCONOCIDO: no encontraste referencias de «" + wanted
                + "» ni pudiste componerlo. Pide a Bryan una foto o que te lo dibuje con el dedo.");
        empezarDibujo(scene);
        return new CognitiveTurn.Receipt("DIBUJANDO " + scene.title + " (" + origen(scene)
                + "); Bryan lo ve en la pantalla y en el chat." + ESTILO_DIBUJO);
    }

    void registrarPeticionDibujo(String entrada, String interpretation) {
        salve.core.trace.ExecutionTrace.begin(motor.context, "Dibujo", entrada);
        salve.core.trace.ExecutionTrace.note("CONTEXTO DE LA TAREA", interpretation);
        motor.literalDrawingTurn.set(true);
    }

    // Scope the no-search instruction to the current conversation thread; the central reference
    // fetch and cloud drawing routes check it even from nested part-revision methods.
    private final ThreadLocal<Boolean> drawingNoSearch = new ThreadLocal<>();
    void clearTurnDrawingPolicy() { drawingNoSearch.remove(); }
    private boolean noSearchRequested() { return Boolean.TRUE.equals(drawingNoSearch.get()); }

    /** Display one resolved stored motif without generating or searching. */
    String mostrarMotivoExplicito(String entrada, String storedSubject) {
        drawingNoSearch.set(true);
        salve.core.trace.ExecutionTrace.begin(motor.context, "Mostrar dibujo guardado del repertorio", entrada);
        salve.sketch.SketchLibrary.Motif motif=salve.sketch.RepertoireDisplayRequest.resolve(storedSubject,
                salve.sketch.Sketches.library(motor.context));
        if(motif==null) return "No tengo un dibujo guardado que corresponda a «" + storedSubject
                + "». No he creado ni buscado otro; puedo dibujarlo si me lo pides.";
        salve.sketch.SketchScene scene=salve.sketch.SketchScene.compose(java.util.Collections.singletonList(motif));
        if(scene==null||scene.strokes.isEmpty())return "Encontré «"+motif.name+"», pero no pude recuperar sus trazos.";
        salve.core.trace.ExecutionTrace.note("CONTEXTO DE LA TAREA", "Mostrar motivo explícito del repertorio; sin redefinir ni generar trazos.");
        empezarDibujo(scene);
        lastSketchSubject=scene.title;
        String tag=motor.turnSketchTag.get();
        return tag!=null&&tag.equals(salve.sketch.SketchProtocol.tag(scene))
                ? "Te muestro «"+motif.name+"», del repertorio existente. No he creado otro dibujo."
                : "Encontré «"+motif.name+"», pero no pude preparar su tarjeta de dibujo.";
    }

    String prepararDibujo(String entrada) {
        salve.sketch.OutlineColorRequest outline = salve.sketch.OutlineColorRequest.parse(entrada);
        if (outline != null) {
            drawingNoSearch.set(true);
            salve.core.trace.ExecutionTrace.begin(motor.context, "Color del contorno", "Edición temporal de un trazo exacto; sin red ni escritura.");
            if (!motor.creatorSide() || !salve.core.identity.IdentityManager.get(motor.context).privateAccess())
                return originalSketchReply("Necesito una sesión autorizada para editar ese dibujo.");
            if (motor.closed || !motor.isVoiceContextCurrent())
                return originalSketchReply("Se canceló el cambio de contorno.");
            salve.sketch.SketchScene original = lastDrawnScene;
            if (!outline.matches(original))
                return originalSketchReply("No encuentro la versión rellena de ese dibujo en la vista temporal actual. No voy a buscar ni redibujar otro sin pedirlo.");
            salve.sketch.SketchScene edited = outline.preview(original);
            if (edited == null)
                return originalSketchReply("No pude comprobar un contorno único que coincida con el relleno indicado. El dibujo sigue intacto.");
            if (motor.closed || !motor.isVoiceContextCurrent() || !motor.creatorSide()
                    || !salve.core.identity.IdentityManager.get(motor.context).privateAccess()
                    || lastDrawnScene != original)
                return originalSketchReply("Detuve la edición sin cambiar el dibujo.");
            empezarDibujo(edited);
            if (lastDrawnScene != edited || salve.sketch.TransientSketchPreview.resolve(edited.key) != edited)
                return originalSketchReply("No pude mostrar la edición temporal; no afirmo que haya cambiado el dibujo.");
            salve.core.trace.ExecutionTrace.note("CONTORNO EDITADO", "1 trazo con color opaco; relleno y coordenadas intactos; copia temporal.");
            return originalSketchReply("Cambié solo el color del contorno principal y conservé el relleno y los demás trazos. Puedes ver la copia temporal en el chat.");
        }
        if (salve.sketch.CompositionGeometryEvidence.explicitPrimitiveExercise(entrada)) {
            drawingNoSearch.set(true);
            if (!salve.sketch.CompositionGeometryEvidence.isClosedList(entrada))
                return originalSketchReply("No pude verificar una lista completa y posiciones inequívocas de las figuras. No voy a buscar otra imagen ni dibujar un motivo distinto.");
            return dibujarComposicionOriginal(salve.sketch.DrawingRequestText.stripVocatives(entrada));
        }
        if (salve.sketch.SketchTalk.interpretationQuestion(entrada)) {
            String discussion = hablarDeMiDibujo(entrada);
            return discussion.isEmpty() ? " | DIBUJO: pide interpretar un dibujo, no crear ni modificar otro. Si no tienes el dibujo o sus notas, dilo con honestidad." : discussion;
        }
        salve.sketch.SingleContourPaintRequest paintObject = salve.sketch.SingleContourPaintRequest.parse(entrada);
        if (paintObject != null) {
            drawingNoSearch.set(true);
            salve.core.trace.ExecutionTrace.begin(motor.context, "Pintura de contorno", "Color solicitado; dibujo anterior exacto; sin red ni escritura.");
            if (!motor.creatorSide() || !salve.core.identity.IdentityManager.get(motor.context).privateAccess())
                return originalSketchReply("Necesito una sesión autorizada para colorear ese dibujo.");
            if (motor.closed || !motor.isVoiceContextCurrent())
                return originalSketchReply("La pintura se canceló.");
            salve.sketch.SketchScene original = lastDrawnScene;
            if (!paintObject.matches(original))
                return originalSketchReply("No encuentro ese objeto exacto en el último dibujo mostrado. No voy a buscar ni redibujar otro.");
            salve.sketch.SketchScene painted = paintObject.preview(original);
            if (painted == null)
                return originalSketchReply("No pude identificar un contorno principal cerrado e inequívoco para colorear. Dejo el dibujo original intacto.");
            if (motor.closed || !motor.isVoiceContextCurrent() || !motor.creatorSide()
                    || !salve.core.identity.IdentityManager.get(motor.context).privateAccess())
                return originalSketchReply("He detenido la pintura sin cambiar el dibujo.");
            empezarDibujo(painted);
            salve.core.trace.ExecutionTrace.note("PINTURA DE CONTORNO", "1 región cerrada; color literal; trazos originales conservados; vista temporal.");
            return originalSketchReply("Coloreé el interior del contorno principal del último dibujo con el color pedido. Los demás trazos quedan intactos; es una copia temporal que no he guardado en recuerdos.");
        }
        String paintSubject = salve.sketch.SketchPaintProgram.requestedSubject(entrada);
        if (paintSubject != null) {
            drawingNoSearch.set(true);
            salve.core.trace.ExecutionTrace.begin(motor.context, "Pintura", entrada);
            motor.literalDrawingReply.set(paintDrawing(paintSubject));
            return "";
        }
        if (salve.sketch.SketchReferenceDisplayIntent.requested(entrada)) {
            drawingNoSearch.set(true);
            salve.core.trace.ExecutionTrace.begin(motor.context, "Mostrar referencia", entrada);
            motor.literalDrawingReply.set(salve.core.research.PublicImagePreviewProtocol.literalText(showDrawingReference(entrada)));
            return "";
        }
        drawingNoSearch.set(salve.sketch.ObservedSketchIntent.forbidsSearch(entrada));
        if (salve.sketch.ObservedSketchIntent.requested(entrada)
                && (motor.activePhoto == null || salve.sketch.ObservedSketchIntent.explicitWebReference(entrada))) {
            drawingNoSearch.set(true);
            return dibujarReferenciaObservada(entrada);
        }
        salve.sketch.SketchLibrary library = salve.sketch.Sketches.library(motor.context);
        if (library == null) return "";
        String originalBrief = salve.sketch.OriginalSketchRequest.brief(entrada);
        // No photo is active: an explicit invented scene is not a request for a previously seen scene graph.
        if (motor.activePhoto == null && !originalBrief.isEmpty()) {
            drawingNoSearch.set(true);
            return dibujarComposicionOriginal(originalBrief);
        }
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
                image = motor.visualMemories.loadImage(photo);
                if (dibujarFoto(image, onPhoto) != null) return " | " + motor.photoSketchContext;
            } catch (java.io.IOException missing) {
                return " | DIBUJO: no puedes abrir los píxeles de la foto guardada; pide que la envíe otra vez.";
            } finally { if (image != null) image.recycle(); }
        }
        if (!originalBrief.isEmpty()) {
            drawingNoSearch.set(true);
            return dibujarComposicionOriginal(originalBrief);
        }
        salve.sketch.SketchRequest request = salve.sketch.SketchRequest.parse(entrada, library);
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
                                + "); ya aparece en la pantalla y en el chat." + ESTILO_DIBUJO;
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
            lastSketchSubject = subject;
            motor.lastSketchAskedAt = System.currentTimeMillis();
            // Si se trata de ella o de Bryan, sus referencias son suyas: su cuerpo y la foto de Bryan, no internet.
            salve.sketch.SelfPortraitRequest who = salve.sketch.SelfPortraitRequest.of(entrada, subject);
            if (!again && who.any()) {
                String note = dibujarRetratoPropio(who, request.wish);
                if (note != null) return " | " + note;
            }
            // 0) Antes de dibujar, piensa cómo es: qué es y qué partes tiene (lo guarda para la próxima vez).
            motor.estado("Pensando cómo es «" + subject + "» y qué partes tiene…");
            salve.sketch.VisualConcept concept = entender(subject, request.wish);
            if (!request.references && concept != null && !concept.name.isEmpty() && !concept.name.equals(subject)) {
                subject = concept.name; // corrige erratas: «vesrido verano» → «vestido de verano»
                lastSketchSubject = subject;
            }
            // Su laboratorio decide qué intenta primero, según lo que le ha funcionado con este tipo de cosa.
            // Si Bryan pidió referencias, se hace lo que pidió (y no cuenta como experimento).
            boolean seguirPlan = !request.references && !noSearchRequested();
            salve.core.mind.SkillLab.Plan plan = null;
            try { plan = motor.mind().skills().plan(salve.core.mind.SkillLab.DIBUJAR, concept == null ? "" : concept.kind); }
            catch (RuntimeException ignored) { seguirPlan = false; }
            String confianza = plan != null && plan.lowConfidence()
                    ? motor.mind().skills().confidenceNote(plan) + " Si no se parece, dilo con naturalidad y pide una foto." : "";
            if (seguirPlan && "imaginar_primero".equals(plan.variant("estrategia"))) {
                salve.sketch.SketchScene own = componerDibujo(subject, concept, request.wish);
                if (own != null) {
                    esperarVeredicto(plan, subject);
                    empezarDibujo(own);
                    return " | " + motor.composeNote + " (Lo imaginé primero porque, con este tipo de cosa, me ha funcionado mejor que calcar.)"
                            + confianza;
                }
            }
            if (seguirPlan && "icono_primero".equals(plan.variant("estrategia"))) {
                salve.sketch.SketchScene first = dibujarIcono(subject, concept);
                if (first != null) {
                    esperarVeredicto(plan, subject);
                    empezarDibujo(first);
                    return " | " + motor.referenceNote + " (Empecé por mi icono de líneas porque, con este tipo de cosa, me ha "
                            + "funcionado mejor que calcar una foto.)" + confianza;
                }
            }
            // 1) Referencias reales: siluetas y dibujos de línea primero; al mejorar, nunca la misma que ya usó.
            salve.sketch.SketchScene fromWeb = buscarReferenciaYDibujar(subject, concept, request.wish, request.improve);
            if (fromWeb != null) {
                if (seguirPlan) esperarVeredicto(plan, subject);
                StringBuilder revision = new StringBuilder();
                if (request.improve) {
                    fromWeb = revisarPartes(fromWeb, subject, concept, library, revision);
                    fromWeb = corregirEnBucle(fromWeb, subject, concept, library, revision);
                }
                empezarDibujo(fromWeb);
                return " | " + motor.referenceNote + (revision.length() > 0 ? " PARTES:" + revision : "") + confianza;
            }
            if (!salve.sketch.ReferenceQualityGate.permitsIconFallback(request.references)) {
                String note = "Busqué referencias de «" + subject
                        + "», pero no encontré una que pudiera usar para un dibujo reconocible. "
                        + "No sustituí tu petición por un icono de mi repertorio.";
                motor.literalDrawingReply.set(note);
                salve.core.trace.ExecutionTrace.note("DIBUJO NO COMPLETADO", note);
                return " | " + note;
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
                return " | " + motor.referenceNote + (noSearchRequested() ? " No buscaste en internet por petición explícita." : " En internet no encontraste una referencia buena (" + webFailure + ").")
                        + (revision.length() > 0 ? " PARTES:" + revision : "") + confianza;
            }

            if (again && !request.improve && !noSearchRequested())
                return " | DIBUJO: no pudiste encontrar referencias de «" + subject + "» (" + motor.referenceFailure + "). Díselo y pide una foto.";
            // 2) Sin referencia útil: lo dibuja ella pensando sus partes, y se mira el resultado.
            salve.sketch.SketchScene own = seguirPlan && "imaginar_primero".equals(plan.variant("estrategia"))
                    ? null : componerDibujo(subject, concept, request.wish);
            if (own != null) {
                if (seguirPlan) esperarVeredicto(plan, subject);
                StringBuilder revision = new StringBuilder();
                if (request.improve) {
                    own = revisarPartes(own, subject, concept, library, revision);
                    own = corregirEnBucle(own, subject, concept, library, revision);
                }
                empezarDibujo(own);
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
                return " | ACCION_REALIZADA: ya estás dibujando " + scene.title + "; Bryan lo ve aparecer en la pantalla y en el chat. "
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

    /** Compose the complete local brief directly; no single-icon or web fallback, no learned motif. */
    private String dibujarComposicionOriginal(String brief) {
        registrarPeticionDibujo(brief, "Composición original: encargo completo, sin referencias externas.");
        if (motor.llm == null) return originalSketchReply("No tengo el modelo local preparado para componer el dibujo.");
        if (DeviceModelMemory.severeHeat(motor.context))
            return originalSketchReply("El dispositivo está demasiado caliente para iniciar la composición. Inténtalo cuando se enfríe.");
        try {
            motor.estado("Imaginando toda la composición…");
            salve.sketch.FilledPrimitiveComposition filled = salve.sketch.FilledPrimitiveComposition.parse(brief);
            boolean closedPrimitiveList = salve.sketch.CompositionGeometryEvidence.isClosedList(brief);
            ModelResult first = closedPrimitiveList ? motor.llm.generateClosedPrimitiveProgram(brief, "")
                    : motor.llm.generateResult(salve.sketch.OriginalSketchRequest.prompt(brief, ""), SalveLLM.Role.CREADOR);
            if (originalSketchCancelled(first)) return originalSketchReply("El dibujo se canceló.");
            if (closedPrimitiveList && first != null && first.isSuccess() && "none".equals(first.getText().trim())) {
                salve.core.trace.ExecutionTrace.note("LISTA GEOMÉTRICA", "El modelo se abstuvo explícitamente sin proponer coordenadas.");
                return originalSketchReply("No pude proponer las coordenadas de la lista; no inventé trazos de sustitución.");
            }
            salve.sketch.ShapeProgram.Result shapes = first != null && first.isSuccess()
                    ? salve.sketch.ShapeProgram.parse(first.getText()) : null;
            registrarGeometriaOriginal(brief, shapes, "PRIMER PROGRAMA", first);
            salve.sketch.ShapeProgram.Result exact = salve.sketch.CompositionGeometryEvidence.fitClosedList(brief, shapes);
            // A closed geometric list requires no invented scene graph. One bounded
            // retry of actual primitives is sufficient; missing forms stay missing.
            if (exact == null && closedPrimitiveList) {
                if (DeviceModelMemory.severeHeat(motor.context))
                    return originalSketchReply("No pude verificar la lista geométrica y el dispositivo necesita enfriarse. No generé otros trazos.");
                String correction = shapes == null
                        ? "No hubo un programa válido."
                        : salve.sketch.CompositionGeometryEvidence.check(brief, shapes.strokes).summary();
                ModelResult retry = motor.llm.generateClosedPrimitiveProgram(brief,
                        correction + " Elige coordenadas válidas y distintas. No añadas ninguna forma ni encabezado.");
                if (originalSketchCancelled(retry)) return originalSketchReply("El dibujo se canceló.");
                shapes = retry != null && retry.isSuccess() ? salve.sketch.ShapeProgram.parse(retry.getText()) : null;
                registrarGeometriaOriginal(brief, shapes, "SEGUNDO PROGRAMA", retry);
                exact = salve.sketch.CompositionGeometryEvidence.fitClosedList(brief, shapes);
                if (exact == null) return originalSketchReply("No conseguí verificar todas las figuras y posiciones de la lista. No inventé las formas que faltaban ni recuperé un motivo anterior.");
            }
            boolean verifiedList = exact != null;
            if (verifiedList) {
                salve.core.trace.ExecutionTrace.note("LISTA GEOMÉTRICA", "Seleccioné " + exact.shapes + " trazos existentes de " + shapes.shapes + "; rechazados en la generación: " + shapes.rejected + ". Verifiqué la geometría solicitada sin generar otros trazos.");
                if (exact.centerRescale()<1.0)
                    salve.core.trace.ExecutionTrace.note("AJUSTE DE TAMANO", "Reduje sólo el contorno central existente por un factor lineal uniforme de "
                            + String.format(java.util.Locale.ROOT, "%.3f", exact.centerRescale())
                            + " para respetar el tamaño pequeño solicitado. Conservé orientación y proporciones; no inventé trazos.");
                shapes = exact;
            }
            boolean usable = shapes != null && shapes.isUsable();
            salve.sketch.ShapeProgram.Result placedFirst =
                    verifiedList ? null : salve.sketch.CompositionGeometryEvidence.repairRows(brief, shapes);
            boolean boxesAdjusted = placedFirst != null;
            if (placedFirst != null) {
                shapes = placedFirst; usable = true;
                salve.core.trace.ExecutionTrace.note("PLANO ORIGINAL",
                        "Separé las filas con cajas de los trazos existentes; no generé formas nuevas.");
            }
            salve.sketch.CompositionGeometryEvidence.Result geometry =
                    salve.sketch.CompositionGeometryEvidence.check(brief, usable ? shapes.strokes : null);
            salve.sketch.SketchTalk.Look review = null;
            boolean reviewAttempted = false;
            boolean heatDeferred = false;
            // Do the independent geometric check before invoking the visual model. A known
            // spatial defect already provides feedback and does not justify a projector reload.
            if (verifiedList) {
                reviewAttempted = true; // objective closed-list check, no visual inference
                heatDeferred = DeviceModelMemory.severeHeat(motor.context);
            } else if (salve.sketch.OriginalSketchRequest.reviewBeforeCorrection(usable, geometry.failures())) {
                if (heatDeferred || DeviceModelMemory.severeHeat(motor.context)) heatDeferred = true;
                else {
                    reviewAttempted = true;
                    review = revisarComposicionOriginal(brief, shapes);
                }
            } else if (usable) {
                salve.core.trace.ExecutionTrace.note("COMPOSICIÓN ORIGINAL",
                        "Detecté un incumplimiento geométrico antes de activar la revisión visual.");
            }
            if (originalSketchCancelled(null)) return originalSketchReply("El dibujo se canceló.");
            int grade = salve.sketch.OriginalSketchRequest.reviewRank(review);
            boolean retried = false;
            if (!verifiedList && salve.sketch.OriginalSketchRequest.needsCorrection(usable, geometry.failures(), grade)) {
                if (heatDeferred || DeviceModelMemory.severeHeat(motor.context)) heatDeferred = true;
                else {
                    motor.estado("Intentando completar o corregir los trazos…");
                    String feedback = !usable ? "El programa no produjo suficientes formas geométricas válidas."
                            : geometry.failures() > 0 ? geometry.summary()
                            : review == null || review.seen.isEmpty() ? "No se ven todos los requisitos." : review.seen;
                    // Reuse the scene graph and part fitting on the correction, even without an image.
                    // The model proposes the boxes and its own strokes; the geometry checker remains independent.
                    motor.estado("Imaginando cajas para situar cada parte…");
                    ModelResult plan = motor.llm.generateLocalResult(
                            salve.sketch.ObservedComposition.imaginationPrompt(brief, feedback),
                            SalveLLM.Role.CREADOR, null);
                    if (originalSketchCancelled(plan)) return originalSketchReply("El dibujo se canceló.");
                    salve.sketch.ObservedComposition composition = plan != null && plan.isSuccess()
                            ? salve.sketch.ObservedComposition.from(salve.core.visual.SceneGraph.parse(plan.getText()), 1f) : null;
                    salve.core.trace.ExecutionTrace.note("PLANO ORIGINAL", composition == null
                            ? "No pude proponer cajas válidas; intento directo."
                            : "Partes propuestas: " + composition.partCount() + "; posiciones y tamaños imaginados.");
                    // Thermal status can change during the planning inference.
                    if (heatDeferred || DeviceModelMemory.severeHeat(motor.context)) heatDeferred = true;
                    else {
                        ModelResult retry = motor.llm.generateLocalResult(composition == null
                                ? salve.sketch.OriginalSketchRequest.prompt(brief, feedback)
                                : composition.originalDrawingPrompt(brief), SalveLLM.Role.CREADOR, null);
                        if (originalSketchCancelled(retry)) return originalSketchReply("El dibujo se canceló.");
                        salve.sketch.ShapeProgram.Result rawRetry = retry != null && retry.isSuccess()
                                ? salve.sketch.ShapeProgram.parse(retry.getText()) : null;
                        registrarGeometriaOriginal(brief, rawRetry, "SEGUNDO PROGRAMA", retry);
                        salve.sketch.ShapeProgram.Result second = composition == null ? rawRetry : composition.place(rawRetry);
                        if (composition != null && second == null)
                            salve.core.trace.ExecutionTrace.note("PLANO ORIGINAL", "Las partes trazadas no encajan con el plano; se conserva el primer intento si es válido.");
                        if (second != null && second.isUsable()) {
                            salve.sketch.ShapeProgram.Result placedSecond =
                                    salve.sketch.CompositionGeometryEvidence.repairRows(brief, second);
                            if (placedSecond != null) {
                                second = placedSecond;
                                salve.core.trace.ExecutionTrace.note("PLANO ORIGINAL",
                                        "Ajusté las filas del candidato; conservé sus trazos y proporciones.");
                            }
                            salve.sketch.CompositionGeometryEvidence.Result secondGeometry =
                                    salve.sketch.CompositionGeometryEvidence.check(brief, second.strokes);
                            salve.sketch.OriginalSketchRequest.GeometryChoice choice =
                                    salve.sketch.OriginalSketchRequest.compareGeometry(usable, geometry.failures(), secondGeometry.failures());
                            if (choice == salve.sketch.OriginalSketchRequest.GeometryChoice.SECOND) {
                                // Geometry wins irrespective of model opinions about the rejected draft.
                                shapes = second; review = null; reviewAttempted = false;
                                geometry = secondGeometry; usable = true; retried = true;
                                boxesAdjusted = placedSecond != null;
                            } else if (choice == salve.sketch.OriginalSketchRequest.GeometryChoice.REVIEW_BOTH) {
                                // A genuine tie still needs the old visual comparison when possible.
                                if (!reviewAttempted) {
                                    if (heatDeferred || DeviceModelMemory.severeHeat(motor.context)) heatDeferred = true;
                                    else {
                                        reviewAttempted = true;
                                        review = revisarComposicionOriginal(brief, shapes);
                                        if (originalSketchCancelled(null)) return originalSketchReply("El dibujo se canceló.");
                                        grade = salve.sketch.OriginalSketchRequest.reviewRank(review);
                                    }
                                }
                                if (heatDeferred || DeviceModelMemory.severeHeat(motor.context)) heatDeferred = true;
                                else {
                                    salve.sketch.SketchTalk.Look after = revisarComposicionOriginal(brief, second);
                                    if (originalSketchCancelled(null)) return originalSketchReply("El dibujo se canceló.");
                                    if (salve.sketch.OriginalSketchRequest.preferOnTie(grade,
                                            salve.sketch.OriginalSketchRequest.reviewRank(after))) {
                                        shapes = second; review = after; reviewAttempted = true;
                                        geometry = secondGeometry; usable = true; retried = true;
                                        boxesAdjusted = placedSecond != null;
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (!usable) return originalSketchReply(heatDeferred
                    ? "El dispositivo está demasiado caliente para continuar la composición. No tengo trazos válidos para mostrarte."
                    : "No conseguí componer trazos válidos para toda la escena. No voy a sustituirla por un icono.");
            // Only the chosen candidate requires visual review after a decisive geometry result.
            if (!reviewAttempted) {
                if (heatDeferred || DeviceModelMemory.severeHeat(motor.context)) heatDeferred = true;
                else review = revisarComposicionOriginal(brief, shapes);
            }
            if (originalSketchCancelled(null)) return originalSketchReply("El dibujo se canceló.");
            if (heatDeferred) salve.core.trace.ExecutionTrace.note("COMPOSICIÓN ORIGINAL",
                    "Omití inferencias adicionales por estado térmico severo; el boceto no se da por completo.");
            salve.sketch.SketchScene scene = filled == null ? salve.sketch.SketchScene.originalPreview(shapes)
                    : salve.sketch.SketchScene.filledOriginalPreview(shapes, filled);
            if (scene == null) return originalSketchReply("No pude preparar el boceto de la composición.");
            if (filled != null) salve.core.trace.ExecutionTrace.note("RELLENO GEOMÉTRICO",
                    scene.paintRegions.size() + " interiores delimitados por los propios contornos; colores pedidos literalmente.");
            empezarDibujo(scene);
            int finalGrade = salve.sketch.OriginalSketchRequest.reviewRank(review);
            String assessment = verifiedList ? "Verifiqué las cantidades y posiciones de la lista geométrica cerrada; no hice revisión visual adicional." : geometry.failures() > 0
                    ? geometry.summary() + " No puedo dar por completo el dibujo, aunque mi revisión visual crea reconocerlo."
                    : finalGrade == 0 ? "No pude comprobar visualmente todos los requisitos."
                    : finalGrade == 3 ? "Mi revisión visual estima que se reconocen los elementos solicitados."
                    : "Mi revisión visual indica que todavía faltan elementos o posiciones.";
            if (geometry.checks > 0 && geometry.failures() == 0) assessment = geometry.summary() + " " + assessment;
            String note = "Compuse este boceto con mi modelo local, sin copiar un icono ni buscar otra imagen. "
                    + assessment + (filled == null ? "" : " Apliqué los colores solicitados al interior de cada contorno validado. ") + (geometry.failures() == 0 && review != null && !review.seen.isEmpty() ? " Veo: " + review.seen + "." : "")
                    + (retried ? " Elegí el segundo intento al comparar sus trazos." : "")
                    + (boxesAdjusted ? " Ajusté las cajas de mis propios trazos para respetar las filas." : "")
                    + (heatDeferred ? " Aplacé inferencias adicionales por el estado térmico del dispositivo." : "")
                    + " Lo muestro como boceto temporal; mi autoevaluación visual no es una validación independiente.";
            salve.core.trace.ExecutionTrace.note("COMPOSICIÓN ORIGINAL", "Formas válidas: " + shapes.shapes
                    + "; rechazadas: " + shapes.rejected + "; partes: " + shapes.parts.size() + "; grado visual: " + finalGrade
                    + "; recuentos geométricos: " + geometry.checks + "; incumplimientos geométricos: " + geometry.failures());
            if (!geometry.measurements().isEmpty())
                salve.core.trace.ExecutionTrace.note("MEDIDAS GEOMÉTRICAS",
                        "Coordenadas y dimensiones en unidades del lienzo normalizado 0..1000; área de caja, no área rellena.\n"
                        + geometry.measurements());
            return originalSketchReply(note);
        } catch (Exception | OutOfMemoryError unavailable) {
            return originalSketchReply("No pude terminar los trazos de esta composición.");
        }
    }

    private void registrarGeometriaOriginal(String brief, salve.sketch.ShapeProgram.Result raw, String stage, ModelResult result) {
        if (raw == null) {
            salve.core.trace.ExecutionTrace.note(stage, "Sin trazos; estado del modelo: " + (result == null ? "ausente" : result.getStatus().name()));
            return;
        }
        salve.sketch.CompositionGeometryEvidence.Result geometry =
                salve.sketch.CompositionGeometryEvidence.check(brief, raw.strokes);
        salve.core.trace.ExecutionTrace.note(stage, raw.diagnostics() + "; controles geométricos=" + geometry.checks
                + "; fallos=" + geometry.failures() + "; " + salve.sketch.CompositionGeometryEvidence.closedListDiagnostic(brief,raw) + (geometry.measurements().isEmpty() ? "" : "\n" + geometry.measurements()));
    }

    private boolean originalSketchCancelled(ModelResult result) {
        return motor.closed || !motor.isVoiceContextCurrent()
                || (result != null && result.getStatus() == ModelResult.Status.CANCELLED);
    }

    private salve.sketch.SketchTalk.Look revisarComposicionOriginal(String brief, salve.sketch.ShapeProgram.Result shapes) {
        if (!motor.llm.supportsVision() || originalSketchCancelled(null)
                || DeviceModelMemory.severeHeat(motor.context)) return null;
        Bitmap image = null;
        try {
            motor.estado("Revisando si están todas las partes de la composición…");
            image = pintarTrazos(shapes.strokes);
            ModelResult review = motor.llm.generateImageResult(salve.sketch.OriginalSketchRequest.reviewPrompt(brief), image);
            return review != null && review.isSuccess()
                    ? salve.sketch.SketchTalk.parseLook(review.getText(), brief) : null;
        } catch (Exception | OutOfMemoryError unavailable) { return null; }
        finally { if (image != null) image.recycle(); }
    }

    private String originalSketchReply(String message) {
        motor.literalDrawingReply.set(message);
        return " | " + message;
    }

    /** A public image already viewed in this conversation: make and compare a new sketch locally,
     * without searching for another image, tracing pixels, or replacing any learned drawing. */
    private String dibujarReferenciaObservada(String entrada) {
        registrarPeticionDibujo(entrada, "Boceto de la referencia visual ya observada. Sin nuevas búsquedas.");
        salve.core.research.RecentPublicVisualReference.Item ref = motor.mesaInvestigacion.lastVisualForSketch();
        if (ref == null) return observedSketchFailure("Ya no tengo los píxeles de la imagen anterior. Vuelve a mostrarme esa imagen y podré intentar dibujarla, sin buscar otra.");
        if (motor.llm == null || !motor.llm.supportsVision())
            return observedSketchFailure("No tengo visión local disponible para comparar el boceto con la imagen original.");
        Bitmap source = null;
        try {
            byte[] encoded = ref.pixelsEncoded();
            android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeByteArray(encoded, 0, encoded.length, bounds);
            if (bounds.outWidth < 64 || bounds.outHeight < 64 || bounds.outWidth > 8192 || bounds.outHeight > 8192
                    || (long) bounds.outWidth * bounds.outHeight > 25_000_000L)
                return observedSketchFailure("La imagen original ya no se puede abrir dentro de los límites seguros.");
            android.graphics.BitmapFactory.Options opt = new android.graphics.BitmapFactory.Options();
            opt.inSampleSize = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / opt.inSampleSize > 768) opt.inSampleSize *= 2;
            opt.inPreferredConfig = Bitmap.Config.ARGB_8888;
            source = android.graphics.BitmapFactory.decodeByteArray(encoded, 0, encoded.length, opt);
            if (source == null) return observedSketchFailure("No pude abrir los píxeles de la imagen original.");
            motor.estado("Mirando la referencia original y creando mis propios trazos…");
            salve.core.trace.ExecutionTrace.note("REFERENCIA ORIGINAL REUTILIZADA", ref.pageUrl + "\n" + ref.imageUrl);
            // Build an image-relative plan with the existing scene graph, then let the model create its own strokes.
            motor.estado("Separando el contorno y los detalles visibles…");
            ModelResult layout = motor.llm.generateObservedLayout(salve.sketch.ObservedComposition.observationPrompt(), source);
            if (motor.closed || !motor.isVoiceContextCurrent() || (layout != null && layout.getStatus() == ModelResult.Status.CANCELLED))
                return observedSketchFailure("El boceto fue cancelado o el dispositivo necesita descansar.");
            salve.sketch.ObservedComposition composition = layout != null && layout.isSuccess()
                    ? salve.sketch.ObservedComposition.from(salve.core.visual.SceneGraph.parse(layout.getText()),
                        (float) source.getWidth() / source.getHeight()) : null;
            salve.core.trace.ExecutionTrace.note("PLANO VISUAL", composition == null
                    ? "No pude separar las partes; intento un boceto directo."
                    : "Partes visibles propuestas: " + composition.partCount() + "; posiciones y tamaños relativos.");
            motor.estado("Dibujando mis propios trazos…");
            ModelResult first = composition == null
                    ? motor.llm.generateImageResult(salve.sketch.ObservedSketchReview.drawingPrompt(null), source)
                    : motor.llm.generateObservedPartDrawing(composition.drawingPrompt(), source, composition);
            salve.sketch.ShapeProgram.Result raw = first != null && first.isSuccess()
                    ? salve.sketch.ShapeProgram.parse(first.getText()) : null;
            salve.sketch.ShapeProgram.Result shapes = composition == null ? raw : composition.place(raw);
            if (motor.closed || !motor.isVoiceContextCurrent()) return observedSketchFailure("El boceto fue cancelado.");
            if (shapes == null || !shapes.isUsable()) {
                salve.core.trace.ExecutionTrace.note("VALIDACIÓN DE TRAZOS", raw == null
                        ? "Sin resultado válido; estado " + (first == null ? "ausente" : first.getStatus().name())
                        : "Formas válidas: " + raw.shapes + "; rechazadas: " + raw.rejected + "; partes etiquetadas: " + raw.parts.size()
                          + (composition == null ? "" : "; partes propuestas: " + composition.partCount()));
                return observedSketchFailure("Miré la imagen original, pero no pude completar los trazos y partes con suficiente validez. No afirmo haberla dibujado.");
            }
            salve.sketch.ObservedSketchReview review = compareObservedSketch(source, shapes);
            boolean improved = false;
            if (composition == null && review != null && review.grade != salve.sketch.ObservedSketchReview.Grade.MATCH
                    && !motor.closed && motor.isVoiceContextCurrent()) {
                motor.estado("Intento corregir las diferencias mirando la misma imagen…");
                ModelResult retry = motor.llm.generateImageResult(salve.sketch.ObservedSketchReview.drawingPrompt(review), source);
                salve.sketch.ShapeProgram.Result second = retry != null && retry.isSuccess()
                        ? salve.sketch.ShapeProgram.parse(retry.getText()) : null;
                if (second != null && second.isUsable() && !motor.closed && motor.isVoiceContextCurrent()) {
                    salve.sketch.ObservedSketchReview after = compareObservedSketch(source, second);
                    if (after != null && after.improves(review)) {
                        shapes = second; review = after; improved = true;
                    }
                }
            }
            if (motor.closed || !motor.isVoiceContextCurrent()) return observedSketchFailure("El boceto fue cancelado.");
            salve.sketch.SketchScene scene = salve.sketch.SketchScene.observedPreview(shapes);
            if (scene == null) return observedSketchFailure("No pude preparar un boceto válido para mostrar.");
            String assessment = review == null ? "No pude validar una comparación visual."
                    : "Mi autoevaluación visual: " + review.grade.name() + ". Diferencia observada: " + review.difference + ".";
            String note = "Compuse un boceto propio de la imagen original sin buscar otra: " + shapes.shapes
                    + " formas, " + shapes.strokes.size() + " trazos. "
                    + (composition == null ? "No conseguí un plano espacial válido; usé un boceto directo. "
                        : "Separé las partes y situé los trazos con las cajas que propuse al mirar la imagen. ")
                    + "Lo muestro temporalmente en pantalla y en el chat. "
                    + assessment + (improved ? " Elegí mi segundo intento por la mejor autoevaluación." : "")
                    + " Es una valoración del modelo, no una prueba independiente de fidelidad. No lo guardé como habilidad validada.";
            empezarDibujo(scene);
            motor.literalDrawingReply.set(note);
            salve.core.trace.ExecutionTrace.note("BOCETO OBSERVADO", "Trazos: " + shapes.strokes.size() + "; "
                    + assessment + "; revisión elegida: " + improved + "; fuente original: " + ref.imageUrl);
            return " | " + note;
        } catch (Exception | OutOfMemoryError unavailable) {
            return observedSketchFailure("No pude completar el dibujo y la comparación de la imagen original.");
        } finally { if (source != null) source.recycle(); }
    }

    private String observedSketchFailure(String message) {
        motor.literalDrawingReply.set(message);
        salve.core.trace.ExecutionTrace.note("BOCETO NO COMPLETADO", message);
        return " | " + message;
    }

    private salve.sketch.ObservedSketchReview compareObservedSketch(Bitmap original, salve.sketch.ShapeProgram.Result shapes) {
        Bitmap sketch = null, comparison = null;
        try {
            motor.estado("Comparando mis trazos con la imagen original…");
            sketch = pintarTrazos(shapes.strokes);
            comparison = Bitmap.createBitmap(896, 448, Bitmap.Config.ARGB_8888);
            android.graphics.Canvas c = new android.graphics.Canvas(comparison);
            c.drawColor(android.graphics.Color.WHITE);
            android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
            fitPanel(c, original, 0, p);
            fitPanel(c, sketch, 448, p);
            ModelResult result = motor.llm.generateObservedSketchReview(salve.sketch.ObservedSketchReview.prompt(), comparison);
            salve.sketch.ObservedSketchReview review = result != null && result.isSuccess()
                    ? salve.sketch.ObservedSketchReview.parse(result.getText()) : null;
            salve.core.trace.ExecutionTrace.note("COMPARACIÓN VISUAL", review == null
                    ? (result == null ? "Sin resultado" : result.isSuccess() ? "Formato de revisión inválido" : "Estado: " + result.getStatus().name())
                    : review.grade.name() + ": " + review.difference);
            return review;
        } catch (RuntimeException | OutOfMemoryError unavailable) {
            salve.core.trace.ExecutionTrace.note("COMPARACIÓN VISUAL", "No se pudo completar; se conserva el intento anterior.");
            return null;
        } finally {
            if (sketch != null) sketch.recycle();
            if (comparison != null) comparison.recycle();
        }
    }

    private static void fitPanel(android.graphics.Canvas c, Bitmap bitmap, int left, android.graphics.Paint paint) {
        float scale = Math.min(432f / bitmap.getWidth(), 432f / bitmap.getHeight());
        float w = bitmap.getWidth() * scale, h = bitmap.getHeight() * scale;
        float x = left + (448 - w) / 2f, y = (448 - h) / 2f;
        c.drawBitmap(bitmap, null, new android.graphics.RectF(x, y, x + w, y + h), paint);
    }

    /**
     * «¿Por qué lo dibujaste así?», «no se parece a un gorila», «mira tu dibujo»: contesta con su diario
     * de dibujo (cómo lo entendió, de dónde salieron las líneas, qué vio al mirarlo), no con una invención.
     */
    String hablarDeMiDibujo(String entrada) {
        salve.sketch.SketchTalk.Kind talk = salve.sketch.SketchTalk.parse(entrada);
        salve.sketch.SketchScene last = lastDrawnScene;
        if (talk == salve.sketch.SketchTalk.Kind.NONE || last == null) return "";
        String subject = salve.sketch.SketchRequest.cleanName(last.title);
        // «Está feo» o «¿por qué es así?» sólo hablan del dibujo si es reciente o lo nombran.
        String said = salve.sketch.SketchLibrary.normalize(entrada);
        boolean aboutIt = said.contains("dibuj") || said.contains(salve.sketch.SketchLibrary.normalize(subject))
                || System.currentTimeMillis() - motor.lastDrawnAt < 15 * 60_000L;
        if (!aboutIt) return "";
        salve.sketch.SketchJournal journal = salve.sketch.Sketches.journal(motor.context);
        if (talk == salve.sketch.SketchTalk.Kind.WHY) {
            salve.core.trace.ExecutionTrace.begin(motor.context, "Revisión de dibujo", entrada);
            salve.core.trace.ExecutionTrace.note("CONTEXTO DE LA TAREA", "Se revisa la versión visible de «" + last.title + "».");
            motor.literalDrawingReply.set(salve.sketch.SketchExecutionNote.describe(last, journal));
            return "";
        }
        boolean forgotten = false;
        if (talk == salve.sketch.SketchTalk.Kind.CRITIQUE) {
            journal.feedback(subject, entrada);
            forgotten = olvidarVersionRechazada(last);
        }
        String facts = journal.explain(subject);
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
                    : talk == salve.sketch.SketchTalk.Kind.MEANING
                    ? " Responde la pregunta sobre el significado de las formas del dibujo existente. Distingue lo que consta en las notas de una interpretación nueva de lo que ves. No atribuyas a la creación original una intención no documentada ni digas que has dibujado otra versión."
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
        if (request == null || request.kind == salve.sketch.PhotoSketchRequest.Kind.NONE || foto == null || foto.isRecycled()) return null;
        salve.sketch.ImageTracer.Result traced;
        Bitmap small = null;
        try {
            boolean learn = request.kind == salve.sketch.PhotoSketchRequest.Kind.LEARN;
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
        String name = request.kind == salve.sketch.PhotoSketchRequest.Kind.LEARN ? request.name
                : "tu foto de las " + new java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT).format(new java.util.Date());
        salve.sketch.SketchScene scene;
        try { scene = salve.sketch.Sketches.learn(motor.context, name, traced.strokes, traced.aspect, "photo"); }
        catch (java.io.IOException | RuntimeException error) {
            Log.w(MotorConversacional.TAG, "No se pudo guardar el dibujo aprendido", error);
            motor.photoSketchContext = "DIBUJO: analizaste la foto pero no pudiste guardar lo aprendido.";
            return "He analizado la foto, pero no he podido guardar el dibujo. Inténtalo de nuevo.";
        }
        boolean learned = request.kind == salve.sketch.PhotoSketchRequest.Kind.LEARN;
        String photoHow = "analicé la geometría de la foto (" + traced.geometry.describe() + ")"
                + (learned ? " y la guardé en mi repertorio con ese nombre" : "");
        motor.registrarAccion(salve.core.mind.SelfActionLog.Kind.LEARN_PHOTO, scene.title, photoHow);
        salve.sketch.SketchJournal.Attempt photoAttempt = new salve.sketch.SketchJournal.Attempt();
        photoAttempt.drawingFingerprint = salve.sketch.SketchExecutionNote.fingerprint(scene);
        photoAttempt.source = "photo"; photoAttempt.how = "tracé las líneas de la foto que me enviaste: " + photoHow + ".";
        salve.sketch.Sketches.journal(motor.context).record(scene.title, photoAttempt);
        empezarDibujo(scene);
        motor.photoSketchContext = "GEOMETRIA_DE_LA_FOTO: " + traced.geometry.describe()
                + " ACCION_REALIZADA: has analizado esa geometría y ya estás trazando sus líneas"
                + (learned ? "; has aprendido a dibujar «" + scene.title + "» y a partir de ahora lo tienes en tu repertorio"
                           + " (si te piden otro, lo dibujas así)" : "")
                + ". Comenta brevemente qué formas ves y lo que estás dibujando.";
        return (learned ? "Aprendido: ya sé dibujar " + scene.title + ". " : "")
                + "He analizado sus líneas: " + traced.geometry.describe() + " Mira cómo lo trazo.";
    }

    /** ¿Se estaba hablando de un dibujo hace poco? */
    boolean dibujoReciente() {
        long last = Math.max(motor.lastDrawnAt, motor.lastSketchAskedAt);
        return last > 0 && System.currentTimeMillis() - last < 15 * 60_000L;
    }

    /**
     * Se dibuja a sí misma (y a Bryan) con sus propias referencias: su cuerpo actual del Vestuario
     * (base.png) y la foto más reciente de Bryan en su memoria visual. Juntos, uno al lado del otro.
     * @return la nota para el modelo, o null si no pudo y debe seguir el camino normal
     */
    String dibujarRetratoPropio(salve.sketch.SelfPortraitRequest who, String wish) {
        motor.estado("Mirando mis propias imágenes" + (who.bryan ? " y tu foto" : "") + " para dibujar" + (who.together() ? "nos" : "")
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
        try { scene = salve.sketch.Sketches.learn(motor.context, title, lines, traced.aspect, "photo"); }
        catch (java.io.IOException | RuntimeException error) {
            Log.w(MotorConversacional.TAG, "No se pudo guardar el retrato propio", error);
            return null;
        }
        String sources = (ella != null ? "tu cuerpo actual del Vestuario" : "")
                + (ella != null && el != null ? " y " : "") + (el != null ? "la foto más reciente de Bryan en tu memoria visual" : "");
        String how = "Usé mis propias imágenes como referencia: " + sources + ". Tracé sus contornos: " + traced.geometry.describe()
                + "; " + mine.describe() + ".";
        salve.core.trace.ExecutionTrace.note("RETRATO PROPIO", how);
        salve.sketch.SketchJournal.Attempt attempt = new salve.sketch.SketchJournal.Attempt();
        attempt.drawingFingerprint = salve.sketch.SketchExecutionNote.fingerprint(scene);
        attempt.source = "self"; attempt.how = how; attempt.reference = sources; attempt.wish = wish;
        salve.sketch.Sketches.journal(motor.context).record(title, attempt);
        motor.registrarAccion(salve.core.mind.SelfActionLog.Kind.LEARN_PHOTO, title, how);
        lastSketchSubject = title;
        motor.turnSketchStatus = "Referencia propia: " + sources + "; " + mine.describe() + ".";
        empezarDibujo(scene);
        return "ACCION_REALIZADA: para dibujar " + (ella != null && el != null ? "a Bryan y a ti juntos" : ella != null ? "a ti misma" : "a Bryan")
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
        try {
            salve.core.visual.VisualMemoryStore store = new salve.core.visual.VisualMemoryRepository(motor.context).store;
            for (salve.core.visual.VisualMemoryRecord v : store.list()) { // de la más reciente a la más antigua
                if (v == null || v.personName == null) continue;
                String first = salve.core.visual.VisualMemoryRecord.normalize(v.personName.trim().split("\\s+")[0]);
                if (!first.equals("bryan")) continue;
                java.io.File file = store.imageFile(v.id);
                if (file == null || !file.isFile()) continue;
                byte[] bytes = java.nio.file.Files.readAllBytes(file.toPath());
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inSampleSize = 2;
                Bitmap photo = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
                if (photo == null) continue;
                float[] box = dondeEsta(bytes, "persona");
                if (box != null) {
                    int x = Math.round(box[0] * photo.getWidth()), y = Math.round(box[1] * photo.getHeight());
                    int cw = Math.round((box[2] - box[0]) * photo.getWidth()), ch = Math.round((box[3] - box[1]) * photo.getHeight());
                    if (cw > 16 && ch > 16 && x >= 0 && y >= 0 && x + cw <= photo.getWidth() && y + ch <= photo.getHeight()) {
                        Bitmap crop = Bitmap.createBitmap(photo, x, y, cw, ch);
                        if (crop != photo) photo.recycle();
                        photo = crop;
                    }
                }
                return photo;
            }
        } catch (java.io.IOException | RuntimeException | OutOfMemoryError ignored) { }
        return null;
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
        ultimaMirada = null; // no lo ha mirado: el veredicto será el de Bryan
        try {
            motor.estado("Dibujando «" + subject + "» a partir de mi icono de líneas…");
            salve.sketch.SketchScene scene = salve.sketch.Sketches.learn(motor.context, subject, icon.strokes(), icon.aspect, "icon");
            String how = "Usé un icono de líneas que llevo dentro («" + icon.name + "», de Tabler Icons, licencia MIT): "
                    + "líneas limpias, sin el ruido de calcar una foto.";
            salve.sketch.SketchJournal.Attempt attempt = new salve.sketch.SketchJournal.Attempt();
            attempt.drawingFingerprint = salve.sketch.SketchExecutionNote.fingerprint(scene);
            attempt.source = "icon"; attempt.how = how; attempt.reference = icon.name;
            salve.sketch.Sketches.journal(motor.context).record(subject, attempt);
            salve.core.trace.ExecutionTrace.note("REFERENCIA — ICONO DE LÍNEAS", how);
            motor.turnSketchStatus = "Referencia: icono «" + icon.name + "» (Tabler Icons).";
            motor.referenceNote = "ACCION_REALIZADA: para dibujar «" + subject + "» usaste un icono de líneas que llevas dentro («"
                    + icon.name + "»), limpio y reconocible; ya lo estás trazando." + ESTILO_DIBUJO;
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
        if (scene == null || motor.llm == null || !motor.llm.supportsVision()) return scene;
        boolean triedIcon = false;
        for (int round = 1; round <= salve.sketch.SelfCritique.MAX_ROUNDS; round++) {
            List<String> names = salve.sketch.SelfCritique.nameable(scene.parts, subject);
            salve.sketch.SelfCritique.Verdict verdict;
            Bitmap image = null;
            try {
                motor.estado("Mirando mi dibujo para corregirlo (vuelta " + round + ")…");
                image = pintarTrazos(scene.strokes);
                ModelResult r = motor.llm.generateImageResult(salve.sketch.SelfCritique.prompt(subject, names), image);
                if (r == null || !r.isSuccess()) break;
                verdict = salve.sketch.SelfCritique.parse(r.getText(), names);
                salve.core.trace.ExecutionTrace.note("AUTOCRÍTICA — VUELTA " + round, r.getText().trim());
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
                    fixed = dibujarIcono(subject, concept);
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
                        try { fixed = salve.sketch.Sketches.learn(motor.context, scene.title, c.strokes, c.aspect, "model", c.parts); }
                        catch (java.io.IOException | RuntimeException error) { fixed = null; }
                        if (fixed != null) how.append(" Al mirarlo, «").append(verdict.worst).append("» estaba mal (")
                                .append(verdict.why).append("); la rehice.");
                    }
                }
            }
            if (fixed == null) break;
            scene = fixed;
        }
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
        salve.sketch.VisualConcept concept = entender(part, "");
        salve.sketch.SketchScene web = buscarReferenciaYDibujar(part, concept, "", true);
        if (web != null && distinta(web.strokes, old.size(), oldAspect)) return web.strokes;
        salve.sketch.SketchScene own = componerDibujo(part, concept, "");
        return own != null && distinta(own.strokes, old.size(), oldAspect) ? own.strokes : null;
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
            motor.estado("Dibujando primero «" + mainName + "»…");
            if (!add && request.references) {
                salve.sketch.VisualConcept plan = entender(mainName, request.wish);
                base = buscarReferenciaYDibujar(mainName, plan, request.wish, request.improve);
                if (base == null) {
                    String note = "Busqué una referencia para «" + mainName
                            + "», pero no conseguí un dibujo reconocible. No lo sustituí por mi repertorio.";
                    motor.literalDrawingReply.set(note);
                    salve.core.trace.ExecutionTrace.note("DIBUJO NO COMPLETADO", note);
                    return note;
                }
            } else {
                base = dibujarObjeto(mainName, request.wish, request.improve, library);
            }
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
        salve.sketch.Sketches.journal(motor.context).record(scene.title, attempt);
        salve.core.trace.ExecutionTrace.note("DIBUJO POR PARTES", how.toString());
        lastSketchSubject = scene.title;
        motor.lastSketchAskedAt = System.currentTimeMillis();
        motor.turnSketchStatus = how.toString();
        empezarDibujo(scene);
        return "ACCION_REALIZADA: " + (add ? "a tu dibujo de «" + mainName + "» le has añadido " : "has dibujado «" + mainName
                + "» con ") + String.join(" y ", request.parts) + ", cada parte en su sitio y a su tamaño: " + how
                + " Ya lo estás trazando parte por parte." + ESTILO_DIBUJO;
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
        motor.estado("Buscando cómo es «" + part + "»…");
        salve.sketch.SketchScene own = buscarReferenciaYDibujar(part, entender(part, ""), "", false);
        String source = "de una referencia";
        if (own == null) { own = componerDibujo(part, entender(part, ""), ""); source = "imaginada por partes"; }
        if (own == null) return null;
        how.append(" «").append(part).append("» ").append(source).append(';');
        return own.strokes;
    }

    /** Pregunta a su modelo dónde va una parte que no conoce («¿dónde va el reloj en una torre?»). */
    float[] dondeVa(String mainName, String part) {
        if (motor.llm == null) return null;
        try {
            motor.estado("Pensando dónde va «" + part + "» en «" + mainName + "»…");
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
            placed.add(new salve.sketch.PartPlan.Placed(part, desc, salve.sketch.PartPlan.attach(base.strokes, lines, box)));
            if (salve.sketch.PartPlan.paired(part))
                placed.add(new salve.sketch.PartPlan.Placed(part, desc,
                        salve.sketch.PartPlan.attach(base.strokes, lines, salve.sketch.PartPlan.mirrored(box))));
            how.append(" puse «").append(part).append("» ").append(why).append(" (")
                    .append(Math.round(box[0] * 100)).append(' ').append(Math.round(box[1] * 100)).append(' ')
                    .append(Math.round(box[2] * 100)).append(' ').append(Math.round(box[3] * 100)).append(" % de «")
                    .append(mainName).append("»);");
        }
        if (placed.isEmpty()) return null;
        salve.sketch.PartPlan.Combined c = salve.sketch.PartPlan.combine(base.strokes, base.parts, mainName, placed);
        try { return salve.sketch.Sketches.learn(motor.context, title, c.strokes, c.aspect, "model", c.parts); }
        catch (java.io.IOException | RuntimeException error) {
            Log.w(MotorConversacional.TAG, "No se pudo guardar el dibujo por partes", error);
            return null;
        }
    }

    /**
     * Se mira el dibujo y comprueba si tiene las partes que lo hacen reconocible (su concepto: una iglesia
     * lleva puerta y cruz). Lo que falte y sepa dibujar al momento, lo añade en su sitio.
     */
    salve.sketch.SketchScene revisarPartes(salve.sketch.SketchScene scene, String mainName, salve.sketch.VisualConcept concept,
                                           salve.sketch.SketchLibrary library, StringBuilder how) {
        if (scene == null || concept == null || motor.llm == null || !motor.llm.supportsVision()) return scene;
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
            motor.estado("Mirando si a mi «" + mainName + "» le falta alguna parte…");
            image = pintarTrazos(scene.strokes);
            ModelResult r = motor.llm.generateImageResult(salve.sketch.PartPlan.lookForPartsPrompt(mainName, asked), image);
            if (r == null || !r.isSuccess()) return scene;
            List<String> missing = salve.sketch.PartPlan.missing(r.getText(), asked);
            salve.core.trace.ExecutionTrace.note("REVISIÓN DE PARTES", "Busqué: " + asked + "\nVi: " + r.getText().trim());
            if (missing.isEmpty()) { how.append(" Al mirarlo vi que ya tenía ").append(String.join(", ", asked)).append('.'); return scene; }
            if (missing.size() > 2) missing = missing.subList(0, 2);
            StringBuilder added = new StringBuilder();
            salve.sketch.SketchScene fixed = conPartes(scene, mainName, missing, "", concept, library, scene.title, false, added);
            if (fixed == null) return scene;
            how.append(" Al mirarlo vi que le faltaba ").append(String.join(" y ", missing)).append(" y se lo añadí:").append(added);
            return fixed;
        } catch (Exception | OutOfMemoryError error) {
            Log.w(MotorConversacional.TAG, "No pudo revisar las partes", error);
            return scene;
        } finally { if (image != null) image.recycle(); }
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
        if (noSearchRequested()) {
            motor.referenceFailure = "no se buscó por petición explícita";
            motor.turnSketchStatus = "No busqué referencias por petición explícita.";
            salve.core.trace.ExecutionTrace.note("BÚSQUEDA NO EJECUTADA", "El usuario pidió no buscar otra imagen.");
            return null;
        }
        if (subject == null || subject.trim().isEmpty()) return null;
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
        motor.estado("Buscando referencias de «" + subject + "»: Google Imágenes en la ventana y Wikimedia Commons…");
        salve.core.trace.ExecutionTrace.note("INTENTO DE CONSULTA", "Google Imágenes y proveedores de referencias públicas. Tema: " + subject);
        StringBuffer googleWhy = new StringBuffer(); // lo escriben dos hilos
        java.util.concurrent.FutureTask<List<salve.core.web.SearchLive.Thumb>> google = new java.util.concurrent.FutureTask<>(() -> {
            StringBuilder why = new StringBuilder();
            List<salve.core.web.SearchLive.Thumb> seen = salve.core.web.SearchLive.lookAtImages(motor.context, subject, 22_000, why);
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
            okhttp3.Request request = new okhttp3.Request.Builder().url(url)
                    .header("User-Agent", "Salve/1.1 (https://github.com/bryanstevenriverabejarano-svg/Convert)").get().build();
            okhttp3.Response first;
            try { first = client.newCall(request).execute(); }
            catch (java.io.InterruptedIOException slow) {
                if (Thread.currentThread().isInterrupted()) throw slow; // se acabó el tiempo de la búsqueda
                first = client.newCall(request).execute(); // un reintento
            }
            try (okhttp3.Response response = first) {
                okhttp3.ResponseBody body = response.body();
                if (!response.isSuccessful() || body == null) throw new java.io.IOException("HTTP " + response.code());
                long declared = body.contentLength();
                if (declared > maxBytes) throw new java.io.IOException("Demasiado grande");
                java.io.InputStream in = body.byteStream();
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                byte[] buffer = new byte[16384]; int n;
                while ((n = in.read(buffer)) != -1) {
                    out.write(buffer, 0, n);
                    if (out.size() > maxBytes) throw new java.io.IOException("Demasiado grande");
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
        long deadline = System.currentTimeMillis() + 60_000;
        try {
            List<String> used = improving ? journal.usedReferences(subject) : java.util.Collections.emptyList();
            List<salve.sketch.ImageReferenceSearch.Candidate> commons;
            java.io.IOException commonsError = null;
            String translation = concept == null ? null : concept.english;
            if (translation != null && (!salve.core.identity.NetworkPrivacy.safeForNetwork(translation, known)
                    || !salve.sketch.DrawingRequestText.preservesExplicitName(subject, translation)))
                translation = null;
            try { commons = search.search(subject, translation, 7, used); }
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
                if (motor.closed || DeviceModelMemory.severeHeat(motor.context)
                        || (analyzed > 0 && System.currentTimeMillis() > deadline) || analyzed >= 6) break;
                try {
                    if (c.fromScreen()) salve.core.web.SearchLive.markImage(c.screenIndex, c.label(), false);
                    motor.estado("Analizando la referencia " + (analyzed + 1) + " de " + Math.min(6, candidates.size()) + ": «" + c.label()
                            + "» (" + c.source + ")…");
                    byte[] bytes = search.download(c, 3_000_000);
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
                    if (score > 0) scored.add(new Object[]{c, traced, score,
                            bytes});
                    if (c.drawing && score > 2.2f && scored.size() >= 2) break; // dos buenas siluetas bastan
                } catch (java.io.IOException | RuntimeException | OutOfMemoryError skip) {
                    failed++;
                    salve.core.trace.ExecutionTrace.note("REFERENCIA NO PROCESADA", c.label() + "\n" + skip.getClass().getSimpleName());
                    Log.w(MotorConversacional.TAG, "Referencia descartada: " + c.title, skip);
                }
            }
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
            // Geometry ranks possible contours; only the real SOURCE can prove provisional coverage.
            StringBuilder discarded = new StringBuilder();
            int selected = -1;
            salve.sketch.ReferenceCoverage.Result chosenCoverage = null;
            for (int i = 0; i < Math.min(3, scored.size()); i++) {
                if (motor.closed || !motor.isVoiceContextCurrent() || DeviceModelMemory.severeHeat(motor.context)
                        || System.currentTimeMillis() > deadline) break;
                Object[] candidate = scored.get(i);
                salve.sketch.ReferenceCoverage.Result guess = mirarCoberturaReferencia((byte[]) candidate[3], subject);
                salve.core.trace.ExecutionTrace.note("COBERTURA DE FOTO DE REFERENCIA",
                        ((salve.sketch.ImageReferenceSearch.Candidate) candidate[0]).label() + ": " + guess.describe());
                if (guess.usable()) {
                    selected = i; chosenCoverage = guess; break;
                }
                discarded.append(discarded.length() == 0 ? "" : "; ").append("descarté «")
                        .append(((salve.sketch.ImageReferenceSearch.Candidate) candidate[0]).label()).append("»: ")
                        .append(guess.describe());
            }
            if (selected < 0) {
                salve.core.trace.ExecutionTrace.note("REFERENCIAS SIN COBERTURA SUFICIENTE", discarded.toString());
                motor.referenceFailure = "no pude confirmar que las referencias mostraran todo «" + subject + "»";
                motor.turnSketchStatus = motor.referenceFailure + ". " + discarded;
                return null;
            }
            Object[] chosen = scored.get(selected);
            salve.sketch.ImageReferenceSearch.Candidate best = (salve.sketch.ImageReferenceSearch.Candidate) chosen[0];
            if (best.fromScreen()) salve.core.web.SearchLive.markImage(best.screenIndex, best.label(), true);
            salve.sketch.ImageTracer.Result bestTrace = (salve.sketch.ImageTracer.Result) chosen[1];
            // No se queda con el calco: hace su versión (contornos que definen la forma, redondeados a mano).
            motor.estado("Calcando sus contornos y convirtiéndolos en mis propias curvas…");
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
            if (motor.closed || !motor.isVoiceContextCurrent()) return null;
            // Validate transformed curves (not merely the raw contour) before replacing any learned motif.
            if (DeviceModelMemory.severeHeat(motor.context)) {
                motor.referenceFailure = "pausé la revisión por temperatura; no guardé un dibujo sin comprobar";
                return null;
            }
            salve.sketch.SketchTalk.Look finalLook = mirarDibujo(ordered, subject);
            if (motor.closed || !motor.isVoiceContextCurrent()) return null;
            if (salve.sketch.ReferenceQualityGate.rejects(finalLook)) {
                salve.core.trace.ExecutionTrace.note("REFERENCIA TRANSFORMADA RECHAZADA", finalLook.describe(subject));
                if (fuente != null) aprenderFuente(fuente, false, "la versión vectorizada no se reconocía");
                motor.referenceFailure = "la versión vectorizada no se reconocía como «" + subject + "»";
                motor.turnSketchStatus = motor.referenceFailure;
                return null;
            }
            ultimaMirada = finalLook;
            if (fuente != null && finalLook != null && finalLook.verdict == salve.sketch.SketchTalk.Verdict.YES)
                aprenderFuente(fuente, true, "«" + best.label() + "»; reconocimiento visual provisional");
            // Persist first: a rejected new name must not erase a related existing version.
            salve.sketch.SketchScene scene = salve.sketch.Sketches.learn(motor.context, subject, ordered, bestTrace.aspect, "web", parts);
            if (salve.sketch.SketchLibrary.normalize(subject).length() <= 40)
                olvidarVersionesConPeticion(subject, scene.motifs.get(0).id);
            String transform = vectors.segments() >= 2
                    ? (mine.strokes.size() >= 2 ? mine.describe() : "El suavizado no produjo suficientes líneas; usé los contornos originales")
                        + "; " + vectors.describe()
                    : mine.strokes.size() >= 2 ? mine.describe() + "; no usé el ajuste Bézier"
                        : "Usé los contornos originales; el suavizado y el ajuste Bézier no dieron suficientes líneas";
            String how = searchReceipt + "\nCobertura visual provisional de la fuente: " + chosenCoverage.describe() + ".\nAnalicé " + analyzed + " imágenes; " + failed + " no pudieron procesarse. "
                    + "Elegí «" + best.label() + "» de " + best.source + " y tracé sus contornos: " + bestTrace.geometry.describe()
                    + "\n" + transform + "."
                    + (pose && vectors.segments() >= 2 ? " Apliqué una variación algorítmica de la pose sobre las curvas." : "")
                    + (improving ? " Se solicitaron referencias distintas de las usadas anteriormente." : "");
            salve.core.trace.ExecutionTrace.note("PROCESAMIENTO DEL DIBUJO", how);
            if (discarded.length() > 0) salve.core.trace.ExecutionTrace.note("VALORACIÓN DEL MODELO — SELECCIÓN", discarded.toString());
            salve.sketch.SketchJournal.Attempt attempt = new salve.sketch.SketchJournal.Attempt();
            attempt.drawingFingerprint = salve.sketch.SketchExecutionNote.fingerprint(scene);
            attempt.source = "web"; attempt.how = how; attempt.reference = best.label(); attempt.referenceUrl = best.imageUrl;
            attempt.selfCheck = finalLook == null ? null : finalLook.describe(subject); attempt.wish = wish;
            journal.record(subject, attempt);
            try { if (!best.fromScreen()) rememberDrawingReference(scene, best, (byte[]) chosen[3]); else clearDrawingReference(); }
            catch (RuntimeException | OutOfMemoryError unavailable) { clearDrawingReference(); }
            motor.registrarAccion(salve.core.mind.SelfActionLog.Kind.WEB_REFERENCE, subject, how);
            motor.turnSketchStatus = "Referencia: «" + best.label() + "» de " + best.source + " (" + analyzed + " analizadas"
                    + (cropped > 0 ? ", " + cropped + " recortadas" : "") + "); " + mine.describe() + "; "
                    + (vectors.segments() >= 2 ? vectors.segments() + " curvas de Bézier ajustadas." : "sin ajuste Bézier utilizable.");
            motor.referenceNote = "ACCION_REALIZADA: " + (improving ? "has rehecho «" + subject + "» tú misma sin copiar la versión anterior: " : "")
                    + "pensaste cómo es («" + (concept == null ? subject : concept.summary()) + "»), buscaste referencias en internet, "
                    + "analizaste " + analyzed + (analyzed == 1 ? " imagen" : " imágenes") + " y elegiste «" + best.label() + "» de "
                    + best.source + " (" + (best.drawing ? "un dibujo" : "una foto") + ")"
                    + (discarded.length() > 0 ? "; antes " + discarded : "")
                    + (finalLook != null ? ". Al mirar los vectores finales: " + finalLook.describe(subject) : ". No pude revisar visualmente los vectores finales")
                    + ". Guardaste un boceto de referencia, no una habilidad validada. Si no se parece a lo que quería, dilo y ofrece otra referencia."
                    + ESTILO_DIBUJO;
            return scene;
        } catch (java.io.IOException | RuntimeException error) {
            Log.w(MotorConversacional.TAG, "Búsqueda de referencias fallida para " + subject, error);
            // El detalle técnico va al registro; a Bryan (y al modelo, que lo repetiría) solo el motivo.
            salve.core.trace.ExecutionTrace.note("FALLO DE REFERENCIAS", search.diagnostic() + "\n" + error.getClass().getSimpleName());
            Log.i(MotorConversacional.TAG, "Referencias de «" + subject + "»: " + search.diagnostic());
            motor.referenceFailure = "la búsqueda de imágenes no respondió";
            motor.turnSketchStatus = "No pude buscar referencias de «" + subject + "»: las fuentes de imágenes no respondieron.";
            return null;
        }
    }

    /** Review actual source pixels, bounded to a 512px image, never the derived contours. */
    private salve.sketch.ReferenceCoverage.Result mirarCoberturaReferencia(byte[] bytes, String subject) {
        if (bytes == null || motor.llm == null || !motor.llm.supportsVision()
                || DeviceModelMemory.severeHeat(motor.context)) return salve.sketch.ReferenceCoverage.parse(null);
        Bitmap image = null;
        try {
            android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
            int sample = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / sample > 512) sample *= 2;
            android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
            opts.inSampleSize = sample;
            image = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
            if (image == null) return salve.sketch.ReferenceCoverage.parse(null);
            motor.estado("Comprobando si la foto muestra todo lo solicitado…");
            ModelResult r = motor.llm.generateImageResult(salve.sketch.ReferenceCoverage.prompt(subject), image);
            return r != null && r.isSuccess() ? salve.sketch.ReferenceCoverage.parse(r.getText())
                    : salve.sketch.ReferenceCoverage.parse(null);
        } catch (Exception | OutOfMemoryError error) {
            return salve.sketch.ReferenceCoverage.parse(null);
        } finally { if (image != null) image.recycle(); }
    }

    /** Con su visión, dónde está el objeto en la foto ({izq, arriba, der, abajo} en fracciones), o null. */
    float[] dondeEsta(byte[] bytes, String subject) {
        if (motor.llm == null || !motor.llm.supportsVision()) return null;
        Bitmap image = null;
        try {
            android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
            opts.inSampleSize = 2;
            image = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
            if (image == null) return null;
            ModelResult r = motor.llm.generateImageResult(salve.sketch.SketchTalk.locatePrompt(subject), image);
            return r != null && r.isSuccess() ? salve.sketch.SketchTalk.parseBox(r.getText()) : null;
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
        android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
        int sample = 1;
        // Con recorte, se decodifica el doble de grande: el sujeto suele ocupar sólo parte de la foto.
        int target = cutout ? 2 * salve.sketch.ImageTracer.MAX_SIDE : salve.sketch.ImageTracer.MAX_SIDE;
        while (Math.max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= target) sample *= 2;
        android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
        opts.inSampleSize = sample;
        Bitmap decoded = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
        if (decoded == null) throw new IllegalArgumentException("Imagen no válida");
        if (box != null) {
            int x = Math.round(box[0] * decoded.getWidth()), y = Math.round(box[1] * decoded.getHeight());
            int cw = Math.round((box[2] - box[0]) * decoded.getWidth()), ch = Math.round((box[3] - box[1]) * decoded.getHeight());
            x = Math.max(0, Math.min(decoded.getWidth() - 8, x)); y = Math.max(0, Math.min(decoded.getHeight() - 8, y));
            cw = Math.max(8, Math.min(decoded.getWidth() - x, cw)); ch = Math.max(8, Math.min(decoded.getHeight() - y, ch));
            Bitmap crop = Bitmap.createBitmap(decoded, x, y, cw, ch);
            if (crop != decoded) { decoded.recycle(); decoded = crop; }
        }
        return trazarBitmap(decoded, cutout, true);
    }

    /**
     * Calca un bitmap (lo recicla). Con {@code cutout}, primero separa el sujeto del fondo con la
     * segmentación del móvil y lo recorta a su tamaño; si no hay sujeto claro, lo calca como antes.
     */
    salve.sketch.ImageTracer.Result trazarBitmap(Bitmap decoded, boolean cutout, boolean subjectOnly) {
        Bitmap small = null;
        try {
            float[] mask = cutout ? salve.core.visual.SubjectCutout.mask(decoded) : null;
            int dw = decoded.getWidth(), dh = decoded.getHeight();
            boolean usable = mask != null && salve.sketch.SubjectMask.usable(mask, dw, dh);
            float[] frame = usable ? salve.sketch.SubjectMask.bounds(mask, dw, dh) : null;
            Bitmap source = decoded;
            if (frame != null) {
                int x = Math.round(frame[0] * dw), y = Math.round(frame[1] * dh);
                int cw = Math.max(8, Math.round((frame[2] - frame[0]) * dw)), ch = Math.max(8, Math.round((frame[3] - frame[1]) * dh));
                cw = Math.min(dw - x, cw); ch = Math.min(dh - y, ch);
                source = Bitmap.createBitmap(decoded, x, y, cw, ch);
            }
            float scale = Math.min(1f, salve.sketch.ImageTracer.MAX_SIDE / (float) Math.max(source.getWidth(), source.getHeight()));
            int w = Math.max(8, Math.round(source.getWidth() * scale)), h = Math.max(8, Math.round(source.getHeight() * scale));
            small = Bitmap.createScaledBitmap(source, w, h, true);
            if (source != decoded && source != small) source.recycle();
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
            if (small != null && small != decoded) small.recycle();
            decoded.recycle();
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
        if (motor.llm == null || subject == null || subject.trim().isEmpty()) return null;
        try {
            // Con Gemini: dibujo por partes en JSON (puntos + armónicos); con su modelo local: formas con «# parte».
            motor.estado("Imaginando «" + subject + "» parte por parte…");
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
                if (second != null && second.isUsable()) {
                    salve.sketch.SketchTalk.Look again = mirarDibujo(second.strokes, subject);
                    correction = " Mi primer intento parecía " + (look.seen.isEmpty() ? "otra cosa" : look.seen) + " y lo corregí.";
                    shapes = second;
                    look = again;
                    ultimaMirada = again;
                }
            }
            olvidarVersionesConPeticion(subject);
            salve.sketch.SketchScene scene = salve.sketch.Sketches.learn(motor.context, subject, shapes.strokes, shapes.aspect, "model",
                    shapes.parts);
            StringBuilder partNames = new StringBuilder();
            if (!shapes.parts.isEmpty()) for (salve.sketch.SketchLibrary.Part p : shapes.parts)
                partNames.append(partNames.length() == 0 ? "" : ", ").append(p.name);
            else if (concept != null) for (salve.sketch.VisualConcept.Part p : concept.parts)
                partNames.append(partNames.length() == 0 ? "" : ", ").append(p.name);
            String how = "Compuse un dibujo con " + drawingThinker
                    + (partNames.length() > 0 ? "; partes: " + partNames : "")
                    + ". El programa de formas produjo " + shapes.shapes + " formas y " + shapes.strokes.size() + " líneas.";
            if (!shapes.summary.isEmpty()) salve.core.trace.ExecutionTrace.note("NOTA DE COMPOSICIÓN DEL MODELO", shapes.summary);
            if (!correction.isEmpty()) salve.core.trace.ExecutionTrace.note("VALORACIÓN DEL MODELO — CORRECCIÓN", correction);
            salve.sketch.SketchJournal.Attempt attempt = new salve.sketch.SketchJournal.Attempt();
            attempt.drawingFingerprint = salve.sketch.SketchExecutionNote.fingerprint(scene);
            attempt.source = "model"; attempt.how = how; attempt.wish = wish;
            attempt.selfCheck = look == null ? null : look.describe(subject);
            salve.sketch.Sketches.journal(motor.context).record(subject, attempt);
            motor.registrarAccion(salve.core.mind.SelfActionLog.Kind.COMPOSE, subject, how);
            motor.composeNote = "ACCION_REALIZADA: " + how + (look != null ? " Al mirar tu dibujo: " + look.describe(subject) : "")
                    + " Ya lo estás dibujando y queda en tu repertorio. Dilo con naturalidad; con una foto («esto es…») "
                    + "o con referencias lo harías más parecido." + ESTILO_DIBUJO;
            return scene;
        } catch (Exception | OutOfMemoryError error) {
            Log.w(MotorConversacional.TAG, "No pudo componer el dibujo de " + subject, error);
            return null;
        }
    }

    /**
     * Antes de dibujar algo nuevo, lo piensa: qué es, sus partes con forma y posición, la pose y su nombre en
     * inglés (para buscar mejor). Lo guarda en su diario y lo reutiliza.
     */
    salve.sketch.VisualConcept entender(String subject, String wish) {
        if (subject == null || subject.trim().isEmpty()) return null;
        salve.sketch.SketchJournal journal = salve.sketch.Sketches.journal(motor.context);
        salve.sketch.VisualConcept known = journal.concept(subject);
        if (known != null) {
            if (!salve.sketch.DrawingRequestText.preservesExplicitName(subject, known.name)) {
                salve.core.trace.ExecutionTrace.note("CONCEPTO NO REUTILIZADO", "El nombre introducía Salve sin que fuera el objeto solicitado.");
                return null;
            }
            salve.core.trace.ExecutionTrace.note("CONTEXTO REUTILIZADO — CONCEPTO GUARDADO", new com.google.gson.Gson().toJson(known));
            return known;
        }
        if (motor.llm == null) return null;
        try {
            ModelResult result = pensarDibujo(salve.sketch.VisualConcept.prompt(subject, wish));
            if (result == null || !result.isSuccess()) return null;
            salve.sketch.VisualConcept concept = salve.sketch.VisualConcept.parse(result.getText(), subject);
            if (!concept.isUsable()) return null;
            if (!salve.sketch.DrawingRequestText.preservesExplicitName(subject, concept.name)) {
                salve.core.trace.ExecutionTrace.note("CONCEPTO RECHAZADO", "El nombre introducía Salve sin que fuera el objeto solicitado.");
                return null;
            }
            salve.core.trace.ExecutionTrace.note("PLAN DE DIBUJO — CONCEPTO DEL MODELO", new com.google.gson.Gson().toJson(concept));
            journal.saveConcept(concept);
            if (!concept.name.isEmpty() && !concept.name.equals(subject)) {
                salve.sketch.VisualConcept named = new salve.sketch.VisualConcept(concept.name, concept.english, concept.kind,
                        concept.pose, concept.parts);
                named.name = concept.name;
                journal.saveConcept(named);
                return named;
            }
            return concept;
        } catch (Exception | OutOfMemoryError error) {
            Log.w(MotorConversacional.TAG, "No pudo pensar cómo es " + subject, error);
            return null;
        }
    }

    /**
     * Enrutador para pensar un dibujo: si hay Gemini configurado y no está en modo sólo local, lo piensa
     * allí (razona mejor formas y partes); si falla o no hay, con su modelo local.
     */
    boolean nubeParaDibujar() {
        return !noSearchRequested() && motor.gemini != null && motor.gemini.isAvailable() && (motor.llm == null || !motor.llm.usesOwnedInference()) && motor.hayInternet();
    }

    /** Dibujo por partes (JSON) si lo trae; si no, gramática de formas. */
    static salve.sketch.ShapeProgram.Result interpretarDibujo(String text) {
        salve.sketch.ShapeProgram.Result parts = salve.sketch.PartsProgram.parse(text);
        if (parts != null && parts.isUsable()) return parts;
        return salve.sketch.ShapeProgram.parse(text);
    }

    ModelResult pensarDibujo(String prompt) {
        boolean cloud = nubeParaDibujar();
        if (cloud) {
            try {
                ModelResult r = motor.gemini.generateResultSync(prompt, null);
                if (r != null && r.isSuccess()) { drawingThinker = "Gemini " + motor.gemini.getModelName(); return r; }
            } catch (RuntimeException error) { Log.w(MotorConversacional.TAG, "Gemini no pudo pensar el dibujo", error); }
        }
        if (motor.llm == null) return null;
        drawingThinker = "mi modelo local";
        return motor.llm.generateResult(prompt, SalveLLM.Role.CREADOR);
    }

    /**
     * Mira su propio dibujo con visión (si el modelo la tiene): lo pinta en negro sobre blanco y se pregunta
     * qué parece, sin saber qué quería dibujar. null si no puede ver.
     */
    salve.sketch.SketchTalk.Look mirarDibujo(List<float[]> strokes, String subject) {
        if (motor.llm == null || strokes == null || strokes.isEmpty() || !motor.llm.supportsVision()) {
            salve.core.trace.ExecutionTrace.note("REVISIÓN VISUAL NO EJECUTADA", "Sin modelo con visión o sin trazos disponibles.");
            return null;
        }
        motor.estado("Mirando mi dibujo para ver si se parece…");
        Bitmap image = null;
        try {
            image = pintarTrazos(strokes);
            ModelResult result = motor.llm.generateImageResult(salve.sketch.SketchTalk.lookPrompt(subject), image);
            if (result == null || !result.isSuccess()) return null;
            salve.sketch.SketchTalk.Look look = salve.sketch.SketchTalk.parseLook(result.getText(), subject);
            salve.core.trace.ExecutionTrace.note("VALORACIÓN VISUAL DEL MODELO", look.describe(subject));
            return look;
        } catch (Exception | OutOfMemoryError error) {
            Log.w(MotorConversacional.TAG, "No pudo mirar su dibujo", error);
            return null;
        } finally { if (image != null) image.recycle(); }
    }

    /** Quita versiones aprendidas con la petición pegada al nombre («muñeco de nieve mejóralo»). */
    void olvidarVersionesConPeticion(String subject) {
        olvidarVersionesConPeticion(subject, null);
    }

    private void olvidarVersionesConPeticion(String subject, String keepId) {
        String wanted = salve.sketch.SketchRequest.cleanName(subject);
        salve.sketch.LearnedSketches learned = salve.sketch.Sketches.learned(motor.context);
        for (salve.sketch.SketchLibrary.Motif m : new java.util.ArrayList<>(learned.all()))
            if (!m.id.equals(keepId) && !m.name.equals(wanted) && salve.sketch.SketchRequest.cleanName(m.name).equals(wanted))
                salve.sketch.Sketches.forget(motor.context, m.name);
    }

    /**
     * Bryan le enseña un dibujo hecho con el dedo: lo guarda como su ejemplo. Si le pidió mejorarlo
     * («… mejóralo»), no se queda con la copia: piensa el objeto, busca referencias y hace su versión.
     */
    void aprenderDibujoAMano(String nombre, List<float[]> trazos, float proporcion) {
        try {
            motor.conversationExecutor.execute(() -> {
                if (motor.closed) return;
                boolean improve = salve.sketch.SketchRequest.asksToImprove(nombre);
                String name = salve.sketch.SketchRequest.cleanName(nombre);
                try {
                    olvidarVersionesConPeticion(name);
                    salve.sketch.SketchScene scene = salve.sketch.Sketches.learn(motor.context, name, trazos, proporcion, "hand");
                    String how = "Bryan lo dibujó con el dedo; suavicé y normalicé sus " + trazos.size() + " trazos y lo guardé";
                    motor.registrarAccion(salve.core.mind.SelfActionLog.Kind.LEARN_HAND, scene.title, how);
                    salve.sketch.SketchJournal.Attempt attempt = new salve.sketch.SketchJournal.Attempt();
                    attempt.source = "hand"; attempt.how = how + (improve ? "; me pidió mejorarlo" : "") + ".";
                    salve.sketch.Sketches.journal(motor.context).record(name, attempt);
                    motor.conversationSession.addUser("[Te enseñé a dibujar " + scene.title + " con el dedo"
                            + (improve ? " y te pedí que lo mejoraras" : "") + "]");
                    salve.sketch.Sketches.show(scene);
                    lastDrawnScene = scene;
                    motor.lastDrawnAt = System.currentTimeMillis();
                    lastSketchSubject = name;
                    if (!improve) {
                        motor.hablar(salve.sketch.SketchProtocol.tag(scene) + "\nGracias por enseñarme. Ya sé dibujar "
                                + scene.title + " como tú lo haces. Si quieres que haga mi propia versión, dime «mejóralo».");
                        return;
                    }
                    motor.hablar(salve.sketch.SketchProtocol.tag(scene) + "\nGuardo tu " + scene.title
                            + " como ejemplo. Ahora pienso cómo es y busco referencias para hacer mi propia versión.");
                    mejorarPorMiCuenta(name);
                } catch (java.io.IOException | RuntimeException error) {
                    Log.w(MotorConversacional.TAG, "No se pudo aprender el dibujo", error);
                    motor.hablar("No he podido guardar ese dibujo. Prueba otra vez con un nombre más corto.");
                }
            });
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
        motor.hablar((mine == null ? "" : salve.sketch.SketchProtocol.tag(mine) + "\n") + said);
    }

    /** Publica la escena en el escenario y deja su marca para el chat de la respuesta final. */
    /**
     * Combina lo que sabe: la escena medida de una foto (dónde va cada cosa y su tamaño), su
     * repertorio y lo que ya aprendió a dibujar, y referencias buscadas para lo que no conoce (cómo es
     * cada cosa). El resultado es un dibujo con cada objeto en su sitio.
     */
    String dibujarEscena(String entrada, salve.sketch.SketchLibrary library) {
        VisualMemoryRecord photo = motor.activePhoto;
        salve.core.visual.SceneGraph scene = null;
        try {
            if (photo != null) scene = motor.mesaFotos.mirarEscena(photo);
            else {
                // Sin foto en el chat: la escena guardada que mejor encaja con lo que pide («mi escritorio»).
                List<String> words = salve.core.visual.SceneGraph.requestWords(entrada);
                int best = 0, looked = 0;
                for (VisualMemoryRecord r : motor.visualMemories.store.list()) {
                    if (looked++ > 150) break;
                    String json = motor.visualMemories.store.readScene(r.id);
                    salve.core.visual.SceneGraph g = json == null ? null : salve.core.visual.SceneGraph.fromJson(json);
                    if (g == null) continue;
                    int score = words.isEmpty() ? 1 : g.matches(words, r.analysis);
                    if (score > best) { best = score; scene = g; photo = r; }
                    if (words.isEmpty()) break; // sin pistas: la más reciente
                }
            }
        } catch (java.io.IOException failure) { scene = null; }
        if (scene == null) return " | DIBUJO_ESCENA: Bryan quiere un dibujo con cada cosa en su sitio, pero "
                + (photo == null ? "no tienes ninguna foto con su escena medida que encaje. Pídele que te mande una foto de ese sitio."
                        : "no conseguiste separar los objetos de la foto. Díselo con sencillez.");
        List<salve.sketch.SketchLibrary.Motif> motifs = new ArrayList<>();
        List<int[]> boxes = new ArrayList<>();
        List<String> learned = new ArrayList<>(), searched = new ArrayList<>(), missing = new ArrayList<>();
        for (salve.core.visual.SceneGraph.Item item : scene.prominent(salve.sketch.SketchScene.MAX_MOTIFS)) {
            String name = REGEX_1.matcher(item.name).replaceAll("");
            salve.sketch.SketchLibrary.Motif motif = library.find(name);
            if (motif != null) learned.add(name);
            else {
                motor.estado("Busco cómo es «" + name + "» para ponerlo en su sitio…");
                salve.sketch.SketchScene piece = buscarReferenciaYDibujar(name);
                if (piece == null) piece = componerDibujo(name);
                if (piece != null && !piece.motifs.isEmpty()) { motif = piece.motifs.get(0); searched.add(name); }
            }
            if (motif == null) { missing.add(name); continue; }
            motifs.add(motif);
            boxes.add(new int[]{(int) Math.round(item.x1), (int) Math.round(item.y1), (int) Math.round(item.x2), (int) Math.round(item.y2)});
        }
        salve.sketch.SketchScene drawing = salve.sketch.SketchScene.layout(motifs, boxes, null);
        // La clave viaja en el chat (máx. 120 caracteres): si no cabe, fuera lo más pequeño.
        while (drawing != null && drawing.key.length() > 120 && motifs.size() > 1) {
            motifs.remove(motifs.size() - 1); boxes.remove(boxes.size() - 1);
            drawing = salve.sketch.SketchScene.layout(motifs, boxes, null);
        }
        if (drawing == null) return " | DIBUJO_ESCENA: separaste los objetos (" + String.join(", ", scene.names())
                + ") pero no conseguiste dibujar ninguno. Díselo con honestidad y pídele que te enseñe alguno.";
        lastSketchSubject = drawing.title;
        empezarDibujo(drawing);
        return " | ACCION_REALIZADA: ya estás dibujando la escena (" + drawing.title + ") con cada cosa en el sitio y tamaño "
                + "que mediste en la foto. Cómo lo hiciste: el plano sale de la escena medida"
                + (learned.isEmpty() ? "" : "; " + String.join(", ", learned) + " ya sabías dibujarlo")
                + (searched.isEmpty() ? "" : "; buscaste o compusiste " + String.join(", ", searched))
                + (missing.isEmpty() ? "" : "; no pudiste dibujar " + String.join(", ", missing) + ", dilo")
                + ". Cuéntaselo en una o dos frases, sin repetir la lista de coordenadas." + ESTILO_DIBUJO;
    }

    /** Exact displayed scene only; a mutable key recovered after restart cannot establish original geometry. */
    salve.sketch.SketchScene ultimoDibujoParaHito() { return lastDrawnScene; }

    /** Su último dibujo, aunque la app se haya reiniciado (reconstrucción del repertorio actual). */
    salve.sketch.SketchScene ultimoDibujo() {
        if (lastDrawnScene != null) return lastDrawnScene;
        SharedPreferences p = motor.context.getSharedPreferences("salve_last_drawing", Context.MODE_PRIVATE);
        String key = p.getString("key", null);
        salve.sketch.SketchLibrary library = salve.sketch.Sketches.library(motor.context);
        return key == null || library == null ? null : salve.sketch.SketchScene.fromKey(library, key);
    }

    /** Cuándo hizo su último dibujo (ms), aunque la app se haya reiniciado. */
    long ultimoDibujoEn() {
        if (lastDrawnScene != null) return motor.lastDrawnAt;
        return motor.context.getSharedPreferences("salve_last_drawing", Context.MODE_PRIVATE).getLong("at", 0);
    }

    void empezarDibujo(salve.sketch.SketchScene scene) {
        if (scene.isObservedPreview()) {
            // Only a live in-memory reference can appear in the chat. Never persist the motif or its pixels.
            if (salve.sketch.TransientSketchPreview.resolve(scene.key) == null) {
                motor.literalDrawingReply.set("El boceto temporal ya no está disponible. Pídeme otro si quieres verlo.");
                return;
            }
            salve.sketch.Sketches.show(scene);
            motor.turnSketchTag.set(salve.sketch.SketchProtocol.tag(scene));
            lastDrawnScene = scene;
            lastSketchSubject = scene.title;
            motor.lastDrawnAt = System.currentTimeMillis();
            String key = scene.key;
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                salve.sketch.SketchScene latest = lastDrawnScene;
                if (latest != null && key.equals(latest.key)) { lastDrawnScene = null; lastSketchSubject = null; }
            }, salve.sketch.TransientSketchPreview.TTL_MS);
            return;
        }
        salve.sketch.Sketches.show(scene);
        motor.context.getSharedPreferences("salve_last_drawing", Context.MODE_PRIVATE).edit()
                .putString("key", scene.key).putLong("at", System.currentTimeMillis()).apply();
        motor.turnSketchTag.set(salve.sketch.SketchProtocol.tag(scene));
        lastDrawnScene = scene;
        motor.lastDrawnAt = System.currentTimeMillis();
        if (Boolean.TRUE.equals(motor.literalDrawingTurn.get())) {
            salve.sketch.SketchExecutionNote.Report report = salve.sketch.SketchExecutionNote.report(
                    scene, salve.sketch.Sketches.journal(motor.context));
            motor.literalDrawingReply.set(report.full);
            if (report.narration != null) motor.literalDrawingNarration.set(report);
            else motor.literalDrawingNarration.remove();
        }
        salve.core.mind.AttentionSchema.get().attend(scene.title, salve.core.mind.AttentionSchema.Source.DRAWING,
                System.currentTimeMillis());
        motor.registrarAccion(salve.core.mind.SelfActionLog.Kind.DRAW, scene.title, comoDibujo(scene));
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
        motor.skillCoordinator.recordReference(plan, ok, evidence);
    }

    void contarDecision(salve.core.mind.SkillLab.Decision decision) {
        motor.skillCoordinator.recordDecision(decision);
    }

    void esperarVeredicto(salve.core.mind.SkillLab.Plan plan, String subject) {
        if (plan == null) return;
        salve.sketch.SketchTalk.Look look = ultimaMirada;
        try {
            motor.skillCoordinator.awaitDrawing(plan, look == null ? null : look.acceptable(),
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
        try { thumbs = google.get(24, java.util.concurrent.TimeUnit.SECONDS); }
        catch (java.util.concurrent.TimeoutException slow) { google.cancel(true); why.append("no cargó a tiempo"); return out; }
        catch (InterruptedException stop) { Thread.currentThread().interrupt(); return out; }
        catch (java.util.concurrent.ExecutionException | RuntimeException failed) { why.append("falló al mirar la página"); return out; }
        salve.core.trace.ExecutionTrace.note("GOOGLE IMÁGENES — RECEPCIÓN", "Miniaturas recibidas: " + (thumbs == null ? 0 : thumbs.size()) + (why.length() > 0 ? "\n" + why : ""));
        if (thumbs == null || thumbs.isEmpty()) return out;
        boolean eyes = motor.llm != null && motor.llm.supportsVision();
        salve.core.trace.ExecutionTrace.note("GOOGLE IMÁGENES — VISIÓN", eyes ? "Modelo con visión disponible." : "Sin visión: se seleccionan candidatas sin comprobación visual del modelo.");
        int looked = 0, rejected = 0;
        for (salve.core.web.SearchLive.Thumb thumb : thumbs) {
            if (motor.closed || out.size() >= 3 || looked >= 4) break;
            salve.sketch.ImageReferenceSearch.Candidate c;
            try { c = salve.sketch.ImageReferenceSearch.Candidate.fromScreen(thumb.alt, thumb.bytes, thumb.href, thumb.index); }
            catch (IllegalArgumentException empty) { continue; }
            if (used.contains(c.imageUrl)) continue; // al mejorar no repite la misma miniatura
            if (!eyes) { out.add(c); continue; }
            looked++;
            salve.core.web.SearchLive.markImage(thumb.index, c.label(), false);
            motor.estado("Miro la miniatura " + looked + " de Google Imágenes: «" + c.label() + "»…");
            Bitmap image = null;
            try {
                image = android.graphics.BitmapFactory.decodeByteArray(thumb.bytes, 0, thumb.bytes.length);
                if (image == null) continue;
                ModelResult r = motor.llm.generateImageResult(salve.sketch.SketchTalk.thumbnailPrompt(subject), image);
                salve.sketch.SketchTalk.Thumbnail seen = r != null && r.isSuccess()
                        ? salve.sketch.SketchTalk.parseThumbnail(r.getText(), subject) : null;
                if (seen != null && !seen.useful()) { rejected++; continue; }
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
