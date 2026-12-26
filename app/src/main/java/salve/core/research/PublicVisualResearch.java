package salve.core.research;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import salve.core.WikipediaResearchClient;

/** Explicit public image requests are separate from textual citation extraction.
 * Metadata chooses a candidate; it is not shown to the vision model as evidence.
 */
public final class PublicVisualResearch {
    private PublicVisualResearch() {}

    public static boolean requested(String question) {
        String q = ResearchIntent.normalized(question);
        if (q.isEmpty() || ResearchIntent.fallback(question).person) return false;
        if (q.matches(".*\\b(?:no (?:uses|abras|analices|mires)|sin analizar)\\b.*\\b(?:foto|fotos|imagen|imagenes|vision|ojos)\\b.*")) return false;
        boolean image = q.matches(".*\\b(?:foto|fotos|fotografia|fotografias|imagen|imagenes)\\b.*");
        boolean visual = q.matches(".*\\b(?:analiza|analizar|describe|describir|observa|observar|mira|mirar|vision|ojos|visualmente|ves)\\b.*");
        return image && visual;
    }

    /** Ordinary public research may show one relevant public image from a source, unless the user declines. */
    public static boolean displayAllowed(String question) {
        String q=ResearchIntent.normalized(question);
        if (q.isEmpty() || ResearchIntent.fallback(question).person) return false;
        // Don't automatically propose a picture for personal/private subject matter.
        if(q.matches(".*\\b(?:mi|mis|nuestro|nuestra|nuestros|nuestras)\\b.*"))return false;
        return !q.matches(".*\\b(?:sin (?:foto|fotos|fotografia|fotografias|imagen|imagenes)|no (?:quiero|necesito|hace falta|me muestres|muestres|pongas|pegues|adjuntes|uses|busques|abras|analices|mires)\\b[^.!?]{0,48}\\b(?:foto|fotos|fotografia|fotografias|imagen|imagenes))\\b.*");
    }

    public static boolean displayRequested(String question) {
        if(!displayAllowed(question))return false;
        String q=ResearchIntent.normalized(question);
        return q.matches(".*\\b(?:foto|fotos|fotografia|fotografias|imagen|imagenes)\\b.*")
                &&q.matches(".*\\b(?:muestra|muestrame|ensena|ensename|pon|pega|adjunta|incluye|trae|busca|real|reales)\\b.*");
    }

    /** Presentation instructions are not search subjects. Preserve explicit visual analysis and URLs. */
    public static String evidenceQuestion(String question){
        if(question==null||question.contains("://")||requested(question)||!displayRequested(question))return question;
        String normalized=ResearchIntent.normalized(question);
        java.util.regex.Matcher tail=java.util.regex.Pattern.compile(
            "(?:[.!?;]+\\s*|\\s+(?:y|ademas)\\s+)(?:me\\s+)?(?:muestra|muestrame|ensena|ensename|pon|pega|adjunta|incluye|trae)\\b[^.!?;]{0,80}\\b(?:foto|fotos|fotografia|fotografias|imagen|imagenes)\\b[^.!?;]{0,80}[.!?;]*$").matcher(normalized);
        if(tail.find()){
            String subject=normalized.substring(0,tail.start()).trim();
            if(!ResearchQueryGrounding.terms(subject).isEmpty())return subject;
        }
        java.util.regex.Matcher withPhoto=java.util.regex.Pattern.compile(
            "\\s+con\\s+(?:una?\\s+)?(?:foto|fotografia|imagen)(?:\\s+real|\\s+publica)?[.!?;]*$").matcher(normalized);
        if(withPhoto.find()){
            String subject=normalized.substring(0,withPhoto.start()).trim();
            if(!ResearchQueryGrounding.terms(subject).isEmpty())return subject;
        }
        return question;
    }

    /** At most six unique real sources; do not retain raw HTML or fetch a model-generated URL. */
    public static void collect(List<WikipediaResearchClient.Page> pages, WikipediaResearchClient.Page page) {
        if (page == null || pages.size() >= 6) return;
        for (WikipediaResearchClient.Page old : pages) if (old.url.equals(page.url)) return;
        pages.add(page);
    }
    public static final class Selection {
        public final WikipediaResearchClient.Page page;
        public final PublicWebImage image;
        public final boolean textValidated;
        private Selection(WikipediaResearchClient.Page page, PublicWebImage image, boolean textValidated) {
            this.page = page; this.image = image; this.textValidated = textValidated;
        }
    }

    private static final java.util.regex.Pattern URL = java.util.regex.Pattern.compile(
            "https?://[^\\s<>\\[\\](){}]+", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.Set<String> VISUAL_FILLER = new HashSet<>(java.util.Arrays.asList(
            "analiza", "analizar", "mirar", "mira", "describe", "describir", "fotografia", "fotografias",
            "foto", "fotos", "imagen", "imagenes", "ojos", "vision", "visualmente", "publica", "publicas",
            "publico", "publicos", "pagina", "paginas", "fuente", "fuentes", "enlace", "enlaces",
            "observa", "observar", "visible", "realmente", "cita", "lee", "leido", "ves", "muestra", "muestrame", "ensena", "ensename", "pon", "pega", "adjunta", "incluye", "trae", "real", "reales", "chat"));
    private static Set<String> topic(String question) {
        boolean direct = URL.matcher(question).find();
        String withoutUrl = URL.matcher(evidenceQuestion(question)).replaceAll(" ");
        String cleaned = ResearchConversation.lookupQuery(withoutUrl);
        // A direct URL contains dots and generic host names, not topic evidence.
        // Look at the user's descriptive words, including a clause after the URL.
        String topic = direct ? cleaned : cleaned.split("[.!?;\\n]", 2)[0];
        Set<String> anchors = ResearchQueryGrounding.terms(topic);
        anchors.removeAll(VISUAL_FILLER);
        return anchors;
    }

    private static int overlap(Set<String> anchors, String data) {
        Set<String> found = ResearchQueryGrounding.terms(data);
        found.retainAll(anchors);
        return found.size();
    }

    /** A descriptive, unrelated filename must not be rescued by a broad gallery's SEO alt text. */
    private static boolean contradictoryFilename(Set<String> anchors,String url){
        try{
            String path=java.net.URI.create(url).getPath();
            if(path==null||path.isEmpty())return false;
            String name=path.substring(path.lastIndexOf('/')+1).replaceFirst("(?i)\\.(?:jpg|jpeg|png|webp)$","");
            Set<String> words=ResearchQueryGrounding.terms(name);
            words.removeAll(VISUAL_FILLER);
            words.removeAll(java.util.Arrays.asList("img","image","photo","picture","file","thumb","thumbnail","small","large","original","jpg","jpeg","png","webp"));
            words.removeIf(word->word.matches("[0-9]+")||word.matches("[a-f0-9]{12,}"));
            // Opaque IDs and one-word filenames are not contradictory evidence.
            if(words.size()<2)return false;
            Set<String> matching=new HashSet<>(words);matching.retainAll(anchors);
            return matching.isEmpty();
        }catch(RuntimeException malformed){return false;}
    }

    private static Set<String> sourceUrls(List<PublicResearchCoordinator.Source> sources) {
        Set<String> out = new HashSet<>();
        if (sources != null) for (PublicResearchCoordinator.Source source : sources) out.add(source.url);
        return out;
    }

    public static Selection select(String question, List<WikipediaResearchClient.Page> pages,
                                   List<PublicResearchCoordinator.Source> sources) {
        if (!requested(question)) return null;
        return selectInternal(question,pages,sources,false);
    }

    public static Selection selectForDisplay(String question,List<WikipediaResearchClient.Page> pages,
                                             List<PublicResearchCoordinator.Source> sources) {
        if(!displayAllowed(question))return null;
        return selectInternal(question,pages,sources,!displayRequested(question)&&!requested(question));
    }

    private static Selection selectInternal(String question,List<WikipediaResearchClient.Page> pages,
                                             List<PublicResearchCoordinator.Source> sources,boolean validatedOnly) {
        Set<String> anchors = topic(question), validated = sourceUrls(sources);
        if (anchors.isEmpty()) return null;
        Selection best = null;
        int bestScore = 0;
        for (WikipediaResearchClient.Page page : pages) {
            boolean verified = validated.contains(page.url);
            if(validatedOnly&&!verified)continue;
            int title = overlap(anchors, page.title);
            int text = overlap(anchors, page.text);
            if (!verified && title == 0 && text < Math.min(2, anchors.size())) continue;
            for (PublicWebImage image : page.images) {
                int alt = overlap(anchors, image.alt);
                if (alt == 0 || contradictoryFilename(anchors,image.imageUrl)) continue;
                if (!verified) {
                    Set<String> pageTerms = ResearchQueryGrounding.terms(page.title + " " + page.text);
                    pageTerms.retainAll(anchors);
                    Set<String> imageTerms = ResearchQueryGrounding.terms(image.alt);
                    imageTerms.retainAll(anchors);
                    Set<String> shared = new HashSet<>(pageTerms);
                    shared.retainAll(imageTerms);
                    pageTerms.addAll(imageTerms);
                    if (shared.isEmpty() || pageTerms.size() < Math.min(2, anchors.size())) continue;
                }
                // Prefer a text-validated source and visible-topic-labelled candidates.
                int score = (verified ? 20 : 0) + alt * 4 + title * 2 + text;
                if (best == null || score > bestScore) {
                    best = new Selection(page, image, verified);
                    bestScore = score;
                }
            }
        }
        return best;
    }

    /** A single re-read of a relevant public page is allowed if the search API only returned text. */
    public static WikipediaResearchClient.Page candidatePage(String question, List<WikipediaResearchClient.Page> pages,
                                                              List<PublicResearchCoordinator.Source> sources) {
        if (!requested(question) && !displayAllowed(question)) return null;
        final boolean validatedOnly=!requested(question)&&!displayRequested(question);
        Set<String> anchors = topic(question), validated = sourceUrls(sources);
        if (anchors.isEmpty()) return null;
        WikipediaResearchClient.Page best = null;
        int bestScore = 0;
        for (WikipediaResearchClient.Page page : pages) {
            if (!page.images.isEmpty()) continue;
            boolean verified = validated.contains(page.url);
            if(validatedOnly&&!verified)continue;
            int title = overlap(anchors, page.title), text = overlap(anchors, page.text);
            if (!verified && title == 0 && text < Math.min(2, anchors.size())) continue;
            int score = (verified ? 20 : 0) + title * 2 + text;
            if (best == null || score > bestScore) { best = page; bestScore = score; }
        }
        return best;
    }
}
