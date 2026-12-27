package salve.core.conversation;

import java.text.Normalizer;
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

    private LanguageGuard() { }

    /** true si el texto es claramente inglés (y no un español con alguna palabra inglesa). */
    public static boolean isMostlyEnglish(String text) {
        if (text == null) return false;
        int en = 0, es = 0;
        for (String word : REGEX_1.matcher(text.toLowerCase(Locale.ROOT)).replaceAll(" ").split("\\s+")) {
            if (word.isEmpty()) continue;
            if (EN.contains(word)) en++;
            if (ES.contains(word)) es++;
        }
        return en >= 4 && en > es * 2;
    }

    /** Un cambio de idioma para este turno. No confundirlo con comentar otro idioma. */
    public static boolean requestsEnglish(String input) {
        String q = FastText.foldWords(input, REGEX_2);
        if (q.matches(".*\\b(no|nunca|por que|en espanol|en castellano)\\b.*")) return false;
        return q.matches("(salve )?(en ingles|in english)( por favor| please)?")
                || q.matches(".*\\b(habla|hablame|hablarme|hablar|hablamos|respondeme|responde|responder|"
                + "contesta|contestame|escribe|escribeme|dimelo|dime una frase|saludame|speak|reply|answer)"
                + "( solo| ahora| conmigo| me| to me| sencilla| a partir de ahora)* (en ingles|in english)\\b.*");
    }

    /** El detector normal exige cuatro palabras funcionales. Admitir también saludos cortos. */
    public static boolean englishReply(String text) {
        if (isMostlyEnglish(text)) return true;
        String q = FastText.foldWords(text, REGEX_2);
        return q.matches("(hello|hi|hey|good (morning|evening|afternoon|night)|nice to meet you|"
                + "how are you|how s it going|of course|sure|yes|thank you|you re welcome)( [a-z]+){0,5}")
                && !q.matches(".*\\b(puedo|hablar|ingles|claro|espanol|hola|estoy|como|que|mi|para|en)\\b.*");
    }

    // This guard is only for re-answering a previous English message in Spanish, not for
    // translating arbitrary new text. A different/ambiguous explicit target goes to the model.
    private static final java.util.regex.Pattern FOLLOW_UP_PUNCTUATION = java.util.regex.Pattern.compile("[¿?¡!.,;:]");
    private static final String COURTESY = "(?:(?:salve|oye|u+m+|m+|eh+|por favor|puedes|podrias|quiero que) )*";
    private static final String SPANISH_TARGET = "(?:en|al|a) (?:espanol|castellano)";
    private static final String PRIOR_REPLY = "(?:lo que (?:me )?(?:dijiste|dijistes|escribiste|respondiste|acabas de decir)"
            + "(?: antes)?(?: en ingles)?|tu (?:ultima|anterior) respuesta(?: en ingles)?)";
    private static final String TRANSLATE_PRIOR = "(?:traducelo|traduce lo|traduceme|traducirlo)";
    private static final String SAY_AGAIN = "(?:dimelo|repitelo|di lo|repite lo|dime|repite|darmelo|decirmelo)";
    private static final java.util.regex.Pattern SPANISH_FOLLOW_UP = java.util.regex.Pattern.compile(
            COURTESY + "(?:"
                    + TRANSLATE_PRIOR + "(?: (?:del ingles|desde el ingles))?(?: " + SPANISH_TARGET + ")?"
                    + "|" + SAY_AGAIN + " " + SPANISH_TARGET
                    + "|" + SPANISH_TARGET
                    + "|(?:traduce|traduceme) " + PRIOR_REPLY + "(?: " + SPANISH_TARGET + ")?"
                    + "|" + PRIOR_REPLY + " (?:"
                    + TRANSLATE_PRIOR + "(?: " + SPANISH_TARGET + ")?|" + SAY_AGAIN + " " + SPANISH_TARGET + ")"
                    + "|no (?:me )?hables en ingles"
                    + "|por que (?:me )?(?:hablas|escribes|respondes) en ingles"
                    + ")(?: por favor)?");

    /** A conservative follow-up referring to the previous reply, with Spanish as its target. */
    public static boolean asksForSpanish(String input) {
        if (input == null || input.length() > 350) return false;
        // A quotation may be the source of a new translation. Never substitute old English text for it.
        if (input.indexOf('"') >= 0 || input.indexOf('«') >= 0 || input.indexOf('»') >= 0
                || input.indexOf('“') >= 0 || input.indexOf('”') >= 0
                || input.indexOf('‘') >= 0 || input.indexOf('’') >= 0 || input.indexOf('\'') >= 0)
            return false;
        // Unlike the language classifier, keep non-Latin letters, digits and symbols: they may
        // be the new source text, even when the user has not quoted it.
        String t = FastText.foldWords(input, FOLLOW_UP_PUNCTUATION);
        return SPANISH_FOLLOW_UP.matcher(t).matches();
    }
}
