package salve.core.conversation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Revisor único del borrador antes de enviarlo. Antes había tres reintentos encadenados (idioma,
 * repetición y autocrítica) y cada uno podía pedir otra inferencia: hasta cuatro llamadas al modelo
 * en un turno. Ahora se revisa todo a la vez y, si hace falta, se reescribe UNA sola vez con todas
 * las correcciones juntas; se queda la versión con menos fallos.
 */
public final class ReplyReviewer {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).

    private ReplyReviewer() { }

    /** Lo que encontró en un borrador. */
    public static final class Review {
        public final boolean english, repeats;
        public final List<ResponseCritic.Problem> critic;
        /** Fallo con sus recuerdos («no puedo acceder a mis recuerdos», «sí, lo recuerdo» sin nada); null si no hay. */
        public final String memory;
        public final boolean empty;

        Review(boolean english, boolean repeats, List<ResponseCritic.Problem> critic) { this(english, repeats, critic, null); }
        Review(boolean english, boolean repeats, List<ResponseCritic.Problem> critic, String memory) {
            this(english, repeats, critic, memory, false);
        }
        Review(boolean english, boolean repeats, List<ResponseCritic.Problem> critic, String memory, boolean empty) {
            this.english = english; this.repeats = repeats; this.empty = empty;
            this.critic = Collections.unmodifiableList(new ArrayList<>(critic));
            this.memory = memory;
        }

        public int issues() { return (empty ? 1 : 0) + (english ? 1 : 0) + (repeats ? 1 : 0) + critic.size() + (memory == null ? 0 : 1); }
        public boolean needsRewrite() { return issues() > 0; }

        /** Una sola instrucción de reescritura con todo lo que falló. */
        public String instruction() {
            StringBuilder b = new StringBuilder(" | REVISION (leíste tu borrador antes de enviarlo y no servía): ");
            if (empty) b.append("el borrador está vacío: responde con contenido. ");
            if (english) b.append("salió en inglés: responde SOLO en español, con naturalidad. ");
            if (repeats) b.append("repetías frases de respuestas anteriores: responde con palabras nuevas y concretas al mensaje actual. ");
            for (ResponseCritic.Problem p : critic) b.append(p.fix).append(". ");
            if (memory != null) b.append(memory).append(". ");
            return b.append("Reescribe la respuesta corrigiéndolo todo a la vez.").toString();
        }

        /** Qué corrigió, para su registro de acciones y sus lecciones (vacío si solo era idioma o repetición). */
        public String criticSummary() {
            StringBuilder what = new StringBuilder();
            for (ResponseCritic.Problem p : critic) what.append(what.length() == 0 ? "" : "; ").append(p.fix);
            if (memory != null) what.append(what.length() == 0 ? "" : "; ").append(memory);
            return what.toString();
        }
    }

    /**
     * Revisa el borrador.
     * @param input mensaje de Bryan (decide si el inglés estaba pedido)
     * @param recent respuestas recientes de Salve (para detectar que repite)
     * @param reading lo que entendió del hilo (para la autocrítica); null si no hay
     * @param critique false en escenas de historia, donde el estilo narrativo es lo pedido
     */
    public static Review review(String draft, String input, List<String> recent, DialogueFocus.Reading reading, boolean critique) {
        return review(draft, input, recent, reading, critique, null);
    }

    /** @param memoryProblem de {@link MemoryRecall#problem}; null si no hay */
    public static Review review(String draft, String input, List<String> recent, DialogueFocus.Reading reading, boolean critique,
                                String memoryProblem) {
        if (draft == null || draft.trim().isEmpty()) return new Review(false, false, new ArrayList<>(), memoryProblem, true);
        boolean english = LanguageGuard.englishReply(draft) && !englishWanted(input);
        boolean repeats = !ReplyStyle.explicitRepeat(input) && (ReplyStyle.repeats(draft, recent) || ReplyStyle.mostlyEchoes(draft, recent));
        List<ResponseCritic.Problem> critic = new ArrayList<>();
        if (critique) {
            critic.addAll(ResponseCritic.check(draft, reading));
            critic.remove(ResponseCritic.Problem.THIRD_PERSON); // se arregla sin reescribir (firstPerson)
        }
        return new Review(english, repeats, critic, memoryProblem);
    }

    /** Con la reescritura en la mano: ¿mejora? Solo se cambia si tiene menos fallos que el borrador. */
    public static boolean better(Review rewritten, Review draft) {
        return notWorse(rewritten, draft) && rewritten.issues() < draft.issues();
    }

    /** A repaired plan may be accepted at same issue count only if no new class of problem appears. */
    public static boolean notWorse(Review rewritten, Review draft) {
        return rewritten != null && draft != null && !rewritten.empty
                && (!rewritten.english || draft.english)
                && (!rewritten.repeats || draft.repeats)
                && (rewritten.memory == null || draft.memory != null)
                && draft.critic.containsAll(rewritten.critic);
    }

    static boolean englishWanted(String input) {
        return LanguageGuard.englishWanted(input);
    }
}
