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
    private static final Pattern ASKED = Pattern.compile(
            "\\b(?:redacta(?:me|lo)?|escribe(?:me|lo)?|haz(?:me|lo)?|crea(?:me|lo)?|genera(?:me|lo)?|guarda(?:me|lo)?|prepara(?:me|lo)?|elabora(?:me|lo)?|exporta(?:me|lo)?|convierte(?:me|lo)?|"
            + "quiero que (?:redactes|escribas|hagas|crees|generes|guardes|prepares|elabores|exportes|conviertas)|"
            + "(?:puedes|podrias) (?:redactar|escribir|hacer|crear|generar|guardar|preparar|elaborar|exportar|convertir))"
            + "\\s+(?:\\w+\\s+){0,4}(?:informe|reporte|pdf)\\b");
    private static final Pattern NEGATIVE = Pattern.compile("\\b(?:no|nunca|jamas|tampoco|sin|evita|evitar|ni)\\b");

    public static boolean requested(String input) {
        if (input == null || input.trim().isEmpty()) return false;
        String raw = input.trim();
        if (raw.startsWith("\"") || raw.startsWith("«") || raw.startsWith("“")
                || raw.startsWith("‘") || raw.startsWith("'") || raw.startsWith("`")
                || raw.indexOf('?') >= 0 || raw.indexOf('¿') >= 0
                || input.codePoints().anyMatch(c -> Character.isISOControl(c)
                    || Character.getType(c) == Character.FORMAT)) return false;
        String normalized = normalize(input);
        if (normalized.matches("(?s).*\\b(?:sin pdf|no (?:lo )?guard\\w*|no (?:lo )?export\\w*|no (?:lo )?gener\\w*|no (?:lo )?hag\\w*)\\b.*"))
            return false;
        for (String part : normalized.split("[.!?;\\n]+")) {
            java.util.regex.Matcher m = ASKED.matcher(part);
            while (m.find()) {
                String prefix = part.substring(0, m.start());
                if (NEGATIVE.matcher(prefix).find() || !prefix.replaceAll("[,¿¡]", " ").trim()
                        .matches("(?:(?:salve|por favor|finalmente|despues|luego|ahora|tambien|y|entonces)\\s*)*")) continue;
                return true;
            }
        }
        return false;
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
        if (t.length() > MAX_TITLE) t = t.substring(0, MAX_TITLE);
        if (c.length() > MAX_BODY) c = c.substring(0, MAX_BODY) + "…";
        return "INFORME DE SALVE\n" + t
                + "\n\nEstado: propuestas sin implementar ni verificar. Fuente: texto de análisis no comprobado; no acredita inspecciones, fuentes ni acciones."
                + "\n\n" + c;
    }

    /** La evidencia de un índice no equivale a haber leído el código fuente. */
    public static String composeIndexEvidence(String text) {
        String evidence = text == null ? "" : text.trim();
        if (evidence.isEmpty()) throw new IllegalArgumentException("Falta evidencia del índice");
        return compose("Consulta del índice de código (hipótesis)",
                "EVIDENCIA DEL CONTROLADOR — índice, no lectura línea a línea:\n" + evidence);
    }

    static String normalize(String s) {
        return FastText.fold(s);
    }
}
