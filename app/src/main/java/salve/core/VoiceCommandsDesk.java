package salve.core;

import android.content.Context;
import salve.avatar.AvatarMotionProtocol;

/**
 * Órdenes de voz, oídos, música y cambio de modelo (qué modelo uso, mi voz, escuchar audio).
 * Sacado de MotorConversacional para aligerarlo; usa la clase original a través de {@code m}.
 */
final class VoiceCommandsDesk {
    private final MotorConversacional m;

    VoiceCommandsDesk(MotorConversacional m) { this.m = m; }

    /**
     * «Descarga Gemma 4 E4B» / «usa el modelo Gemma 4 E2B» / «usa el modelo rápido»: cambio explícito de
     * modelo local. Se guarda (activateDownloadedModel) y sigue al volver a abrir la app hasta que Bryan
     * pida otro; elegir E2B a mano además apaga la mejora automática a E4B.
     */
    String cambioDeModelo(String input) {
        salve.core.voice.ModelSwitchCommand.Target target = salve.core.voice.ModelSwitchCommand.parse(input);
        if (target == null) return null;
        if (!verifiedVisibleOwner()) return "Para cambiar el modelo, verifica tu identidad en la conversación visible.";
        String wanted = target == salve.core.voice.ModelSwitchCommand.Target.E2B
                ? LocalModelPolicy.UNCENSORED_E2B : LocalModelPolicy.UNCENSORED;
        String active = LocalModelPolicy.idForPath(SalveLLM.getInstance(m.context).activeModelPath());
        if (wanted.equals(active))
            return "Ya estoy usando " + wanted + ". Me quedo con él hasta que me pidas otro.";
        return cambioASinCensura(wanted);
    }
    /** «Léeme la pantalla»: Salve lee en voz alta lo que Bryan tiene delante (Accesibilidad). */
    boolean leerPantalla(String input) {
        if (!salve.core.voice.ScreenReadCommand.matches(input)) return false;
        salve.services.SalveAccessibilityService eyes = salve.services.SalveAccessibilityService.getInstance();
        if (eyes == null || !eyes.isControlEnabled()) {
            m.hablar("Para ver tu pantalla necesito «Sistema Motor de Salve» activado en Ajustes > Accesibilidad. Actívalo y vuelve a pedírmelo.");
            return true;
        }
        salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(m.context);
        if (!identity.privateAccess() || !m.hasOfflineVoice()) {
            m.hablar("La lectura privada necesita verificación y una voz local."); return true;
        }
        try { if (salve.core.driving.DrivingModeManager.get(m.context).isActive()) { m.hablar("Lee la pantalla cuando estés estacionado."); return true; } }
        catch (RuntimeException unavailable) { return true; }
        long generation = identity.session().generation();
        long observation = m.observationGeneration.get();
        String packageName = eyes.getActivePackageName();
        int window = eyes.getActiveWindowId();
        if (window < 0 || !salve.core.voice.ScreenReadCommand.isUserApp(packageName,m.context.getPackageName())) {
            m.hablar("Abre la ventana que deseas leer antes de solicitarlo."); return true;
        }
        m.<String>startConversationCallback(callback -> eyes.leerPantallaDelUsuario(callback), text -> {
            if (m.closed || !identity.privateAccess() || generation != identity.session().generation()
                    || observation != m.observationGeneration.get() || !m.hasOfflineVoice()
                    || eyes != salve.services.SalveAccessibilityService.getInstance()
                    || window != eyes.getActiveWindowId() || !packageName.equals(eyes.getActivePackageName())) return;
            // Do not write to history or publish private content to chat/overlay.
            m.deliverResponse(text, AvatarMotionProtocol.parse(""), false, false, true);
        });
        return true;
    }

    /**
     * «Dale play», «pausa la música», «siguiente», «¿qué suena?», «léeme mis listas»: la música de otra
     * app (Spotify). Ver qué suena exige «Acceso a notificaciones»; conduciendo nunca abre ajustes.
     */
    private volatile long musicGeneration = -1;
    String controlMusica(String input) {
        salve.core.voice.MusicControlCommand.Action action = salve.core.voice.MusicControlCommand.parse(input);
        if (action == null) return null;
        salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(m.context);
        if (!identity.privateAccess()) return "Necesito acceso autorizado para controlar la música.";
        if (musicGeneration != identity.session().generation()) salve.core.voice.MusicSearchContext.clear();
        boolean driving;
        try { driving = salve.core.driving.DrivingModeManager.get(m.context).isActive(); }
        catch (RuntimeException unavailable) { driving = true; }
        // «Dale play» justo después de abrir una búsqueda significa «pon lo que buscamos», no reanudar
        // lo último que sonó (una vez puso la alarma de Bryan en vez del reggaetón que acababa de buscar).
        String searched = action == salve.core.voice.MusicControlCommand.Action.PLAY
                ? salve.core.voice.MusicSearchContext.pending(salve.core.identity.IdentityManager.now()) : null;
        if (action != salve.core.voice.MusicControlCommand.Action.NOW_PLAYING
                && action != salve.core.voice.MusicControlCommand.Action.LIST_PLAYLISTS)
            salve.core.voice.MusicSearchContext.clear();
        if (searched != null) {
            if (driving) return salve.devices.MusicController.playFromSearch(m.context, searched, null)
                    ? "Envié la petición a Spotify; reproducción no confirmada." : "No pude solicitar la reproducción.";
            return salve.devices.PhoneActions.requestMusic(m.context, searched).message();
        }
        switch (action) {
            case PLAY:
                return salve.devices.MusicController.play(m.context) ? "Envié la petición de reproducir; no está confirmada." : "No encontré qué música reanudar.";
            case PAUSE:
                return salve.devices.MusicController.pause(m.context) ? "Envié la petición de pausa; no está confirmada." : "No encontré música sonando.";
            case NEXT:
                return salve.devices.MusicController.next(m.context) ? "Envié la petición de siguiente; no está confirmada." : "No encontré música sonando.";
            case PREVIOUS:
                return salve.devices.MusicController.previous(m.context) ? "Envié la petición de anterior; no está confirmada." : "No encontré música sonando.";
            case NOW_PLAYING: {
                String now = salve.devices.MusicController.hasAccess(m.context) ? salve.devices.MusicController.nowPlaying(m.context) : null;
                if (now != null) return "Estado comunicado por el reproductor: " + now + ".";
                // Ninguna app dice qué suena (radio, la tele, un bar…): si Salve puede oír, escucha.
                // Do not open the microphone as a fallback to a metadata query.
                if (!salve.devices.MusicController.hasAccess(m.context)) return musicAccessHint(driving, "decirte qué suena");
                return "Ahora mismo no suena nada que pueda leer.";
            }
            case LIST_PLAYLISTS:
                return "Spotify no deja que otras apps lean tus listas desde el móvil, así que todavía no puedo leértelas. "
                        + "Sí puedo ponerlas: dime «pon mi lista» y su nombre, o «pon mis me gusta». "
                        + "Para leértelas habría que conectar tu cuenta de Spotify; pídemelo cuando estés parado.";
            case GRANT_ACCESS:
                return musicAccessHint(driving, "ver y controlar la música");
            default:
                return null;
        }
    }
    /**
     * Graba unos segundos y se los da al modelo para que los oiga. Espera a que Salve termine de hablar
     * para no oírse a sí misma; el audio solo vive en memoria.
     */
    String escuchar(salve.core.voice.ListenCommand listen) {
        if (m.llm == null || !m.llm.supportsAudio())
            return "Para oír necesito uno de los Gemma 4 sin censura con su archivo de visión y audio: dime «usa el modelo sin censura».";
        if (androidx.core.content.ContextCompat.checkSelfPermission(m.context, android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED)
            return "Necesito permiso de micrófono para escuchar. Dámelo en los ajustes de la app.";
        salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(m.context);
        if (!identity.privateAccess() || !m.conversationForeground || m.liveVoiceActive() || m.listening)
            return "Para analizar un sonido, cierra la conversación de voz y pide una captura explícita en la conversación escrita.";
        final long session = identity.session().generation();
        final long generation = m.observationGeneration.get();
        java.util.function.BooleanSupplier stopped = () -> m.closed || !m.conversationForeground || m.liveVoiceActive()
                || m.listening || generation != m.observationGeneration.get() || session != identity.session().generation()
                || !identity.privateAccess() || androidx.core.content.ContextCompat.checkSelfPermission(m.context,
                   android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED;
        if (!ambientCapture.compareAndSet(false,true)) return "Ya hay una captura activa. Espera o cancélala.";
        new Thread(() -> {
            byte[] wav = null;
            try {
                Thread.sleep(700);
                for (int i=0; i<60 && isSpeaking() && !stopped.getAsBoolean(); i++) Thread.sleep(100);
                if (stopped.getAsBoolean()) return;
                if (isSpeaking()) { m.hablar("No inicié la captura porque el audio todavía estaba sonando."); return; }
                wav = salve.devices.AudioClipRecorder.record(listen.seconds, () -> stopped.getAsBoolean() || isSpeaking());
                if (stopped.getAsBoolean() || isSpeaking() || wav == null) return;
                ModelResult heard = m.llm.generateAudioResult(listen.question, wav, () -> stopped.getAsBoolean() || isSpeaking());
                if (!stopped.getAsBoolean())
                    m.deliverResponse(heard.isSuccess() ? "Interpretación no verificada del audio: " + heard.getText()
                            : "No pude interpretar la captura.", AvatarMotionProtocol.parse(""), false, true, true);
            } catch (InterruptedException stoppedThread) { Thread.currentThread().interrupt(); }
            catch (RuntimeException unavailable) { if (!stopped.getAsBoolean()) m.hablar("No pude usar el micrófono."); }
            finally { if (wav != null) java.util.Arrays.fill(wav,(byte)0); ambientCapture.set(false); }
        }, "salve-oidos").start();
        return "Solicité una captura de " + listen.seconds + " segundos; solo si el micrófono está disponible y el turno sigue vigente.";
    }

    private final java.util.concurrent.atomic.AtomicBoolean ambientCapture = new java.util.concurrent.atomic.AtomicBoolean();
    boolean ambientCaptureActive() { return ambientCapture.get(); }
    private boolean isSpeaking() {
        try { return m.speechOutputPending() || (m.tts != null && m.tts.isSpeaking()); }
        catch (RuntimeException unavailable) { return true; }
    }

    String tonoOido() {
        String tone = m.pendingTone;
        m.pendingTone = null;
        return tone == null ? "" : "CÓMO LO HA DICHO BRYAN (lo has oído en su voz, no lo ha escrito): " + tone
                + ". Tenlo en cuenta con naturalidad; no lo menciones salvo que venga a cuento.\n";
    }

    /**
     * Tras abrir una búsqueda de música, conserva el término de forma acotada para una petición posterior.
     * No lee la pantalla ni añade una respuesta automática después de abrir la búsqueda.
     */
    void busquedaDeMusicaAbierta(String query) {
        salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(m.context);
        if (!identity.privateAccess()) return;
        musicGeneration = identity.session().generation();
        // Opening search is not consent to inspect its screen or speak account content.
        // Keep only the bounded context for a separate, explicit follow-up request.
        salve.core.voice.MusicSearchContext.opened(query, salve.core.identity.IdentityManager.now());
    }

    String cambioModoOidos(salve.core.voice.EarMode.Command command) {
        if (command == null) return "No se cambió la modalidad de transcripción.";
        boolean on = command == salve.core.voice.EarMode.Command.ON;
        if (on) {
            salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(m.context);
            boolean verified = identity.session().state() == salve.core.identity.SessionIdentity.State.VERIFIED_CREATOR
                    && identity.privateAccess();
            if (!salve.core.voice.EarMode.mayChange(command, verified, m.conversationForeground))
                return "Para cambiar a la transcripción del modelo, verifica tu identidad en la conversación visible.";
        }
        try {
            if (!m.context.getSharedPreferences("salve_prefs", Context.MODE_PRIVATE).edit()
                    .putBoolean(MotorConversacional.EAR_MODE_KEY, on).commit())
                return "No pude confirmar que la preferencia se guardara.";
        } catch (RuntimeException unavailable) {
            return "No pude confirmar que la preferencia se guardara.";
        }
        if (!on) return "He desactivado la transcripción por el modelo; se usará la modalidad de dictado disponible.";
        if (m.llm == null || !m.llm.supportsAudio())
            return "Guardé la selección, pero el modelo actual no admite audio. No inicié ninguna captura.";
        return "Guardé la selección de transcripción por el modelo. No inicia una captura por sí sola ni verifica identidad o emociones.";
    }
    /** «Usa tu voz nueva» / «usa la voz de Android». La elección se guarda. */
    private boolean verifiedVisibleOwner() {
        salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(m.context);
        return !m.closed && m.conversationForeground && identity.privateAccess()
                && identity.session().state() == salve.core.identity.SessionIdentity.State.VERIFIED_CREATOR;
    }

    String cambioDeVoz(salve.core.voice.VoiceEngineCommand.Target target) {
        if (target == null) return "No se cambió la voz.";
        if (!verifiedVisibleOwner()) return "Para cambiar la voz, verifica tu identidad en la conversación visible.";
        if (target == salve.core.voice.VoiceEngineCommand.Target.ANDROID) {
            if (!salve.core.voice.NeuralVoice.setEnabled(m.context, false)) return "No pude confirmar que la preferencia de voz se guardara.";
            return "Guardé la selección de voz de Android; todavía debe estar disponible una voz compatible.";
        }
        if (!salve.core.voice.NeuralVoice.packaged(m.context))
            return "Esta versión de la app no trae mi voz nueva; instala la última versión de Salve.";
        if (!salve.core.voice.NeuralVoice.setEnabled(m.context, true)) return "No pude confirmar que la preferencia de voz se guardara.";
        m.neuralVoiceBroken = false;
        if (!salve.core.voice.NeuralVoice.ready(m.context)) {
            try { salve.work.ModelDownloadWorker.enqueueOptional(m.context, salve.core.voice.NeuralVoice.ID); }
            catch (RuntimeException unavailable) { return "Guardé la selección, pero no pude solicitar su descarga."; }
            return "Solicité la descarga de la voz local (77 MB) por Wi-Fi; aún no está lista.";
        }
        return "He seleccionado la voz neuronal local española; aún debe cargar y reproducir. Puedes elegir otra voz de Android si prefieres acento latino.";
    }

    String musicAccessHint(boolean driving, String what) {
        if (salve.devices.MusicController.hasAccess(m.context)) return "Ya tengo acceso a la música.";
        if (driving) return "Para " + what + " necesito «Acceso a notificaciones». Cuando estés parado, dime "
                + "«dale acceso a la música» y te abro el ajuste.";
        return salve.devices.MusicController.openAccessSettings(m.context)
                ? "Te abro el ajuste: activa Salve en «Acceso a notificaciones». Solo lo uso para ver y controlar la música; "
                        + "no leo tus mensajes."
                : "No pude abrir el ajuste. Ve a Ajustes → Notificaciones → Acceso a notificaciones y activa Salve.";
    }
    /**
     * Gemma 4 E2B o E4B sin censura (GGUF, motor llama.cpp; por la gráfica si puede). Si ya está
     * descargado se carga «sí o sí»: varios intentos dejando que Android libere memoria; si aun así no
     * entra, se queda el modelo anterior. Si no, se descarga con Wi-Fi (archivo fijado y verificado por
     * SHA-256) y se activa. La elección se guarda y sigue al volver a abrir la app.
     */
    private String cambioASinCensura(String id) {
        if (!verifiedVisibleOwner()) return "Para cambiar el modelo, verifica tu identidad en la conversación visible.";
        salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(m.context);
        final long generation = identity.session().generation();
        boolean small = LocalModelPolicy.UNCENSORED_E2B.equals(id);
        String other = small ? "«usa el modelo Gemma 4 E4B»" : "«usa el modelo Gemma 4 E2B»";
        java.io.File model = new java.io.File(ModelStore.dir(m.context), LocalModelPolicy.uncensoredFile(id));
        if (!model.isFile()) {
            try { salve.work.ModelDownloadWorker.enqueueOptional(m.context, id); }
            catch (RuntimeException unavailable) { return "No pude solicitar la descarga; no he confirmado ningún cambio de modelo."; }
            return "Solicité la descarga de " + id + " (" + (small ? "3,5" : "5,3") + " GB) por Wi-Fi; no está activado todavía. "
                    + "Consulta el progreso en la notificación. Para cambiar al otro: " + other + ".";
        }
        String intent = ModelSelectionIntent.reserve(m.context);
        new Thread(() -> {
            java.util.function.BooleanSupplier stopped = () -> !verifiedVisibleOwner()
                    || identity.session().generation() != generation || !ModelSelectionIntent.matches(m.context, intent);
            try {
                ModelCatalog catalog = ModelCatalog.read(m.context.getAssets().open("config/models_optional.json"));
                ModelCatalog.Entry entry = catalog.findById(id);
                if (entry == null || !VerifiedModelFile.verifyExisting(model, entry.sizeBytes, entry.sha256, stopped)) {
                    if (!stopped.getAsBoolean()) m.hablar("No pude comprobar el archivo guardado. Conservé el modelo anterior; vuelve a solicitar la descarga de " + id + ".");
                    ModelSelectionIntent.retainPrevious(m.context, intent);
                    return;
                }
            } catch (Exception unavailable) {
                ModelSelectionIntent.retainPrevious(m.context, intent);
                if (!stopped.getAsBoolean()) m.hablar("No pude verificar el archivo. Conservo el modelo anterior.");
                return;
            }
            ModelResult result = ModelActivationRetry.run(
                    () -> SalveLLM.getInstance(m.context).activateDownloadedModel(model.getAbsolutePath(), false, stopped, intent),
                    stopped);
            if (stopped.getAsBoolean()) return;
            m.hablar(result.isSuccess()
                    ? "Ya uso " + id + ". Me quedo con él aunque cierres la app; para cambiar al otro: " + other + "."
                    : "No pude cargar " + id + " (" + result.getError() + "). Sigo con el modelo anterior.");
        }, "salve-model-switch").start();
        return "Cargando " + id + "… la primera vez tarda más porque prepara la gráfica.";
    }
}
