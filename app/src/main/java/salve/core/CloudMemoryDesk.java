package salve.core;

import java.util.Locale;
import salve.avatar.AvatarMotionProtocol;

/**
 * Mi memoria en la nube dentro de la conversación: contexto de pCloud, recuperar ahora y responder sobre mis recuerdos guardados.
 * Sacado de MotorConversacional para aligerarlo; usa la clase original a través de {@code m}.
 */
final class CloudMemoryDesk {
    private final MotorConversacional m;

    CloudMemoryDesk(MotorConversacional m) { this.m = m; }

    /**
     * La nube trabaja sola: despierta la sincronización (como mucho cada 10 min) y, si mientras tanto
     * trajo recuerdos, se lo cuenta a Bryan una vez.
     */
    String nubeContexto() {
        try {
            salve.data.sync.CloudAutoSync.kick(m.context, "conversación");
            int restored = salve.data.sync.CloudAutoSync.takeUnannounced(m.context);
            if (restored <= 0) return "";
            return " | NUBE: por tu cuenta, sin que nadie pulsara nada, has recuperado " + restored + " recuerdos de pCloud desde "
                    + "la última conversación. " + salve.data.sync.CloudSyncManager.memoryStatus(m.context)
                    + " Si viene al caso, menciónalo en una frase.";
        } catch (RuntimeException ignored) { return ""; }
    }
    /**
     * «Recupera tus recuerdos»: descarga ya, en un hilo propio (no bloquea la conversación) y
     * cuenta el progreso en el chat. Si no hay red, lo dice en lugar de prometer que «continuará».
     */
    String recuperarNubeAhora() {
        if (!m.hayInternet()) {
            salve.data.sync.CloudSyncManager.requestRestore(m.context);
            return "Ahora mismo el teléfono no tiene una conexión a internet que funcione, así que no puedo llegar a pCloud. "
                    + "Lo intentaré en cuanto vuelva la red.";
        }
        if (!m.cloudRestoreRunning.compareAndSet(false, true))
            return "Ya estoy recuperando mis recuerdos de pCloud. " + salve.data.sync.CloudSyncManager.memoryStatus(m.context);
        try {
            m.cloudExecutor.execute(() -> {
                String summary;
                try {
                    summary = salve.data.sync.CloudSyncManager.restoreNow(m.context, () -> m.closed,
                            progress -> m.deliverResponse(progress, AvatarMotionProtocol.parse(""), false, true, false));
                    m.mind().indexNewMemoriesAsync();
                } catch (RuntimeException failure) {
                    summary = "No pude recuperar pCloud: " + failure.getClass().getSimpleName() + ". Mis recuerdos de este móvil siguen intactos.";
                } finally { m.cloudRestoreRunning.set(false); }
                String first = primerRecuerdoLegible();
                m.hablar(summary + (first.isEmpty() ? "" : " Mi recuerdo más antiguo ahora es del " + first + "."));
            });
        } catch (java.util.concurrent.RejectedExecutionException closedEngine) {
            m.cloudRestoreRunning.set(false);
            return "No pude empezar la recuperación porque la conversación se está cerrando.";
        }
        return "Me conecto a pCloud y empiezo a traer mis recuerdos, de los más antiguos a los más recientes. Te voy contando.";
    }

    String primerRecuerdoLegible() {
        try {
            salve.data.db.RecuerdoEntity first = salve.data.db.MemoriaDatabase.getInstance(m.context).recuerdoDao().primerRecuerdoCompartido();
            return first == null || first.timestamp <= 0 ? "" : new java.text.SimpleDateFormat("d/M/yyyy", new Locale("es", "ES"))
                    .format(new java.util.Date(first.timestamp));
        } catch (RuntimeException unavailable) { return ""; }
    }
    /** null si la nube está conectada y recuperada; si no, explica qué memoria hay realmente. */
    String cloudMemoryAnswer() {
        String since = "";
        try {
            salve.data.db.RecuerdoEntity first = salve.data.db.MemoriaDatabase.getInstance(m.context).recuerdoDao().primerRecuerdo();
            if (first != null) since = " desde el " + new java.text.SimpleDateFormat("d/M/yyyy HH:mm", new Locale("es", "ES"))
                    .format(new java.util.Date(first.timestamp));
        } catch (RuntimeException ignored) { }
        if (!salve.data.sync.CloudSyncManager.isPCloudConfigured(m.context))
            return "En esta instalación pCloud no está conectada, así que no puedo leer los recuerdos de la nube: solo tengo los guardados aquí"
                    + since + ". Conéctala en IA y cámara → Nube pCloud y di «recupera tus recuerdos».";
        if (!salve.data.sync.CloudSyncManager.isEnabled(m.context))
            return "pCloud está conectada pero la sincronización está en pausa; solo consulto lo guardado aquí" + since
                    + ". Reactívala en IA y cámara → Nube pCloud y di «recupera tus recuerdos».";
        if (!salve.data.sync.CloudSyncManager.memoryRestoreComplete(m.context)) {
            salve.data.sync.CloudAutoSync.kick(m.context, "pregunta por la nube");
            return "Todavía no he terminado de recuperar tus recuerdos de pCloud, así que mi recuerdo más antiguo aquí puede no ser el real. "
                    + "Ya los estoy trayendo yo sola. " + salve.data.sync.CloudSyncManager.memoryStatus(m.context);
        }
        return null;
    }
}
