package salve.core.conversation;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import salve.core.text.FastText;

/**
 * Idioma de la respuesta. Un modelo pequeño multilingüe puede «cambiar de carril» al inglés
 * (15/10/2026: «Estoy con mucho sueño. ¿Y tú?» → «Oh, I'm feeling quite relaxed…»). Se detecta
 * por palabras funcionales, que no dependen del tema, y la respuesta se rehace en español.
 */
public final class LanguageGuard {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[^\\p{L}' ]+");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("[^a-z ]");

    private static final Set<String> EN = new HashSet<>(Arrays.asList(
            "the", "and", "is", "are", "you", "your", "i", "i'm", "im", "it", "it's", "to", "of", "that", "this",
            "with", "for", "just", "be", "feeling", "doesn't", "can", "what", "how", "do", "does", "my", "me", "so",
            "or", "about", "have", "here", "there", "would", "like", "sounds", "really", "quite", "a", "an"));
    private static final Set<String> ES = new HashSet<>(Arrays.asList(
            "el", "la", "los", "las", "y", "es", "son", "tu", "tú", "yo", "que", "de", "en", "con", "para", "por",
            "un", "una", "me", "mi", "te", "lo", "se", "no", "si", "sí", "como", "pero", "muy", "más", "estoy",
            "eres", "estás", "hay", "algo", "qué", "cómo", "del", "al", "ya", "hoy"));

    private static final java.util.regex.Pattern LITERAL = java.util.regex.Pattern.compile(
            "(?s)```.*?(?:```|$)|~~~.*?(?:~~~|$)|`[^`\\n]*`|\"[^\"\\n]*\"|«[^»]*»|“[^”]*”");

    private LanguageGuard() { }

    /** El idioma del código y de los ejemplos literales no es el idioma de la narración. */
    private static String prose(String text) {
        return LITERAL.matcher(text == null ? "" : text).replaceAll(" ");
    }

    /** true si el texto es claramente inglés (y no un español con alguna palabra inglesa). */
    public static boolean isMostlyEnglish(String text) {
        if (text == null) return false;
        int en = 0, es = 0;
        for (String word : REGEX_1.matcher(prose(text).toLowerCase(Locale.ROOT)).replaceAll(" ").split("\\s+")) {
            if (word.isEmpty()) continue;
            if (EN.contains(word)) en++;
            if (ES.contains(word)) es++;
        }
        return en >= 4 && en > es * 2;
    }

    /** Un cambio de idioma para este turno. No confundirlo con comentar otro idioma. */
    public static boolean requestsEnglish(String input) {
        String q = FastText.foldWords(prose(input), REGEX_2);
        if (asksForSpanish(input) || q.matches(".*\\b(no|nunca|por que)\\b.*")) return false;
        return q.matches("(salve )?(en ingles|in english)( por favor| please)?")
                || q.matches(".*\\b(habla|hablame|hablarme|hablar|hablamos|respondeme|responde|responder|"
                + "contesta|contestame|escribe|escribeme|dimelo|dime una frase|saludame|speak|reply|answer)"
                + "( solo| ahora| conmigo| me| to me| sencilla| a partir de ahora)* (en ingles|in english)\\b.*")
                || q.matches("^(?:salve )?(?:como se dice|traduce|traduceme|traduce lo|traducelo)\\b.*\\b(en ingles|al ingles|into english)\\b.*");
    }

    /** La petición explícita de español prevalece sobre una conversación que está en inglés. */
    public static boolean englishWanted(String input) {
        return !asksForSpanish(input) && (requestsEnglish(input) || isMostlyEnglish(input));
    }

    /** El detector normal exige cuatro palabras funcionales. Admitir también saludos cortos. */
    public static boolean englishReply(String text) {
        if (isMostlyEnglish(text)) return true;
        String q = FastText.foldWords(prose(text), REGEX_2);
        return q.matches("(hello|hi|hey|good (morning|evening|afternoon|night)|nice to meet you|"
                + "how are you|how s it going|of course|sure|yes|thank you|you re welcome)( [a-z]+){0,5}")
                && !q.matches(".*\\b(puedo|hablar|ingles|claro|espanol|hola|estoy|como|que|mi|para|en)\\b.*");
    }

    /** «Dímelo en español», «repítelo en español», «tradúcelo», «lo que dijiste en inglés…». */
    public static boolean asksForSpanish(String input) {
        String t = FastText.foldWords(prose(input), REGEX_2);
        return t.matches(".*\\b(en espanol|en castellano|no (?:quiero que )?(?:hables|respondas|escribas|contestes) en ingles|"
                + "por que (me )?(hablas|escribes|respondes) en ingles|dijiste (antes )?en ingles|in spanish|(?:do not|don t|never) (?:speak|reply|answer|write) in english)\\b.*")
                || (t.matches(".*\\b(traducelo|traduce lo|traduceme)\\b.*")
                && !t.matches(".*\\b(al ingles|en ingles|into english)\\b.*"));
    }
}
