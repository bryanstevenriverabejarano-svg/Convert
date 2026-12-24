package salve.core;

import android.content.Intent;
import android.util.Log;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.Map;
import salve.core.cognition.CognitiveTurn;
import java.util.Locale;
import salve.core.tools.PendingToolAction;

/**
 * Mirarme por dentro: mi estado real, mi mapa de la mente, mis funciones y las órdenes sobre mí misma.
 * Sacado de MotorConversacional para aligerarlo; usa la clase original a través de {@code m}.
 */
final class SelfInspectionDesk {
    private final MotorConversacional m;

    SelfInspectionDesk(MotorConversacional m) { this.m = m; }

    /**
     * Bryan le pidió mirar su código o guardar un informe y el modelo contestó sin usar la herramienta
     * («no tengo acceso a mi código»). Igual que con los informes de sueño: el controlador consulta el
     * índice real, lo cuenta tal cual y, si pidió PDF, lo guarda en la biblioteca de informes.
     */
    CognitiveTurn.Outcome selfInspectionFallback(String input, Map<String, CognitiveTurn.Tool> tools,
            CognitiveTurn.Outcome outcome) {
        if (!m.creatorSide() || !m.isVoiceContextCurrent() || outcome == null || outcome.handedOff) return outcome;
        boolean codeOffered = tools.containsKey(salve.core.mind.SelfCode.TOOL)
                && salve.core.mind.SelfCode.explicitCodeRequest(input);
        boolean reportOffered = tools.containsKey(salve.core.reports.SelfReport.TOOL)
                && salve.core.reports.SelfReport.requested(input);
        if (!codeOffered && !reportOffered) return outcome;
        com.google.gson.JsonArray receipts = outcome.receipts();
        boolean codeChecked = MotorConversacional.completedReceipt(receipts, salve.core.mind.SelfCode.TOOL);
        boolean reportSaved = MotorConversacional.completedReceipt(receipts, salve.core.reports.SelfReport.TOOL);
        String modelText = outcome.result != null && outcome.result.isSuccess() ? outcome.result.getText() : null;
        String text;
        boolean indexOnly = false;
        if (codeOffered && !codeChecked) {
            indexOnly = true;
            text = salve.core.mind.SelfCodeLoader.get(m.context).report(input)
                    .replace("Archivos y métodos que he inspeccionado:", "Entradas del índice (sin lectura del código fuente):");
            salve.core.trace.ExecutionTrace.note("RUTA DE AUTOINSPECCIÓN",
                    "El modelo no consultó self.code; respuesta sustituida por el índice real de su código.");
        } else if (reportOffered && !reportSaved && modelText != null && !modelText.trim().isEmpty()) {
            text = modelText.trim();
        } else {
            return outcome;
        }
        if (reportOffered && !reportSaved) {
            if (!m.creatorSide() || !m.isVoiceContextCurrent()) return outcome;
            String body = indexOnly ? salve.core.reports.SelfReport.composeIndexEvidence(text)
                    : salve.core.reports.SelfReport.compose("Hipótesis de la conversación (no verificadas)", text);
            java.io.File saved = salve.core.reports.AutonomousReportWriter.saveText(m.context, body,
                    () -> m.creatorSide() && m.isVoiceContextCurrent());
            if (!m.creatorSide() || !m.isVoiceContextCurrent()) return outcome;
            text += saved != null
                    ? "\n\nHe guardado este informe en PDF (" + saved.getName() + ") en Registro de ejecución → Informes."
                    : "\n\nNo he podido guardar el PDF en mi biblioteca de informes.";
            salve.core.trace.ExecutionTrace.note("INFORME PDF",
                    saved != null ? "Guardado por el controlador: " + saved.getName() : "Falló al escribir el PDF.");
        }
        return CognitiveTurn.Outcome.groundedText(text);
    }
    /**
     * Saber cuándo no puede pensar bien (la idea de la conciencia antigua, que nunca se conectó):
     * con qué piensa ahora y cuánta memoria le queda, en hechos.
     */
    /** Abre el mapa de su mente (solo a Bryan) y dice qué es. */
    String abrirMapaMente() {
        if (!m.creatorSide()) return "El mapa de mi mente tiene recuerdos privados de Bryan; solo se lo enseño a él.";
        try {
            m.context.startActivity(new Intent(m.context, salve.presentation.ui.MindMapActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return "Te abro el mapa de mi mente: mis creencias con los recuerdos en que se basan, mis preguntas, lo que he aprendido, "
                    + "las personas que conozco y los temas de mis recuerdos. Toca cualquier punto para ver qué es.";
        } catch (RuntimeException unavailable) { return "No pude abrir el mapa. Está en el menú → Reflexiones → Mapa de su mente."; }
    }

    String estadoReal() {
        StringBuilder b = new StringBuilder("ESTADO_REAL (hechos de este momento; si viene al caso, cuéntalo con naturalidad y sin tecnicismos): ");
        b.append("pienso con ").append(m.getCompactModelStatus());
        ModelMemoryPolicy.Snapshot ram = DeviceModelMemory.read(m.context);
        if (ram.known()) b.append("; memoria libre del móvil ").append(ram.available / (1024 * 1024)).append(" MB")
                .append(ram.low ? " (poca: puedo ir más lenta o cortarme)" : " (suficiente)");
        if (m.lastConversationResult != null && !m.lastConversationResult.isSuccess()) b.append("; mi última respuesta falló");
        return b.append('.').toString();
    }

    String cognitiveCore() {
        if (m.cognitiveCore != null) return m.cognitiveCore;
        StringBuilder text = new StringBuilder();
        try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(
                m.context.getAssets().open("prompts/salve_cognitive_core_v1.txt"), java.nio.charset.StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) text.append(line).append('\n');
        } catch (java.io.IOException missing) { Log.w(MotorConversacional.TAG, "Núcleo completo no disponible; usando política compacta", missing); }
        return m.cognitiveCore = text.toString();
    }

     JsonObject cognitiveState() {
        JsonObject state = new JsonObject();
        state.addProperty("at_ms", System.currentTimeMillis());
        state.addProperty("source", "Android/controller");
        ModelMemoryPolicy.Snapshot ram = DeviceModelMemory.read(m.context);
        state.addProperty("ram_available", ram.known() ? ram.available : null);
        state.addProperty("low_memory", ram.known() ? ram.low : null);
        // No requested model is labelled active: withEngine fills it after successful initialization.
        state.addProperty("phase", "before_inference");
        PendingToolAction pending = m.pendingToolAction;
        state.addProperty("pending_action", pending == null ? "none" : pending.getType().name());
        return state;
    }

    void entenderFuncionPropia(String entrada, boolean privateSelf) {
        salve.core.cognition.ActionMeaning.Match match = null;
        if (privateSelf && entrada != null && salve.core.cognition.SelfCommandIntent.detected(entrada).isEmpty()) {
            try { match = m.mind().understandAction(entrada); }
            catch (RuntimeException unavailable) { match = null; }
        }
        salve.core.cognition.ActionMeaning.remember(entrada, match);
        if (match != null)
            salve.core.trace.ExecutionTrace.note("ACCIÓN ENTENDIDA POR SIGNIFICADO",
                    match.command + " ≈ «" + match.example + "» ("
                            + String.format(java.util.Locale.ROOT, "%.3f", match.score) + "); el LLM decide si la usa");
    }
    /**
     * Una sola implementación de cada función propia, la usen las órdenes directas (sin modelo)
     * o el LLM a través de self.command. Lo que hace (encender/apagar, qué voz, qué pestaña,
     * qué gesto) sale siempre de lo que dijo Bryan, nunca de los argumentos del modelo.
     */
    String runSelfCommand(salve.core.cognition.SelfCommandIntent.Command command, String entrada) {
        // Internal panels can be requested from any input mode; Android is
        // responsible for any platform-level restrictions on a launched activity.
        switch (command) {
            case MEMORY_HEALTH:
                return m.creatorSide() ? m.mind().memoryHealth() : "Eso es privado de Bryan: se lo cuento cuando se verifique.";
            case SYNERGY_STATUS: return salve.core.synergy.SynergyRuntime.get(m.context).status();
            case MODEL_STATUS: return m.getModelStatusDescription();
            case DOWNLOAD_STATUS:
                return salve.work.ModelDownloadWorker.describe(m.context)
                        + (m.llm == null ? "" : "\nModelo en uso: " + m.llm.getStatusDescription());
            case SELF_PR_STATUS: return m.creatorSide() ? m.selfPr.status() : "Información privada del propietario.";
            case SELF_PR_OPEN: return m.creatorSide() && m.isVoiceContextCurrent() ? m.selfPr.run(entrada) : "Solo una petición vigente del propietario puede iniciar una propuesta.";
            case IMPROVEMENT_PROPOSALS: return m.creatorSide() ? m.examen.proposals() : "Información privada del propietario.";
            case CAUSAL_MEMORY:
                if (!m.creatorSide()) return "Eso es privado de Bryan: se lo cuento cuando se verifique.";
                return m.memoriaCausal == null ? "Mi memoria causal no está disponible." : m.memoriaCausal.describe();
            case EVOLUTION_STATUS: {
                if (!m.creatorSide()) return "Información privada del propietario.";
                salve.core.selfpr.EvolutionCycle.Plan plan = salve.core.selfpr.EvolutionCycle.load(m.context);
                StringBuilder out = new StringBuilder("Estudio: ").append(plan.title).append(" (fuente: ").append(plan.source)
                        .append("). Estado: ").append(plan.status).append(". Revisión local de propuestas: ")
                        .append(salve.core.selfpr.EvolutionCycle.autonomous(m.context) ? "encendida" : "apagada").append('.');
                for (salve.core.selfpr.EvolutionCycle.Phase phase : plan.phases)
                    out.append("\n").append(phase.number).append(". ").append(phase.name).append(" [").append(phase.state)
                            .append("]: ").append(phase.reasoning);
                return out.toString();
            }
            case EAR_MODE: {
                salve.core.voice.EarMode.Command oidos = salve.core.voice.EarMode.parse(entrada);
                return oidos == null ? "No entendí si activar o desactivar el modo oídos." : m.mesaVoz.cambioModoOidos(oidos);
            }
            case VOICE_ENGINE: {
                salve.core.voice.VoiceEngineCommand.Target voz = salve.core.voice.VoiceEngineCommand.parse(entrada);
                return voz == null ? "No entendí qué voz quieres." : m.mesaVoz.cambioDeVoz(voz);
            }
            case LISTEN: {
                salve.core.voice.ListenCommand listen = salve.core.voice.ListenCommand.parse(entrada);
                return listen == null ? "No entendí qué quieres que escuche." : m.mesaVoz.escuchar(listen);
            }
            case MIND_MAP: return abrirMapaMente();
            case OPEN_JOURNAL: {
                if (!m.creatorSide() || !m.isVoiceContextCurrent()) return "Solo el propietario verificado puede abrir sus informes.";
                String openTab = salve.core.reports.ReportLibrary.openRequest(entrada);
                if (openTab == null) return "No entendí qué registro abrir.";
                boolean library = salve.core.reports.ReportLibrary.TAB_LIBRARY.equals(openTab);
                long expected = salve.core.identity.IdentityManager.get(m.context).session().generation();
                boolean queued = m.toolHandler.post(() -> {
                    if (m.closed || !m.creatorSide()
                            || salve.core.identity.IdentityManager.get(m.context).session().generation() != expected) return;
                    try {
                        m.context.startActivity(new android.content.Intent(m.context,
                                salve.presentation.ui.ExecutionJournalActivity.class)
                                .putExtra(salve.presentation.ui.ExecutionJournalActivity.EXTRA_TAB, openTab)
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP));
                    } catch (RuntimeException unavailable) { salve.core.SafeLog.w("Salve/Informes", "No se abrió el registro", unavailable); }
                });
                if (!queued) return "No pude solicitar la apertura del registro.";
                return library ? "Solicité abrir la biblioteca de informes en pantalla."
                        : "Solicité abrir el registro de ejecución en pantalla.";
            }
            case BODY_ACTION: {
                String bodyReply = salve.avatar.AstralBodySense.command(entrada);
                if (bodyReply == null) return "No entendí qué movimiento quieres que haga.";
                m.registrarAccion(salve.core.mind.SelfActionLog.Kind.BODY, entrada.trim(),
                        "me lo pidió Bryan y mi código de cuerpo lo ejecutó (parpadeo, pelo o luz de los circuitos)");
                return bodyReply;
            }
            case WAKE_WORD_ON:
                return m.creatorSide() ? salve.services.WakeWordService.enable(m.context)
                        : "Solo Bryan verificado puede activar que me despierten por mi nombre.";
            case WAKE_WORD_OFF: return salve.services.WakeWordService.disable(m.context);
            case DEFAULT_ASSISTANT:
                try {
                    m.context.startActivity(new android.content.Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (RuntimeException unavailable) { Log.w(MotorConversacional.TAG, "No se pudieron abrir las apps predeterminadas"); }
                return salve.core.voice.AssistantLaunch.HOW_TO;
            case STORY_SHELF:
                return m.creatorSide() ? m.lectura.abrirRepertorio() : "Mis cuentos guardados son de Bryan: te los enseño cuando se verifique.";
            case CHESS_START:
                return m.gestorAjedrez.abrirTablero();
            default:
                return "No tengo esa función.";
        }
    }
}
