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
 * Acciones en el móvil: órdenes explícitas, rutinas verificadas, acciones pendientes de confirmar y su ejecución aprobada.
 * Sacado de MotorConversacional para aligerarlo; usa el motor a través de {@code m}.
 */
final class PhoneActionsDesk {
    private final MotorConversacional m;
    private static final java.util.concurrent.ExecutorService ACTION_LOG =
            java.util.concurrent.Executors.newSingleThreadExecutor(task -> {
                Thread worker = new Thread(task, "salve-mobile-action-journal");
                worker.setDaemon(true);
                return worker;
            });

    PhoneActionsDesk(MotorConversacional m) { this.m = m; }

    private boolean isDriving() {
        try { return salve.core.driving.DrivingModeManager.get(m.context).isActive(); }
        catch (RuntimeException unavailable) { return true; }
    }

    private String drivingMusic(String query, String action) {
        // Android Auto: use the already-running Spotify media session. Never open
        // a search result page or another on-screen app while the car is active.
        boolean accepted = salve.devices.MusicController.playFromSearch(m.context, query, null);
        recordControl(action, accepted ? "MEDIA_REQUESTED" : "NO_MEDIA_SESSION_OR_PERMISSION", true);
        if (accepted) return "He pedido a Spotify que reproduzca «" + query
                + "» por su reproductor, sin abrir la pantalla. Todavía no he confirmado que suene.";
        if (!salve.devices.MusicController.hasAccess(m.context))
            return "Para elegir canciones en Spotify mientras conduces necesito acceso a notificaciones. "
                    + "Actívalo en Mi móvil cuando estés estacionado; ahora no abriré ajustes.";
        return "No pude pedir esa canción al reproductor de Spotify. "
                + "La sesión multimedia no está disponible o rechazó la orden.";
    }

    private void recordControl(String action, String outcome, boolean driving) {
        // One fixed-schema receipt on a background I/O queue: no recording, speech text,
        // song names, personal messages, contacts, tool arguments or blocking on the UI thread.
        final android.content.Context app = m.context.getApplicationContext();
        ACTION_LOG.execute(() -> {
            salve.core.trace.ExecutionJournal journal = salve.core.trace.ExecutionTrace.journal(app);
            String id = journal.begin("Control móvil", "Resultado técnico de orden; sin texto personal.");
            if (id == null) return;
            journal.append(id, "RESULTADO", "action=" + action + " outcome=" + outcome
                    + " driving=" + driving);
            journal.finish(id, "TERMINADA");
        });
    }

    boolean procesarContinuacionMusical(String text,
            java.util.List<salve.core.conversation.ChatMessage> history) {
        salve.core.devicecontrol.MusicFollowupCommand followup =
                salve.core.devicecontrol.MusicFollowupCommand.parse(text, history);
        if (followup == null) return false;
        salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(m.context);
        long generation = identity.session().generation();
        long turn = m.observationGeneration.get();
        postConversationTask(() -> {
            if (m.closed || !identity.privateAccess() || generation != identity.session().generation() || turn != m.observationGeneration.get()) return;
            if (isDriving()) {
                m.hablar(drivingMusic(followup.target, "MUSIC_FOLLOWUP"));
            } else {
                salve.devices.PhoneActions.MusicResult result = followup.kind == salve.core.devicecontrol.MusicFollowupCommand.Kind.FAVORITES
                        ? salve.devices.PhoneActions.requestLiked(m.context)
                        : salve.devices.PhoneActions.requestMusic(m.context, followup.target);
                recordControl("MUSIC_FOLLOWUP", result.name(), false);
                m.hablar(result.message());
            }
        });
        return true;
    }

    static final long TOOL_APPROVAL_TTL_MS = 2 * 60 * 1000L;

    static final long MEMORY_DELETION_TTL_MS = 2 * 60 * 1000L;

    boolean procesarControlExplicito(String original) {
        // Órdenes directas del usuario (nunca salida del modelo ni texto de páginas o mensajes).
        salve.core.devicecontrol.AppActionCommand parsed = salve.core.devicecontrol.AppActionCommand.parse(original);
        salve.devices.PhoneActions.InstalledApp app = null;
        if (parsed != null && parsed.type == salve.core.devicecontrol.AppActionCommand.Type.OPEN_APP) {
            // Los paneles propios de Salve («abre finanzas», «abre tu panel flotante») tienen prioridad,
            // y «abre X» solo es una orden si X es una app instalada; si no, sigue la conversación.
            boolean ownPanel = salve.core.devicecontrol.MobileCommand.parse(original) != null
                    || salve.core.tools.AssistantControlCommand.parse(original) != null;
            app = ownPanel ? null : salve.devices.PhoneActions.findApp(m.context, parsed.target);
            if (app == null) parsed = null;
        }
        final salve.core.devicecontrol.AppActionCommand action = parsed;
        final salve.devices.PhoneActions.InstalledApp appToOpen = app;
        if (action != null) {
            salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(m.context);
            long generation = identity.session().generation();
            long turn = m.observationGeneration.get();
            postConversationTask(() -> {
                if (m.closed || !identity.privateAccess() || generation != identity.session().generation() || turn != m.observationGeneration.get()) return;
                boolean driving = isDriving();
                if (driving && (action.type == salve.core.devicecontrol.AppActionCommand.Type.OPEN_APP
                        || action.type == salve.core.devicecontrol.AppActionCommand.Type.MUSIC_SEARCH
                        || action.type == salve.core.devicecontrol.AppActionCommand.Type.CALL)) {
                    m.hablar("No abriré una pantalla de revisión mientras conduces."); return;
                }
                switch (action.type) {
                    case NAVIGATE: {
                        boolean accepted = salve.devices.PhoneActions.navigate(m.context, action.target);
                        recordControl(action.type.name(), accepted ? "REQUESTED" : "FAILED", driving);
                        m.hablar(accepted ? "Solicité una ruta hacia " + action.target + ". Comprueba el destino."
                                : "No encontré ninguna app de mapas para abrir la ruta.");
                        break;
                    }
                    case MUSIC: {
                        if (driving) {
                            m.hablar(drivingMusic(action.target, action.type.name()));
                        } else {
                            salve.devices.PhoneActions.MusicResult result = salve.devices.PhoneActions.requestMusic(m.context, action.target);
                            recordControl(action.type.name(), result.name(), false);
                            m.hablar(result.message());
                        }
                        break;
                    }
                    case PLAYLIST:
                    case LIKED: {
                        if (driving) {
                            String query = action.type == salve.core.devicecontrol.AppActionCommand.Type.LIKED
                                    ? "Tus me gusta" : action.target;
                            m.hablar(drivingMusic(query, action.type.name()));
                        } else {
                            salve.devices.PhoneActions.MusicResult result = action.type == salve.core.devicecontrol.AppActionCommand.Type.LIKED
                                    ? salve.devices.PhoneActions.requestLiked(m.context)
                                    : salve.devices.PhoneActions.requestPlaylist(m.context, action.target);
                            recordControl(action.type.name(), result.name(), false);
                            m.hablar(result.message());
                        }
                        break;
                    }
                    case MUSIC_SEARCH: {
                        boolean accepted = salve.devices.PhoneActions.searchMusic(m.context, action.target);
                        recordControl(action.type.name(), accepted ? "SEARCH_OPENED" : "FAILED", driving);
                        m.hablar(accepted ? "Abrí la búsqueda de «" + action.target + "» en Spotify."
                                : "No pude abrir la búsqueda en Spotify.");
                        if (accepted) m.mesaVoz.busquedaDeMusicaAbierta(action.target);
                        break;
                    }
                    case CALL:
                        // The requested review screen may open in every voice mode.
                        // Placing the call still requires the existing explicit confirmation.
                        try {
                            m.context.startActivity(new Intent(m.context, salve.presentation.ui.DeviceControlActivity.class)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    .putExtra(salve.presentation.ui.DeviceControlActivity.EXTRA_CALL, action.target));
                            recordControl(action.type.name(), "REVIEW_OPENED", driving);
                            m.hablar("Busco a " + action.target + ". Confirma en pantalla antes de que llame.");
                        } catch (RuntimeException unavailable) {
                            recordControl(action.type.name(), "FAILED", driving);
                            m.hablar("No pude abrir el panel de llamadas.");
                        }
                        break;
                    case OPEN_APP:
                        // No additional Salve-level screen ban based on the car mode.
                        // The target app and Android remain responsible for their UI limits.
                        boolean opened = salve.devices.PhoneActions.openApp(m.context, appToOpen);
                        recordControl(action.type.name(), opened ? "OPEN_REQUESTED" : "FAILED", driving);
                        m.hablar(opened ? "Solicité abrir " + appToOpen.label + "."
                                : "Android no me dejó abrir " + appToOpen.label + ".");
                        break;
                }
            });
            return true;
        }
        salve.core.devicecontrol.MobileCommand mobile = salve.core.devicecontrol.MobileCommand.parse(original);
        if (mobile != null) {
            salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(m.context);
            long generation = identity.session().generation();
            postConversationTask(() -> {
                if (m.closed || isDriving() || !identity.privateAccess() || generation != identity.session().generation()) return;
                Intent panel = new Intent(m.context, salve.presentation.ui.DeviceControlActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (mobile.type == salve.core.devicecontrol.MobileCommand.Type.WHATSAPP)
                    panel.putExtra(salve.presentation.ui.DeviceControlActivity.EXTRA_DIRECT_DRAFT, true);
                if (mobile.type == salve.core.devicecontrol.MobileCommand.Type.WHATSAPP && mobile.draft == null) {
                    panel.putExtra(salve.presentation.ui.DeviceControlActivity.EXTRA_WHATSAPP_CONTACT, mobile.contact)
                            .putExtra(salve.presentation.ui.DeviceControlActivity.EXTRA_MESSAGE, mobile.message);
                } else if (mobile.type == salve.core.devicecontrol.MobileCommand.Type.WHATSAPP) {
                    panel.putExtra(salve.presentation.ui.DeviceControlActivity.EXTRA_PHONE, mobile.draft.getPhone())
                            .putExtra(salve.presentation.ui.DeviceControlActivity.EXTRA_MESSAGE, mobile.draft.getMessage());
                } else {
                    panel.putExtra(salve.presentation.ui.DeviceControlActivity.EXTRA_PANEL, true)
                            .putExtra(salve.services.MobileWorkspaceService.QUERY, mobile.query);
                }
                try {
                    m.context.startActivity(panel);
                    if (mobile.contact != null) m.hablar("Busco el contacto " + mobile.contact
                            + " para abrir su chat con el mensaje preparado. Comprueba el destinatario antes de enviarlo.");
                    else m.hablar(mobile.draft == null ? "Abro el panel flotante de Salve. Si Android lo pide, activa Mostrar sobre otras apps."
                            : "Abro WhatsApp con el mensaje preparado. Comprueba destinatario y texto antes de enviarlo.");
                } catch (RuntimeException unavailable) { m.hablar("No pude abrir el panel móvil. Puedes abrirlo desde Mi móvil."); }
            });
            return true;
        }
        salve.core.tools.AssistantControlCommand command = salve.core.tools.AssistantControlCommand.parse(original);
        if (command == null) return false;
        switch (command.type) {
            case FINANCES:
                openInternalPanel(salve.presentation.ui.BusinessFinanceActivity.class, "Finanzas");
                return true;
            case GYM:
                openInternalPanel(salve.presentation.ui.GymActivity.class, "tu gym");
                return true;
            case VIDA:
                openInternalPanel(salve.presentation.ui.VidaActivity.class, "Vida");
                return true;
            case DEVICES:
                openInternalPanel(salve.presentation.ui.DeviceControlActivity.class, "Mi móvil");
                return true;
            case ROOM:
                openInternalPanel(salve.presentation.ui.AvatarRoomActivity.class, "Mi habitación");
                return true;
            case PLANS:
                openInternalPanel(salve.presentation.ui.AgentPlansActivity.class, "Planes y resultados");
                return true;
            case SALVENTES:
                openInternalPanel(salve.presentation.ui.SalventeGenesisActivity.class, "Salventes");
                return true;
            case CONTINUITY:
                openInternalPanel(salve.presentation.ui.ContinuityActivity.class, "Continuidad");
                return true;
            case HOME:
                openInternalPanel(salve.presentation.ui.HomeActivity.class, "Mi casa");
                return true;
            case LIST_RECIPES:
                if (!salve.core.identity.IdentityManager.get(m.context).privateAccess()) { m.hablar("Rutinas privadas."); return true; }
                List<String> names = m.cerebelo.listarHabilidades();
                m.hablar(names.isEmpty() ? "No hay herramientas virtuales guardadas. Puedes decir: aprende la rutina nombre: objetivo."
                        : "Herramientas guardadas: " + android.text.TextUtils.join(", ", names));
                return true;
            case CANCEL_RECIPE:
                m.cerebelo.cancelarHabilidad();
                m.cancelarPasoRutina();
                m.hablar("He detenido la rutina y descartado el paso pendiente.");
                return true;
            case DELETE_RECIPE:
                try {
                    salve.core.identity.IdentityManager.get(m.context).reviewLocal("Eliminar rutina", command.argument, accepted -> {
                        if (accepted && !m.closed) m.hablar(m.cerebelo.eliminarHabilidad(command.argument)
                                ? "He eliminado esa receta." : "No pude eliminar esa receta.");
                    });
                } catch (RuntimeException invalid) {
                    m.hablar("El nombre de la receta no es válido. Di ‘mis herramientas’ para ver los nombres guardados.");
                }
                return true;
            case RUN_RECIPE:
                if (m.deferLegacyVoiceFlow()) return true;
                if (m.cerebelo.conoceHabilidad(command.argument)) m.cerebelo.ejecutarHabilidad(command.argument, m);
                else m.hablar("No hay una herramienta guardada con ese nombre. Di ‘mis herramientas’ para verlas.");
                return true;
            case LEARN_RECIPE:
                aprenderRutinaVerificada(command.argument);
                return true;
            case PAJAMAS:
                m.<String>startConversationCallback(callback -> m.avatarDesignTool.wearTemplate("pajamas", callback), m::hablar);
                return true;
            case DAY:
                m.<String>startConversationCallback(callback -> m.avatarDesignTool.wearTemplate("original_dress", callback), m::hablar);
                return true;
            default:
                postConversationTask(() -> {
                    if (m.closed) return;
                    salve.avatar.AvatarStore store = salve.avatar.AvatarStore.get(m.context);
                    store.change(state -> {
                        switch (command.type) {
                            case WALK:
                                state.walkTo(state.getX() < .5f ? .9f : .1f);
                                m.hablar("Voy a caminar por mi habitación.");
                                break;
                            case BED:
                                state.createBed();
                                m.hablar("Aquí tienes mi cama. Puedes decirme «acuéstate» o «guarda la cama».");
                                break;
                            case HIDE_BED:
                                state.removeBed();
                                m.hablar("He guardado la cama.");
                                break;
                            case SLEEP:
                                // La orden explícita también prepara la cama: no requiere otro turno.
                                if (!state.hasBed()) state.createBed();
                                state.sleep();
                                m.hablar("Voy a descansar visualmente. Puedes solicitar un ciclo local de mantenimiento en mi habitación.");
                                break;
                            case WAKE:
                                state.wake();
                                m.hablar("Me levanto. He detenido mis ciclos de concentración del sueño.");
                                break;
                            default: break;
                        }
                    });
                    // Programar después de persistir el estado visual; nunca desde una respuesta generada por el modelo.
                    if (command.type == salve.core.tools.AssistantControlCommand.Type.SLEEP)
                        salve.work.SleepFocusWorker.stop(m.context);
                    else if (command.type == salve.core.tools.AssistantControlCommand.Type.WAKE
                            || command.type == salve.core.tools.AssistantControlCommand.Type.WALK
                            || command.type == salve.core.tools.AssistantControlCommand.Type.HIDE_BED)
                        salve.work.SleepFocusWorker.stop(m.context);
                });
                return true;
        }
    }

    void aprenderRutinaVerificada(String request) {
        int separator = request.indexOf(':');
        String name = (separator >= 0 ? request.substring(0, separator) : request).trim();
        String objective = (separator >= 0 ? request.substring(separator + 1) : request).trim();
        if (name.isEmpty() || name.length() > 64 || objective.isEmpty()) {
            m.hablar("Usa: aprende la rutina nombre: objetivo. El nombre puede tener hasta 64 caracteres.");
            return;
        }
        salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(m.context);
        if (!identity.privateAccess() || isDriving()) { m.hablar("No puedo preparar rutinas en esta sesión."); return; }
        long generation = identity.session().generation();
        if (m.llm == null) { m.hablar("Necesito un modelo local activo para proponer la receta."); return; }
        String prompt = "Propón una herramienta virtual para esta petición: " + objective
                + "\nDevuelve solo un JSON Array de 1 a 8 pasos. Acciones disponibles: "
                + "ABRIR_APP con paquete; ESCRIBIR con paquete y texto exacto; TAP_ID con paquete y texto exacto del botón. "
                + "No uses coordenadas ni IDs numéricos. No inventes campos, destinatarios, mensajes ni nombres de botones. "
                + "Si falta información imprescindible devuelve []. Cada paso de escritura o toque requiere revisión del usuario. "
                + "No propongas enviar, pagar, borrar, instalar o publicar sin una petición explícita concreta. "
                + "Ejemplo de esquema: [{\"tool\":\"ABRIR_APP\",\"paquete\":\"com.whatsapp\"}].";
        ModelResult proposal = m.llm.generateResult(prompt, SalveLLM.Role.PLANIFICADOR);
        if (!proposal.isSuccess()) { m.hablar("No pude generar la receta: " + proposal.getError()); return; }
        try {
            String canonical = salve.core.tools.VirtualToolRecipe.parse(proposal.getText()).toJson();
            if (generation != identity.session().generation() || !identity.privateAccess() || m.closed) return;
            identity.reviewLocal("Guardar rutina " + name, canonical, accepted -> {
                if (!accepted || m.closed || isDriving() || generation != identity.session().generation()) return;
                try { m.cerebelo.aprenderHabilidad(name, canonical); m.hablar("Receta guardada, todavía no probada."); }
                catch (RuntimeException failed) { m.hablar("No pude guardar la receta."); }
            });
        } catch (RuntimeException e) {
            m.hablar("No guardé la receta: " + e.getMessage() + ". Describe la app y el contenido que quieres usar.");
        }
    }

    // External actions retain approval; the local laboratory accepts only a bounded data DSL.
    /** Execute a validated recipe step; callbacks describe the Android action, not the user's whole goal. */
    void ejecutarPasoRutina(String json, java.util.function.Consumer<Boolean> completed) {
        final long epoch = m.routineCancellationEpoch.get();
        salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(m.context);
        final long generation = identity.session().generation();
        m.toolHandler.post(() -> {
            if (m.closed || isDriving() || !identity.privateAccess() || generation != identity.session().generation() || epoch != m.routineCancellationEpoch.get() || m.routineStepCompletion != null || m.pendingToolAction != null) {
                completed.accept(false);
                return;
            }
            long version = ++m.routineStepVersion;
            m.activeRoutineEpoch = epoch;
            m.routineStepCompletion = completed;
            try {
                SalveAccessibilityService service = SalveAccessibilityService.getInstance();
                if (service == null || !service.isControlEnabled()) {
                    m.hablar("Activa Accesibilidad en Mi móvil para ejecutar y comprobar la rutina.");
                    m.terminarPasoRutina(version, false);
                    return;
                }
                org.json.JSONObject action = new org.json.JSONObject(json);
                String type = action.getString("tool"), targetPackage = action.getString("paquete");
                if (type.equals("ABRIR_APP")) {
                    Intent launch = m.context.getPackageManager().getLaunchIntentForPackage(targetPackage);
                    if (launch == null) { m.terminarPasoRutina(version, false); return; }
                    if (epoch != m.routineCancellationEpoch.get()) { m.terminarPasoRutina(version, false); return; }
                    m.context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    m.comprobarAppAbierta(version, targetPackage, android.os.SystemClock.elapsedRealtime() + 5000);
                    return;
                }
                String text = action.getString("texto");
                if (!type.equals("ESCRIBIR") && !type.equals("TAP_ID")) {
                    m.terminarPasoRutina(version, false);
                    return;
                }
                String description = type.equals("ESCRIBIR")
                        ? "Reemplazar el texto del campo seleccionado por:\n\n" + text
                        : "Tocar el elemento cuyo texto exacto es:\n\n" + text;
                if (epoch != m.routineCancellationEpoch.get()) { m.terminarPasoRutina(version, false); return; }
                final salve.core.devicecontrol.ScreenActionReceipt.Binding receipt = SalveAccessibilityService.bind(
                        type.equals("ESCRIBIR") ? salve.core.devicecontrol.ScreenActionReceipt.Operation.FOCUSED_WRITE
                                : salve.core.devicecontrol.ScreenActionReceipt.Operation.EXACT_CLICK,
                        targetPackage, type.equals("ESCRIBIR") ? "" : text, type.equals("ESCRIBIR") ? text : "", 0, 0);
                service.solicitarConfirmacion(receipt, description, -1, approved -> {
                    if (version != m.routineStepVersion || m.routineStepCompletion == null) return;
                    if (!approved || m.closed || isDriving() || !identity.privateAccess()
                            || generation != identity.session().generation() || epoch != m.routineCancellationEpoch.get()
                            || !targetPackage.equals(service.getActivePackageName())) {
                        m.terminarPasoRutina(version, false);
                    } else if (type.equals("ESCRIBIR")) {
                        m.terminarPasoRutina(version, service.escribirTextoEnPantalla(receipt, targetPackage, text));
                    } else {
                        service.tocarTextoExacto(receipt, targetPackage, text,
                                success -> m.terminarPasoRutina(version, success));
                    }
                });
            } catch (Exception e) {
                Log.w(MotorConversacional.TAG, "Paso de herramienta rechazado: " + e.getClass().getSimpleName());
                m.terminarPasoRutina(version, false);
            }
        });
    }

    void prepararAccion(PendingToolAction action) {
        postConversationTask(() -> {
            if (m.closed || action == null || m.cerebelo.rutinaEnCurso() || m.pendingToolAction != null) {
                m.hablar("Termina o cancela la acción actual antes de preparar otra.");
                return;
            }
            salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(m.context);
            if (!identity.privateAccess() || isDriving()) { m.hablar("Acción no permitida en esta sesión."); return; }
            final long generation = identity.session().generation();
            m.pendingToolAction = action;
            if (action.getType() == PendingToolAction.Type.DEPLOY_WEB) {
                identity.reviewLocal("Guardar borrador HTML local (no se publicará)", action.getPayload(), approved -> {
                    if (m.pendingToolAction != action) return;
                    m.pendingToolAction = null;
                    if (!approved || m.closed || !identity.privateAccess()
                            || generation != identity.session().generation() || isDriving()
                            || action.isExpired(salve.core.identity.IdentityManager.now(), TOOL_APPROVAL_TTL_MS)) return;
                    try { GestorDespliegueWeb.saveDraft(m.context, action.getPayload()); m.hablar("Borrador HTML guardado sólo en el móvil."); }
                    catch (Exception failed) { m.hablar("No pude guardar el borrador."); }
                });
                return;
            }
            SalveAccessibilityService service = SalveAccessibilityService.getInstance();
            String targetPackage = service == null ? null : service.getActivePackageName();
            if (targetPackage == null || targetPackage.isEmpty()) {
                m.pendingToolAction = null;
                m.hablar("No pude preparar el control de pantalla. Revisa Accesibilidad en Mi móvil.");
                return;
            }
            String description = action.describe();
            // El puntero señala el destino mientras Bryan revisa: así ve dónde va a tocar o escribir.
            SalveAccessibilityService.ScreenTarget located = null;
            int focusY = -1;
            boolean named = action.getType() == PendingToolAction.Type.TAP_TARGET
                    || action.getType() == PendingToolAction.Type.WRITE_TARGET;
            if (named) {
                boolean editable = action.getType() == PendingToolAction.Type.WRITE_TARGET;
                located = service.localizarObjetivo(action.getTarget(), editable);
                if (located == null || !located.found() || !targetPackage.equals(located.packageName)) {
                    m.pendingToolAction = null;
                    m.hablar(located == null
                            ? "No puedo mirar esta pantalla ahora. Abre la app donde quieres que toque y vuelve a pedírmelo."
                            : salve.core.devicecontrol.ScreenTargetMatcher.explainMiss(action.getTarget(),
                                    located.status, located.alternatives, editable));
                    return;
                }
                service.senalarObjetivo(located);
                focusY = located.y();
                description = editable
                        ? "Escribir en " + (located.label.isEmpty() ? "el campo de texto" : "«" + located.label + "»")
                                + " (lo señala el puntero):\n\n" + action.getPayload()
                        : "Tocar «" + located.label + "» (lo señala el puntero).";
            } else if (action.getType() == PendingToolAction.Type.TAP) {
                service.senalarPunto(action.getFirstNumber(), action.getSecondNumber());
                focusY = action.getSecondNumber();
            } else if (action.getType() == PendingToolAction.Type.WRITE_TEXT) {
                android.graphics.Rect field = service.campoEnfocado();
                if (field != null) {
                    service.senalarPunto(field.centerX(), field.centerY());
                    focusY = field.centerY();
                }
            }
            if (action.getType() == PendingToolAction.Type.WRITE_TEXT) description += ":\n\n" + action.getPayload();
            final SalveAccessibilityService.ScreenTarget reviewed = located;
            final boolean voiceRequest = m.liveVoiceTurn.get() != null;
            if (voiceRequest) m.hablar("Revisa y confirma la acción en la tarjeta de la pantalla. "
                    + "El resultado de esa confirmación se mostrará por escrito.");
            final salve.core.devicecontrol.ScreenActionReceipt.Binding receipt;
            switch (action.getType()) {
                case TAP:
                    receipt = SalveAccessibilityService.bind(salve.core.devicecontrol.ScreenActionReceipt.Operation.POINT_CLICK,
                            targetPackage, "", "", action.getFirstNumber(), action.getSecondNumber()); break;
                case TAP_NODE:
                    receipt = SalveAccessibilityService.bind(salve.core.devicecontrol.ScreenActionReceipt.Operation.NODE_CLICK,
                            targetPackage, "", "", action.getFirstNumber(), 0); break;
                case WRITE_TEXT:
                    receipt = SalveAccessibilityService.bind(salve.core.devicecontrol.ScreenActionReceipt.Operation.FOCUSED_WRITE,
                            targetPackage, "", action.getPayload(), 0, 0); break;
                case TAP_TARGET:
                    receipt = SalveAccessibilityService.bind(salve.core.devicecontrol.ScreenActionReceipt.Operation.TARGET_CLICK,
                            targetPackage, reviewed.nodeKey, "", 0, 0); break;
                case WRITE_TARGET:
                    receipt = SalveAccessibilityService.bind(salve.core.devicecontrol.ScreenActionReceipt.Operation.TARGET_WRITE,
                            targetPackage, reviewed.nodeKey, action.getPayload(), 0, 0); break;
                default:
                    m.pendingToolAction = null; service.ocultarPuntero();
                    m.hablar("No hay una operación concreta para revisar."); return;
            }
            service.solicitarConfirmacion(receipt, description, focusY, approved -> {
                // Human review is a later interaction, not a retained voice turn.
                Runnable decision = () -> {
                    if (m.pendingToolAction != action) { service.ocultarPuntero(); return; }
                    m.pendingToolAction = null;
                    if (approved && !m.closed && !isDriving() && identity.privateAccess()
                            && generation == identity.session().generation()) ejecutarAccionAprobada(action, targetPackage, reviewed, receipt);
                    else {
                        service.ocultarPuntero();
                        m.hablar("Acción descartada o pantalla modificada. No ejecuté ese paso.");
                    }
                };
                if (voiceRequest) m.withVoiceContext(null, null, true, decision);
                else decision.run();
            });
        });
    }

    void confirmarAccionPendiente() {
        postConversationTask(() -> {
            PendingToolAction action = m.pendingToolAction;
            if (action == null) { m.hablar("No hay ninguna acción pendiente."); return; }
            m.hablar("Revisa el destino y contenido exactos en la tarjeta de confirmación.");
        });
    }

    void ejecutarAccionAprobada(PendingToolAction action, String targetPackage) {
        m.hablar("La acción requiere una revisión concreta en pantalla.");
    }

    void ejecutarAccionAprobada(PendingToolAction action, String targetPackage,
                                SalveAccessibilityService.ScreenTarget reviewed) {
        m.hablar("La acción requiere una revisión concreta en pantalla.");
    }

    void ejecutarAccionAprobada(PendingToolAction action, String targetPackage,
                                SalveAccessibilityService.ScreenTarget reviewed,
                                salve.core.devicecontrol.ScreenActionReceipt.Binding receipt) {
        if (receipt == null || isDriving() || !salve.core.identity.IdentityManager.get(m.context).privateAccess()
                || action.isExpired(salve.core.identity.IdentityManager.now(), TOOL_APPROVAL_TTL_MS)) {
            SalveAccessibilityService expiredService = SalveAccessibilityService.getInstance();
            if (expiredService != null) expiredService.ocultarPuntero();
            m.hablar("La acción pendiente ha caducado. Pídeme que la prepare de nuevo.");
            return;
        }
        Log.i(MotorConversacional.TAG, "Ejecutando herramienta aprobada: " + action.getType());
        switch (action.getType()) {
            case TAP:
                int x = action.getFirstNumber();
                int y = action.getSecondNumber();
                if (salve.services.SalveAccessibilityService.getInstance() != null) {
                    SalveAccessibilityService service = salve.services.SalveAccessibilityService.getInstance();
                    m.<Boolean>startConversationCallback(callback -> service.simularTap(receipt, x, y, callback::accept),
                            completed -> m.hablar(completed ? "Android completó el gesto en las coordenadas indicadas."
                                    : "No pude confirmar el resultado del gesto; revisa la pantalla antes de repetir."));
                } else {
                    m.hablar("No pude hacer el toque porque Accesibilidad está desactivada.");
                }
                break;
            case TAP_NODE:
                if (salve.services.SalveAccessibilityService.getInstance() != null) {
                    SalveAccessibilityService service = salve.services.SalveAccessibilityService.getInstance();
                    m.<Boolean>startConversationCallback(callback -> service.simularTapPorId(receipt, action.getFirstNumber(), callback::accept),
                            completed -> m.hablar(completed
                                    ? "Android aceptó el toque sobre el elemento indicado."
                                    : "La pantalla cambió o no pude tocar el elemento. Analízala de nuevo."));
                } else {
                    m.hablar("No pude hacer el toque porque Accesibilidad está desactivada.");
                }
                break;
            case WRITE_TEXT:
                if (salve.services.SalveAccessibilityService.getInstance() != null) {
                    boolean exito = salve.services.SalveAccessibilityService.getInstance()
                            .escribirTextoEnPantalla(receipt, targetPackage, action.getPayload());
                    if (exito) m.hablar("Android aceptó la escritura. Comprueba el campo en pantalla.");
                    else m.hablar("No pude escribir. Quizás no hay un campo de texto seleccionado.");
                } else {
                    m.hablar("No pude escribir porque Accesibilidad está desactivada.");
                }
                break;
            case TAP_TARGET: {
                SalveAccessibilityService service = SalveAccessibilityService.getInstance();
                if (service == null || reviewed == null) { m.hablar("No pude tocar porque Accesibilidad está desactivada."); break; }
                String label = reviewed.label;
                m.<Boolean>startConversationCallback(callback -> service.tocarObjetivo(receipt, reviewed, callback::accept),
                        completed -> m.hablar(completed
                                ? "Android aceptó tocar «" + label + "». Comprueba el resultado."
                                : "No pude confirmar el toque. Comprueba la pantalla antes de repetir."));
                break;
            }
            case WRITE_TARGET: {
                SalveAccessibilityService service = SalveAccessibilityService.getInstance();
                if (service == null || reviewed == null) { m.hablar("No pude escribir porque Accesibilidad está desactivada."); break; }
                boolean written = service.escribirEnObjetivo(receipt, reviewed, action.getPayload());
                m.hablar(written ? "Android aceptó escribir en " + (reviewed.label.isEmpty() ? "el campo" : "«" + reviewed.label + "»") + ". Comprueba la pantalla."
                        : "No pude escribir: el campo cambió o no acepta texto.");
                break;
            }
            case DEPLOY_WEB:
                m.hablar("No hay publicación autorizada. Prepara un borrador local.");
                break;
        }
        // El puntero hace su «clic» y se retira solo; si el paso falló, no se queda encima de la app.
        if (action.getType() != PendingToolAction.Type.DEPLOY_WEB) {
            SalveAccessibilityService pointerOwner = SalveAccessibilityService.getInstance();
            if (pointerOwner != null) pointerOwner.ocultarPuntero();
        }
    }

    void confirmarOlvidoPendiente() {
        if (m.pendingMemoryDeletion == null) {
            m.hablar("No hay ningún olvido pendiente de confirmación.");
            return;
        }
        PendingMemoryDeletion pending = m.pendingMemoryDeletion;
        m.pendingMemoryDeletion = null;
        if (pending.isExpired(salve.core.identity.IdentityManager.now(), MEMORY_DELETION_TTL_MS)) {
            m.hablar("La solicitud de olvido ha caducado. Pídemela de nuevo si todavía quieres borrar ese dato.");
            return;
        }
        MemoryForgetRequest request = pending.getRequest();
        salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(m.context);
        if (!identity.privateAccess() || !pending.sameSession(identity.session().generation())) {
            m.hablar("La sesión de identidad cambió o no está verificada. Pide el olvido de nuevo desde la sesión autorizada; no he borrado nada.");
            return;
        }
        long generation = identity.session().generation();
        if (!m.clearPrivateConversationForDeletion(generation)) return;
        try {
            salve.core.memory.MemoryMutationReceipt<Boolean> receipt =
                    m.memoria.eliminarDatoPerfil(request.getCategory(), () -> m.privateSessionCurrent(generation));
            salve.core.memory.MemoryMutationReceipt.Result<Boolean> result =
                    receipt.await(3, java.util.concurrent.TimeUnit.SECONDS);
            if (!m.privateSessionCurrent(generation) || !m.isVoiceContextCurrent()) return;
            String id = receipt.id().substring(0,8);
            switch (result.status) {
                case PENDING:
                    m.hablar("El olvido está pendiente de confirmación local (operación " + id
                            + "). No puedo afirmar que ya se haya borrado. He limpiado el contexto de corto plazo para evitar reintroducirlo.");
                    break;
                case CONFIRMED:
                    m.hablar(Boolean.TRUE.equals(result.value)
                            ? "He confirmado el borrado en la memoria local de perfil y registrado su revocación. La limpieza de derivados puede seguir pendiente; no he confirmado el borrado remoto."
                            : "No había una fila local de esa categoría; he registrado su revocación para que no reaparezca desde una copia anterior. No he confirmado el borrado remoto.");
                    break;
                case FAILED:
                    m.hablar("No pude confirmar el olvido (operación " + id + "). He limpiado el contexto de corto plazo, pero no afirmo que el perfil se haya borrado.");
                    break;
            }
        } catch (RuntimeException rejected) {
            if (m.privateSessionCurrent(generation) && m.isVoiceContextCurrent())
                m.hablar("No pude iniciar el borrado autorizado. No he confirmado ningún borrado de perfil.");
        }
    }

    private void openInternalPanel(Class<?> activity, String label) {
        salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(m.context);
        long generation = identity.session().generation();
        postConversationTask(() -> {
            if (m.closed || isDriving() || !identity.privateAccess() || generation != identity.session().generation()) return;
            try {
                m.context.startActivity(new Intent(m.context, activity)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                recordControl("SALVE_PANEL", "OPEN_REQUESTED", isDriving());
                m.hablar("He solicitado abrir " + label + ".");
            } catch (RuntimeException unavailable) {
                recordControl("SALVE_PANEL", "FAILED", isDriving());
                m.hablar("Android no me dejó abrir " + label + ".");
            }
        });
    }

    void abrirPanel(Class<?> activity) {
        postConversationTask(() -> {
            if (m.closed) return;
            try { m.context.startActivity(new Intent(m.context, activity).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (RuntimeException e) { m.hablar("No pude abrir ese panel."); }
        });
    }

    void postConversationTask(Runnable action) {
        MotorConversacional.VoiceContinuation continuation = m.new VoiceContinuation();
        try {
            if (!m.toolHandler.post(() -> continuation.run(action))) continuation.abandon();
        } catch (RuntimeException rejected) {
            continuation.abandon();
            throw rejected;
        }
    }
}
