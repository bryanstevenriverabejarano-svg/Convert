package salve.core.conversation;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/** Gate for the author/reviewer draft desk, not an execution or permission grant. */
public final class CodeDraftRequest {
    // A noun ("un programa"), a hypothetical or a quoted command is not a request.
    // Keep the command anchored to the user's first clause instead of matching a substring.
    private static final String INTRO = "^(?:¿\\s*)?(?:salve[\\s,:!]+)?(?:por favor[\\s,:!]+)?(?:¿\\s*)?";
    private static final String PROGRAM_VERB = "(?:programa|programame"
            + "|(?:puedes|podrias)\\s+programar|(?:quiero|necesito)\\s+que\\s+programes)";
    private static final String DRAFT_VERB =
            "(?:escribe|escribeme|genera|crea|creame|haz|hazme|prepara"
            + "|(?:puedes|podrias)\\s+(?:escribir|generar|crear|hacer|preparar)"
            + "|(?:quiero|necesito)\\s+que\\s+(?:escribas|generes|crees|hagas|prepares))";
    private static final String LANGUAGE = "en\\s+(?:java|kotlin|python|javascript|typescript|rust|swift|sql|cpp|csharp|c\\+\\+|c#)";
    private static final String CODE_OBJECT =
            "(?:(?:(?:un|el|este|ese)\\s+)?(?:codigo|fragmento de codigo)"
            + "|(?:un|el|este|ese)\\s+(?:programa|script|algoritmo|modulo|contador|ejemplo de codigo)"
            + "|(?:una|la|esta|esa)\\s+(?:aplicacion|calculadora|herramienta de codigo)"
            + "|" + LANGUAGE + ")";
    // Function, class and method also have non-programming meanings. Accept
    // them with an explicit programming verb or a named programming language.
    private static final String AMBIGUOUS = "(?:(?:una|la|esta|esa)\\s+(?:funcion|clase)|(?:un|el|este|ese)\\s+metodo)";
    private static final String BOUNDARY = "(?:\\b|(?<=\\+)|(?<=#))";
    private static final Pattern EXPLICIT = Pattern.compile(INTRO + "(?:" + PROGRAM_VERB + "\\s+(?:" + CODE_OBJECT + "|" + AMBIGUOUS + ")"
            + "|" + DRAFT_VERB + "\\s+" + CODE_OBJECT
            + "|" + DRAFT_VERB + "\\s+" + AMBIGUOUS + "\\b.*\\b" + LANGUAGE + ")" + BOUNDARY + ".*", Pattern.DOTALL);
    private static final Pattern OTHER_MEANING = Pattern.compile(
            "\\bprograma\\s+de\\s+(?:television|radio|entrenamiento|ejercicios|actividades|viaje)\\b"
            + "|\\bsi\\s+(?:quisieras|pudieras|tuvieras|fueras|te pidiera)\\b");
    private static final Pattern NEGATED = Pattern.compile(
            "\\b(?:no|nunca|jamas)\\s+(?:(?:me|nos|lo|la|los|las|nada)\\s+){0,2}"
            + "(?:ejecutes|ejecutar|ejecuta|generes|generar|genera|programes|programar|programa"
            + "|escribas|escribir|escribe|crees|crear|crea|prepares|preparar|prepara|guardes|guardar|guarda|hagas|hacer|haz)\\b"
            + "|\\b(?:sin (?:ejecutar|herramientas|internet|red)|no (?:uses|utilices|busques) (?:herramientas|internet|red))\\b");
    private static final Pattern ONLY_TALK = Pattern.compile(
            "\\b(?:solo|solamente|simplemente)\\s+(?:conversemos|hablemos|conversa|habla|explica|explicame|dime"
            + "|pregunto|quiero (?:hablar|conversar|saber|entender))\\b");

    private CodeDraftRequest() { }

    public static boolean offered(String input) {
        if (input == null || input.trim().isEmpty() || input.length() > 6000) return false;
        String t = FastText.stripMarks(Normalizer.normalize(input.trim(), Normalizer.Form.NFD))
                .toLowerCase(Locale.ROOT);
        // A user may still ask for a textual explanation or code sample in the
        // normal conversation. Do not start the separate drafting/review workflow
        // when they have merely asked to talk or explicitly prohibited actions.
        return EXPLICIT.matcher(t).matches() && !NEGATED.matcher(t).find() && !ONLY_TALK.matcher(t).find()
                && !OTHER_MEANING.matcher(t).find();
    }
}
