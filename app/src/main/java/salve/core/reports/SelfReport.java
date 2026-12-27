package salve.core.reports;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * Herramienta de chat «report.save»: cuando Bryan le pide un informe en PDF, Salve guarda lo que ha
 * redactado en su biblioteca de informes (Registro de ejecución → Informes). Solo decide el texto; el
 * archivo lo escribe {@link AutonomousReportWriter#saveText}, la misma biblioteca que usan el sueño y
 * la curiosidad. Sin dependencias de Android para poder probarlo en la JVM.
 */
public final class SelfReport {
    public static final String TOOL = "report.save";
    static final int MAX_TITLE = 120, MAX_BODY = 12000;

    private SelfReport() { }

    /** Bryan pide expresamente un informe o un PDF (no basta con mencionar la palabra «informe» al pasar). */
    private static final String COMMAND = "(?:redacta|escribe|haz|crea|genera|guarda|prepara|elabora|exporta|convierte)(?:me|lo|la|melo|mela)?";
    private static final String INFINITIVE = "(?:redactar|escribir|hacer|crear|generar|guardar|preparar|elaborar|exportar|convertir)(?:me|lo|la|melo|mela)?";
    private static final String SUBJUNCTIVE = "(?:redactes|escribas|hagas|crees|generes|guardes|prepares|elabores|exportes|conviertas)";
    private static final String PREFIX = "(?:^|[.!;,:\\n¿])\\s*(?:(?:salve|por favor|finalmente|despues|entonces|ahora|tambien|y)[, ]+)*";
    private static final Pattern ASKED = Pattern.compile(PREFIX+"(?:"+COMMAND+"|(?:puedes|podrias|podras)\\s+"+INFINITIVE+"|(?:quiero|necesito|te pido|me gustaria)\\s+que\\s+"+SUBJUNCTIVE+")\\s+(?:\\w+\\s+){0,5}(?:informe|reporte|pdf)\\b");
    private static final Pattern HYPOTHETICAL = Pattern.compile("\\b(?:cuando|si|como)\\s+(?:(?:tu|salve)\\s+)?(?:"+SUBJUNCTIVE+"|"+INFINITIVE+")\\b");

    public static boolean requested(String input) {
        String normalized = normalize(input);
        if (normalized.matches("(?s).*\\bno\\s+(redact|escrib|hac|haz|crea|gener|guard|prepar|elabor|export|convert)\\w*\\b.*")) return false;
        if (normalized.matches("(?s).*\\b(word|docx|excel|xlsx|hoja de calculo)\\b.*")
                && !normalized.matches("(?s).*\\bpdf\\b.*")) return false;
        if(HYPOTHETICAL.matcher(normalized).find()) return false;
        return ASKED.matcher(normalized).find();
    }

    /** A verified turn must carry the same controller-owned proof that was current at dispatch.
     * A statement of identity, a presumed device owner or a later authentication is not proof. */
    public static boolean authorized(salve.core.identity.SessionIdentity identity, long dispatchStamp,
            boolean fictional, long now) {
        return identity != null && identity.memoryAuthor(dispatchStamp, fictional, now)
                == salve.core.identity.SessionIdentity.MemoryAuthor.VERIFIED_OWNER;
    }

    /** Existing protected attachments can be read only by a currently verified owner session. */
    public static boolean verifiedSession(salve.core.identity.SessionIdentity identity, long now) {
        return identity != null && identity.memoryVerificationStamp(now) > 0;
    }

    /** Explicit preflight only; never opens authentication or starts a document/model call. */
    public static String accessDenial(String input, boolean fictional, boolean authorized, boolean htmlRoute) {
        if (htmlRoute || fictional || authorized || !requested(input)) return null;
        return "Para crear y adjuntar un PDF en la biblioteca necesito una sesión del propietario verificada. "
                + "Si eres el propietario, di «verifícame», confirma con el sistema del teléfono y vuelve a pedir el PDF. "
                + "No he creado ni adjuntado ningún archivo.";
    }

    public static String description() {
        return "{titulo:string,contenido:string}: guardas TU informe en PDF en tu biblioteca de informes; "
                + "solo con lo que has comprobado en este turno, sin inventar";
    }

    /** El texto del PDF: deja claro que son propuestas sin aplicar y de dónde salen. */
    public static String compose(String title, String content) {
        String t = title == null ? "" : title.trim();
        String c = content == null ? "" : content.trim();
        if (c.isEmpty()) throw new IllegalArgumentException("El informe está vacío");
        if (t.isEmpty()) t = "Informe de Salve";
        if (t.length() > MAX_TITLE || c.length() > MAX_BODY) throw new IllegalArgumentException("Informe fuera de límites");
        return "INFORME DE SALVE\n" + t
                + "\n\nEstado: propuestas sin implementar ni verificar. Texto redactado por el modelo; este archivo no certifica que sus afirmaciones o referencias sean correctas."
                + "\n\n" + c;
    }

    static String normalize(String s) {
        return FastText.fold(s);
    }
}
