package salve.core.web;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import salve.core.text.FastText;

/**
 * Las páginas que Salve leyó para responder, al final de su mensaje en el chat: así Bryan puede
 * abrirlas, contrastarlas y discutirlas con ella. Va al chat y al historial, nunca a la voz.
 */
public final class SourceList {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("^https?://");

    public static final int MAX = 5;

    private SourceList() { }

    /** Untyped links are candidates, never a claim of successful reading. */
    public static String note(List<String[]> sources) {
        return format(sources, false);
    }
    public static final class ReadReceipt {
        public final String title, url;
        public final long observedAt;
        private ReadReceipt(String title, String url, long observedAt) {
            this.title = title; this.url = url; this.observedAt = observedAt;
        }
        public static ReadReceipt observed(String title, String url, String readText, long now) {
            if (readText == null || readText.codePoints().noneMatch(c->!Character.isWhitespace(c)&&!Character.isISOControl(c)&&Character.getType(c)!=Character.FORMAT) || now <= 0 || now > System.currentTimeMillis() || url == null || url.length() > 500
                    || !salve.core.NetworkResourcePolicy.validateKnowledgeUrl(url).allowed) return null;
            return new ReadReceipt(title, url, now);
        }
    }
    public static String observedNote(List<ReadReceipt> receipts) {
        java.util.List<String[]> rows = new java.util.ArrayList<>();
        if (receipts != null) for (ReadReceipt receipt : receipts) if (receipt != null)
            rows.add(new String[]{receipt.title, receipt.url, new java.util.Date(receipt.observedAt).toString()});
        return format(rows, true);
    }
    private static String format(List<String[]> sources, boolean read) {
        if (sources == null || sources.isEmpty()) return "";
        StringBuilder out = new StringBuilder(read ? "\n\nFuentes que he leído (ábrelas y contrastamos):"
                : "\n\nEnlaces candidatos (lectura no comprobada):");
        Set<String> seen = new LinkedHashSet<>();
        for (String[] source : sources) {
            if (source == null || source.length < 2 || source[1] == null) continue;
            String url = source[1].trim();
            if (url.length() > 500 || !salve.core.NetworkResourcePolicy.validateKnowledgeUrl(url).allowed) continue;
            if (!seen.add(url) || seen.size() > MAX) continue;
            String title = source[0] == null ? "" : FastText.collapseSpaces(source[0].replaceAll("[\\p{Cc}\\p{Cf}]", " ")).trim();
            if (title.length() > 80) title = title.substring(0, 79) + "…";
            out.append("\n• ").append(title.isEmpty() ? host(url) : title + " (" + host(url) + ")").append("\n  ").append(url);
            if (read && source.length > 2) out.append("\n  Leído: ").append(source[2]);
        }
        return seen.isEmpty() ? "" : out.toString();
    }

    static String host(String url) {
        String host = java.net.URI.create(url).getHost();
        if (host == null) return "";
        return host.startsWith("www.") ? host.substring(4) : host;
    }
}
