package salve.core.research;

import java.net.URI;
import salve.core.NetworkResourcePolicy;

/** A URL is a candidate, never proof. Reject navigation pages and access walls before synthesis. */
public final class ResearchSourceQuality {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("/(?:accounts/)?(?:login|signin|sign-in|signup|register|privacy|terms|help|search|explore)(?:/.*)?");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("(?:.*\\.)?(?:instagram|facebook|meta|youtube|tiktok|x|twitter)\\.com");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile(".*(?:tu navegador esta obsoleto|browser is no longer supported|access denied|just a moment|captcha).*");

    private ResearchSourceQuality() { }
    public static boolean candidate(String url) {
        if (url == null || url.length() > 500 || !NetworkResourcePolicy.validateKnowledgeUrl(url).allowed) return false;
        try {
            URI uri = URI.create(url); String path = uri.getPath() == null ? "" : uri.getPath().toLowerCase(java.util.Locale.ROOT);
            String host = uri.getHost().toLowerCase(java.util.Locale.ROOT);
            if (host.startsWith("consent.") || host.startsWith("accounts.")) return false;
            if (REGEX_1.matcher(path).matches()) return false;
            boolean portal = REGEX_2.matcher(host).matches();
            return !portal || !(path.isEmpty() || path.equals("/"));
        } catch (RuntimeException malformed) { return false; }
    }
    /**
     * A returned page must retain the query's topic before it uses the reading/model budget.
     * This is a conservative lexical gate, not evidence that the page's claims are true.
     */
    public static boolean topical(String query, String title, String text) {
        java.util.Set<String> anchors = ResearchQueryGrounding.terms(query);
        if (anchors.isEmpty()) return true; // exact literal dictionary queries use the normal verifier
        // Search operators do not count as topical evidence.
        anchors.removeAll(java.util.Arrays.asList("site", "com", "org", "net", "www", "instagram",
                "google", "bing", "duckduckgo", "wikipedia", "brave"));
        if (anchors.isEmpty()) return true;
        java.util.Set<String> body = ResearchQueryGrounding.terms(
                (title == null ? "" : title) + " " + (text == null ? "" : text));
        body.retainAll(anchors);
        return body.size() >= (anchors.size() >= 3 ? 2 : 1);
    }

    public static boolean usable(String url, String title, String text) {
        if (!candidate(url) || text == null || text.trim().isEmpty()) return false;
        String heading = ResearchIntent.normalized(title);
        String body = ResearchIntent.normalized(text);
        if (REGEX_3.matcher(heading).matches()) return false;
        if (body.contains("our systems have detected unusual traffic") || body.contains("enable javascript and cookies to continue")) return false;
        return !(body.length() < 1000 && (body.contains("inicia sesion para continuar") || body.contains("log in to continue")
                || body.contains("sign in to continue") || body.contains("tu navegador esta obsoleto")
                || body.contains("your browser is no longer supported")));
    }
}
