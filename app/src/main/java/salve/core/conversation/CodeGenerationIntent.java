package salve.core.conversation;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/** Gate for the legacy code-writing workflow: a literal task, not a mention of software. */
public final class CodeGenerationIntent {
    private static final String FRAME = "(?:(?:puedes|podrias)\\s+|quiero que\\s+)?";
    private static final String PROGRAM = "(?:programa(?:me)?|programar|programes)";
    private static final String WRITE = "(?:escribe(?:me)?|escribir|escribas|genera(?:me)?|generar|generes|"
            + "crea(?:me)?|crear|crees|implementa(?:me)?|implementar|implementes|haz(?:me)?|hacer|hagas)";
    private static final String ARTIFACT = "(?:(?:un|una|el|la)\\s+)?(?:fragmento de codigo|script|"
            + "algoritmo|aplicacion|app|modulo|software)";
    private static final String PROGRAM_OBJECT = "(?:(?:un|una|el|la|este|esta)\\s+)"
            + "(?:programa|aplicacion|app|script|funcion|clase|algoritmo|juego|calculadora|bot|herramienta|modulo|interfaz|contador|codigo)";
    private static final String LANGUAGE = "(?:java|python|kotlin|javascript|typescript|c\\+\\+|c#|rust|go|ruby|php|swift|sql)";
    private static final String OBJECT_DETAIL = "(?:\\s+\\S.*|\\s*[:]\\s*\\S.*)";
    private static final Pattern DIRECT = Pattern.compile("^" + FRAME + "(?:"
            + PROGRAM + "\\s+(?:" + PROGRAM_OBJECT + "(?:" + OBJECT_DETAIL + ")?"
            + "|(?:esto|lo siguiente)\\s*:\\s*\\S.*"
            + "|en\\s+\\S+\\s+" + PROGRAM_OBJECT + "(?:" + OBJECT_DETAIL + ")?)"
            + "|" + WRITE + "\\s+" + ARTIFACT + OBJECT_DETAIL
            + "|" + WRITE + "\\s+(?:(?:un|el)\\s+)?(?:codigo|programa)\\s+(?:que\\s+\\S.*|(?:en\\s+)?" + LANGUAGE + OBJECT_DETAIL + ")"
            + "|" + WRITE + "\\s+(?:(?:un|el)\\s+)?codigo\\s+para\\s+\\S.*"
            + ")$");
    private static final Pattern LEARN = Pattern.compile("^aprende a programar(?:\\s+en\\s+[a-z0-9+#.-]+)?$");
    private static final Pattern POLITE = Pattern.compile("^(?:salve\\s*[, :]\\s*|por favor\\s*[, :]\\s*)");

    private CodeGenerationIntent() { }

    public static boolean requestsCode(String input) {
        if (input == null || input.trim().isEmpty()) return false;
        String cleaned = FastText.collapseSpaces(FastText.stripMarks(
                Normalizer.normalize(input.toLowerCase(Locale.ROOT), Normalizer.Form.NFD))).trim();
        cleaned = cleaned.replaceFirst("^[¿¡]+", "").replaceFirst("[.!?]+$", "").trim();
        for (int i = 0; i < 2; i++) cleaned = POLITE.matcher(cleaned).replaceFirst("").trim();
        cleaned = cleaned.replaceFirst("^[¿¡]+", "").trim();
        return DIRECT.matcher(cleaned).matches() || LEARN.matcher(cleaned).matches();
    }
}
