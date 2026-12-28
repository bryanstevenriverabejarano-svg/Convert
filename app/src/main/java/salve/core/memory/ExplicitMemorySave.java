package salve.core.memory;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.identity.SessionIdentity;

/** A deliberately requested note is neither a verified fact nor a whole conversation. */
public final class ExplicitMemorySave {
    public static final String NOTE_TAG = "nota_guardada_explicita";
    public static final String WRITER_TAG = "orden_guardado_propietario_verificado";
    public static final int MAX_CHARS = 8000;
    private static final String PREFIX = "(?:(?:salve|oye|por favor)\\s*[,;:]?\\s+)*";
    private static final String COMMAND = "(?:guarda|almacena|graba|anota|registra|guardar|anotar|registrar)";
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    // The colon is a delimiter: a quoted sentence inside its payload is data, never an action.
    private static final Pattern LITERAL = Pattern.compile("^" + PREFIX + COMMAND + "\\s*:\\s*([\\s\\S]*)$", FLAGS);
    private static final Pattern IMPERATIVE = Pattern.compile("^" + PREFIX
            + "(?:guarda|almacena|graba|anota|registra)\\s+(\\S[\\s\\S]*)$", FLAGS);
    private static final Pattern LEARNED = Pattern.compile("^aprend[ií] que\\s+(\\S[\\s\\S]*)$", FLAGS);
    private static final Pattern REFERENCE = Pattern.compile(
            "^(?:en (?:tus|mis) recuerdos )?(?:(?:toda|todo) )?(?:(?:esta|esa|nuestra|la|el) )?"
            + "(?:conversaci[oó]n|charla|historia|di[aá]logo|chat|lo que (?:hemos )?hablado|lo que hablamos|lo anterior|esto|eso)"
            + "(?:\\s+(?:de hoy|entera|completa|completo|en tus recuerdos|por favor|para siempre))*[.!\\s]*$", FLAGS);

    private ExplicitMemorySave() { }

    /** Null means the exact delimiter was absent; empty means the explicit request needs a payload. */
    public static String literalPayload(String input) {
        return group(LITERAL, input);
    }
    /** Preserve original case, accents, punctuation and internal newlines. */
    public static String payload(String input) {
        String body = literalPayload(input);
        if (body != null) return body;
        body = group(IMPERATIVE, input);
        return body != null ? body : group(LEARNED, input);
    }
    private static String group(Pattern p, String input) {
        if (input == null) return null;
        Matcher m = p.matcher(input.trim());
        return m.matches() ? m.group(1).trim() : null;
    }

    public static boolean valid(String text) {
        return text != null && !text.trim().isEmpty() && text.length() <= MAX_CHARS;
    }
    /** Do not mistake a pointer to a missing/unbounded transcript for its content. */
    public static boolean referenceOnly(String text) {
        return text != null && REFERENCE.matcher(text.trim()).matches();
    }
    public static boolean authorized(SessionIdentity session, long dispatchStamp, boolean fictional, long now) {
        return session != null && dispatchStamp > 0
                && session.memoryAuthor(dispatchStamp, fictional, now) == SessionIdentity.MemoryAuthor.VERIFIED_OWNER;
    }
    public static List<String> tags(EpisodeOrigin origin) {
        if (origin == null || !origin.isCanonicalMemory()) throw new IllegalArgumentException("Origen de orden inválido");
        // No hecho_usuario/profile tag. An authorized writer of a note does not authenticate
        // all people, quotations, authors or events mentioned in that note.
        return origin.tags(Arrays.asList("importante", NOTE_TAG, WRITER_TAG));
    }

    public enum Receipt {
        LOCAL_WITH_OUTBOX, LOCAL_ONLY, NO_ACCESS, PENDING, FAILED, INVALID, REFERENCE_ONLY, PROTECTED_SCOPE;

        public boolean confirmed() { return this == LOCAL_WITH_OUTBOX || this == LOCAL_ONLY; }
        public String message() {
            switch (this) {
                case LOCAL_WITH_OUTBOX:
                    return "Guardé la nota en la memoria del móvil y quedó registrado su evento de sincronización. "
                            + "No he verificado su copia en pCloud. Guardé el texto que me diste, no el original completo de la conversación.";
                case LOCAL_ONLY:
                    return "Guardé la nota en la memoria del móvil. No confirmé un evento de sincronización para esta nota "
                            + "ni su copia en pCloud. Guardé el texto que me diste, no el original completo de la conversación.";
                case NO_ACCESS:
                    return "Necesito una sesión del propietario verificada y fuera del modo historia para guardar esa nota. No la he guardado.";
                case PENDING:
                    return "Solicité guardar esa nota, pero no pude confirmar el resultado a tiempo. No reintentaré el guardado automáticamente.";
                case PROTECTED_SCOPE:
                    return "Este texto corresponde a un área privada separada. No lo he guardado como nota general ni he confirmado una copia en pCloud.";
                case INVALID:
                    return "Para guardar una nota, escribe «Guarda:» seguido del texto que quieres conservar (hasta 8000 caracteres). No he guardado nada.";
                case REFERENCE_ONLY:
                    return "Esa orden apunta a una conversación, no contiene su texto. No puedo confirmar el original completo. "
                            + "Puedes conservar la nota o resumen concreto con «Guarda:» y su contenido. No he guardado nada.";
                default:
                    return "No pude confirmar el guardado de esa nota. No lo daré por hecho ni lo reintentaré automáticamente.";
            }
        }
    }

    /** Await this exact mutation, not a global queue barrier that can describe another write.
     * On timeout/interruption the accepted job might finish later: never submit it again.
     * The persistence callback is invoked at most once and must recheck the gate inside its transaction. */
    public static Receipt write(OrderedMemoryWrites queue, BooleanSupplier gate,
                                Callable<Receipt> persist, long timeoutMs) {
        if (!allowed(gate)) return Receipt.NO_ACCESS;
        try {
            Future<Receipt> result = queue.submit(() -> allowed(gate) ? persist.call() : Receipt.NO_ACCESS);
            Receipt receipt = result.get(timeoutMs, TimeUnit.MILLISECONDS);
            return receipt == null ? Receipt.FAILED : receipt;
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            return Receipt.PENDING;
        } catch (TimeoutException pending) {
            return Receipt.PENDING;
        } catch (ExecutionException | RuntimeException failed) {
            return Receipt.FAILED;
        }
    }

    private static boolean allowed(BooleanSupplier gate) {
        try { return gate != null && gate.getAsBoolean(); }
        catch (RuntimeException unavailable) { return false; }
    }
}
