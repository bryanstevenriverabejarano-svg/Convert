package salve.core.salvente;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Un turno de conversación con un Salvente: recuerda (solo de su espacio), piensa con el modelo,
 * corrige una deriva de identidad con un reintento y guarda el intercambio en su memoria.
 *
 * Sin modelo no hay respuesta: no se inventa una frase de plantilla que parezca pensamiento.
 */
public final class SalventeConversation {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("(?i)\\bsalve\\b");

    public interface Memories {
        List<SalventeMind.Memory> recent(int max);
        void remember(String text);
        default void rememberIfCurrent(String text,java.util.function.BooleanSupplier current){
            if(!current.getAsBoolean())throw new IllegalStateException("Turno cancelado.");remember(text);
        }
        default boolean active(){return true;}
    }

    public static final class Reply {
        public final String text; public final int recalled; public final boolean corrected;
        Reply(String text, int recalled, boolean corrected) { this.text = text; this.recalled = recalled; this.corrected = corrected; }
    }

    /** Cuántos recuerdos se examinan para elegir los relevantes. */
    public static final int POOL = 200;

    private final SalventeProfile profile;
    private final Memories memories;
    private final SalventeGenesisEngine.Generator model;
    private final String speaker;
    private final List<SalventeMind.Turn> turns = new ArrayList<>();
    private final java.util.concurrent.atomic.AtomicBoolean closed=new java.util.concurrent.atomic.AtomicBoolean();
    public void close(){closed.set(true);}
    private boolean current(){return !closed.get()&&!Thread.currentThread().isInterrupted()&&memories.active();}
    private void requireCurrent(){if(!current())throw new IllegalStateException("Turno cancelado o Salvente en pausa.");}

    public SalventeConversation(SalventeProfile profile, Memories memories, SalventeGenesisEngine.Generator model, String speaker) {
        this.profile = profile; this.memories = memories; this.model = model;
        this.speaker = speaker == null || speaker.trim().isEmpty() ? "Bryan" : speaker.trim();
    }

    public synchronized List<SalventeMind.Turn> turns() { return Collections.unmodifiableList(new ArrayList<>(turns)); }

    public synchronized Reply say(String message) throws Exception {
        requireCurrent();
        if (profile.state == SalventeProfile.State.PAUSADO) throw new IllegalStateException(profile.name + " está en pausa.");
        String said = message == null ? "" : message.trim();
        if (said.isEmpty()||said.length()>2000) throw new IllegalArgumentException("Escribe un mensaje de 1 a 2000 caracteres.");
        List<SalventeMind.Turn> history;
        synchronized (this) { history = new ArrayList<>(turns); }
        List<SalventeMind.Memory> recalled = SalventeMind.recall(memories.recent(POOL), said);
        requireCurrent();

        String reply = SalventeMind.clean(model.generate(SalventeMind.prompt(profile, recalled, history, speaker, said, false)), profile, speaker);
        requireCurrent();
        boolean corrected = false;
        if (SalventeMind.identityDrift(reply) || reply.isEmpty()) {
            corrected = true;   // una sola corrección: se recuerda explícitamente quién es
            requireCurrent();
            reply = SalventeMind.clean(model.generate(SalventeMind.prompt(profile, recalled, history, speaker, said, true)), profile, speaker);
            if (SalventeMind.identityDrift(reply)) reply = REGEX_1.matcher(reply).replaceAll(profile.name);
        }
        if (reply.isEmpty()) throw new IllegalStateException("El modelo no respondió nada útil.");
        requireCurrent();
        memories.rememberIfCurrent(SalventeMind.memoryOf(speaker,said,reply),this::current);
        requireCurrent();
        synchronized (this) {
            turns.add(new SalventeMind.Turn(false, said));
            turns.add(new SalventeMind.Turn(true, reply));
            while (turns.size() > 2 * SalventeMind.MAX_TURNS) turns.remove(0);
        }

        return new Reply(reply, recalled.size(), corrected);
    }
}
