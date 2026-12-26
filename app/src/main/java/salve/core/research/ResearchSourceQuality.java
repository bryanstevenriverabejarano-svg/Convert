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

    /** A stock-photo results page may illustrate a topic, but cannot define it biologically or factually. */
    public static boolean asksExplanation(String question){
        String q=ResearchIntent.normalized(question).replaceFirst("^[¿¡]+","").trim();
        return q.matches("^(?:(?:salve,? |dime |explicame |me dices )?)(?:que (?:es|son|significa)|como (?:es|funciona)|por que)\\b.*");
    }
    /** Excerpts for an explanatory question must contain an actual topical term, not just
     * unrelated material drawn from a page whose heading happened to match. */
    public static boolean definitionEvidence(String question,String excerpt){
        if(!asksExplanation(question))return true;
        java.util.Set<String> topic=ResearchQueryGrounding.terms(ResearchConversation.lookupQuery(question));
        if(topic.isEmpty())return true;
        java.util.Set<String> evidence=ResearchQueryGrounding.terms(excerpt);
        for(String a:topic)for(String b:evidence)
            if(a.equals(b)||a.length()>3&&(b.equals(a+"s")||b.equals(a+"es")||a.equals(b+"s")||a.equals(b+"es")))return true;
        return false;
    }

    public static boolean imageCatalog(String title,String text){
        String heading=ResearchIntent.normalized(title),body=ResearchIntent.normalized(text);
        if(heading.matches(".*\\b[0-9][0-9., ]{0,15}\\s+(?:fotos|fotografias|imagenes|photos|pictures|images)\\b.*"))return true;
        boolean photos=heading.matches(".*\\b(?:fotos|fotografias|imagenes|photos|pictures|images|stock)\\b.*");
        return photos&&(heading.matches(".*\\b(?:de stock|stock photos|royalty free|stock images|libres de derechos)\\b.*")
                ||body.matches("(?s).*\\b(?:derechos de uso|libres de derechos|royalty free|licencias de imagenes|contenido visual exclusivo|archivos exclusivos|imagenes de stock)\\b.*"));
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
