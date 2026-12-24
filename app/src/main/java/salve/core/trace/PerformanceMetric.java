package salve.core.trace;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses bounded technical metric formats without retaining arbitrary content. */
final class PerformanceMetric {
    private PerformanceMetric() { }
    private static final Pattern SPEED = Pattern.compile(
            "^primera palabra en [0-9]+[.,][0-9]+ s(?: · [0-9]+[.,][0-9]+ palabras/s)? · [0-9]+ palabras(?: · [0-9]+ tokens en total)?");
    private static final Pattern INFERENCE = Pattern.compile(
            "^Inferencia [0-9]+ \\((?:primera|reparación de formato|tras [0-9]+ recibo\\(s\\))\\): [0-9]+[.,][0-9]+ s"
                    + "(?: · (?:NPU Hexagon|gráfica|procesador): leyó [0-9]+ tokens \\(\\+[0-9]+ ya en caché\\) en [0-9]+[.,][0-9]+ s; escribió [0-9]+ en [0-9]+[.,][0-9]+ s)?");
    private static final Pattern TURN = Pattern.compile(
            "[0-9]+ inferencia\\(s\\): modelo [0-9]+[.,][0-9]+ s, herramientas y resto [0-9]+[.,][0-9]+ s, total [0-9]+[.,][0-9]+ s");
    static String metricText(String kind, String text) {
        if (text == null || text.length() > 512) return null;
        Pattern format;
        if ("VELOCIDAD".equals(kind)) format = SPEED;
        else if ("RENDIMIENTO DEL MODELO".equals(kind)) format = INFERENCE;
        else if ("TIEMPO DEL TURNO".equals(kind)) return TURN.matcher(text).matches() ? text : null;
        else return null;
        Matcher m = format.matcher(text);
        return m.find() ? m.group() : null;
    }
}
