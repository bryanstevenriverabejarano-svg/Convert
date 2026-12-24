package salve.core.cognition;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * A narrow capability gate for model-authored drafts. This class does NOT write
 * the message: the LLM chooses content and wording from the user's actual goal.
 * It only checks that the user requested contact and named the addressee.
 * Final recipient matching and sending remain outside the model's authority.
 */
public final class WhatsAppDraftIntent {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[^a-z0-9+]+");

    private static final Pattern MESSAGE_ACTION = Pattern.compile(
            "\\b(?:dile|diles|digale|digas|cuentale|comunicale|avisa[a-z]*|"
            + "escrib[a-z]*|redact[a-z]*|prepar[a-z]*|mand[a-z]*|envi[a-z]*|"
            + "responde[a-z]*|ponle|comenta[a-z]*|explica[a-z]*|contacta[a-z]*)\\b");
    private static final Pattern TO_SOMEONE = Pattern.compile(
            "\\b(?:a|al|para|con)\\s+(?:(?:mi|mis|la|el|un|una)\\s+)?[a-z0-9+]{2,}");
    // Without an explicit app name, require a strongly directed communication
    // request. Merely saying "redacta un informe" is NOT a message to someone.
    private static final Pattern DIRECTED_MESSAGE = Pattern.compile(
            "\\b(?:dile|diles|digale|cuentale|comunicale|avisale|escribele|"
            + "redactale|mandale|enviale|respondele|explicale|comentale|contacta)\\b"
            + "|\\b(?:escribe|redacta|prepara|manda|envia|redactar|mandar|enviar|preparar)"
            + "\\s+(?:un\\s+)?(?:mensaje|texto|excusa)\\b"
            + "|\\bdale\\s+una\\s+excusa\\b");
    private WhatsAppDraftIntent() { }

    /** Offers a draft tool; the LLM still decides if it actually needs to use it. */
    public static boolean offered(String userInput) {
        if(!IntentSafety.effect(userInput,700))return false;
        String s = normalize(userInput);
        if(s.matches(".*\\b(?:no|nunca|jamas) (?:me |le |les )?(?:dile|digas|manda|mandes|envia|envies|escribe|escribas|redacta|redactes|avisa|avises)\\b.*"))return false;
        boolean channel = contains(s, "whatsapp") || contains(s, "whats app")
                || contains(s, "watsapp") || contains(s, "wasap") || contains(s, "guasap");
        boolean communication = MESSAGE_ACTION.matcher(s).find();
        // "Dile a mi madre..." can implicitly use WhatsApp, but instructions
        // to redact an unrelated PDF/report must remain in their own tool route.
        return (channel && communication)
                || (DIRECTED_MESSAGE.matcher(s).find() && TO_SOMEONE.matcher(s).find());
    }

    /**
     * Do not demand a word-for-word message: doing so would defeat language
     * understanding and prevent Salve from drafting an appropriate explanation.
     * Require only an addressee grounded in the current user's request.
     */
    public static void validate(String userInput, String contact, String message) {
        if (!offered(userInput))
            throw new IllegalArgumentException("No hay solicitud explícita de comunicación.");
        if (!IntentSafety.clean(contact,60) || contact.trim().length() < 2 || contact.trim().length() > 60
                || message == null || message.trim().isEmpty() || message.length() > 4000)
            throw new IllegalArgumentException("Destinatario o borrador ausente.");
        if (contact.indexOf('\n') >= 0 || contact.indexOf('\r') >= 0)
            throw new IllegalArgumentException("Destinatario inválido.");
        String input = normalize(userInput), name = normalize(contact);
        String envelope=input.split("\\b(?:diciendo|que|porque|con el mensaje)\\b",2)[0];
        if (envelope.matches(".*\\b(?:y|o) (?:a|al|para|con)\\b.*") || name.isEmpty() || !contains(envelope,name) || !envelope.matches(".*\\b(?:a|al|para|con) (?:(?:mi|mis|el|la) )?"+Pattern.quote(name)+"(?:\\s.*)?$"))
            throw new IllegalArgumentException("El destinatario debe aparecer en la petición del usuario.");
        // The LLM may compose/rephrase the message. WhatsApp only receives a
        // draft, never an instruction to send; human review owns the final text.
    }

    private static boolean contains(String source, String phrase) {
        return (" " + source + " ").contains(" " + phrase + " ");
    }

    private static String normalize(String value) {
        return FastText.foldWords(value, REGEX_1);
    }
}
