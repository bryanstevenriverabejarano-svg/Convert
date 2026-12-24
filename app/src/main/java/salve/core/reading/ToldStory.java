package salve.core.reading;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.conversation.ChatMessage;
import salve.core.text.FastText;

/**
 * Los cuentos que cuenta ella misma en el chat. Antes, «guarda ese cuento en tu repertorio» no
 * guardaba nada (solo existía la estantería de documentos leídos) y el modelo decía «lo he
 * guardado» sin haberlo hecho. Aquí se reconoce la petición y se encuentra el cuento que contó.
 */
public final class ToldStory {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[.!]+$");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("(?:si |vale |venga |dale |ok |pues )*(?:cuentamelo|cuentalo|dale|sigue|continua|venga|hazlo|adelante|si)\\b.*");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("\\[\\[salve_draw:[^\\]]*\\]\\]");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile("[ \\t]+");
    private static final java.util.regex.Pattern REGEX_5 = java.util.regex.Pattern.compile(" *\\n *");
    private static final java.util.regex.Pattern REGEX_6 = java.util.regex.Pattern.compile("\\n{3,}");
    private static final java.util.regex.Pattern REGEX_7 = java.util.regex.Pattern.compile("[,;:]+$");

    // Expresiones fijas compiladas una sola vez (antes se recompilaban en cada llamada).
    private static final java.util.regex.Pattern SENTENCE_PATTERN =
            java.util.regex.Pattern.compile("[^.!?…]+[.!?…]+");

    private ToldStory() { }

    /** Un cuento contado más corto que esto es una frase, no un cuento. */
    public static final int MIN_CHARS = 350;

    private static final Pattern SAVE = Pattern.compile(
            "^(?:salve )?(?:guarda|guardate|guardame|apunta|anade|anademe|mete)(?:lo)? (?:ese|este|el|tu|el ultimo|ese ultimo) "
            + "(?:cuento|relato|historia)(?: que me (?:has|acabas de) contar|contado| que me has contado| que me acabas de contar)?"
            + "(?: (?:en|a) (?:tu|mi|la) (?:repertorio|estanteria|biblioteca|coleccion|memoria)(?: de cuentos)?)?"
            + "(?:,? (?:con el (?:nombre|titulo) (?:de )?|que se llama |titulado |como )(.{2,60}))?$");
    private static final Pattern TITLE_IN_ORIGINAL = Pattern.compile(
            "(?iu)(?:con el (?:nombre|t[ií]tulo) (?:de )?|que se llama |titulado |como )[«\"“]?([^«»\"“”]{2,60}?)[»\"”]?[.!]*$");
    private static final Pattern TOLD_TITLE = Pattern.compile(
            "(?iu)\\b(?:cu[eé]nt\\p{L}*me|cu[eé]ntame|l[eé]eme|inv[eé]ntate|inventa|escr[ií]beme|narra)\\b.*?\\b(?:cuento|relato|historia)"
            + "\\s+(?:de\\s+(?:la\\s+|el\\s+|los\\s+|las\\s+)?|del\\s+|sobre\\s+(?:la\\s+|el\\s+|un\\s+|una\\s+)?|que se llama\\s+)([^?.!¿¡]{2,60})");

    /** null si no pide guardar un cuento; "" si lo pide sin título; si no, el título que le dio. */
    public static String saveRequest(String input) {
        if (input == null || input.trim().isEmpty()) return null;
        String raw = input.trim();
        if (raw.startsWith("\"") || raw.startsWith("«") || raw.startsWith("“")
                || raw.startsWith("‘") || raw.startsWith("'") || raw.startsWith("`")
                || raw.indexOf('?') >= 0 || raw.indexOf('¿') >= 0
                || input.codePoints().anyMatch(c -> Character.isISOControl(c)
                    || Character.getType(c) == Character.FORMAT)) return null;
        String t = REGEX_1.matcher(DocumentReading.normalize(input == null ? "" : input)).replaceAll("").trim();
        Matcher m = SAVE.matcher(t);
        if (!m.matches()) return null;
        if (m.group(1) == null) return "";
        Matcher o = TITLE_IN_ORIGINAL.matcher(input.trim());
        return capital(o.find() ? o.group(1).trim() : m.group(1).trim());
    }

    /** A completed narrative supplied by the creative controller, not an arbitrary assistant message. */
    public static final class Generated {
        public final String id, text, title;
        public final long generation;
        private Generated(String text,String title,long generation) {
            this.id=java.util.UUID.randomUUID().toString();this.text=text;this.title=title;this.generation=generation;
        }
    }

    /** Caller must have a successful completed creative result, not a partial or action response. */
    public static Generated completed(String request,String response,List<ChatMessage> history,long generation) {
        if(generation<0 || !isStoryRequest(request,history))return null;
        String text=clean(response);
        if(text.length()<MIN_CHARS)return null;
        String title=titleFromRequest(request);
        if(title.isEmpty())title=titleFromHistory(history);
        if(title.isEmpty())title=fallbackTitle(text);
        return new Generated(text,title,generation);
    }

    /** Legacy helper for conversational analysis only; never authorize persistence from history. */
    public static String[] last(List<ChatMessage> history) {
        if(history==null)return null;
        for(int i=history.size()-1;i>=1;i--){
            ChatMessage m=history.get(i);
            if(m.getRole()!=ChatMessage.Role.ASSISTANT)continue;
            String text=clean(m.getContent());
            if(text.length()<MIN_CHARS)continue;
            ChatMessage preceding=history.get(i-1);
            if(preceding.getRole()!=ChatMessage.Role.USER || !isStoryRequest(preceding.getContent(),history.subList(0,i)))continue;
            String title=titleFromRequest(preceding.getContent());
            if(title.isEmpty()) title=titleFromHistory(history.subList(Math.max(0,i-4),i));
            return new String[]{text,title};
        }
        return null;
    }

    private static final Pattern STORY_WORD = Pattern.compile("\\b(cuento|cuentos|relato|historia|historieta|fabula|leyenda)\\b");
    private static final Pattern NOT_A_STORY = Pattern.compile("\\b(poema|poesia|cancion|verso|versos|chiste|adivinanza)\\b");

    /**
     * Pidió un cuento (o lo empujó: «dale, cuéntamelo» después de pedirlo). Los poemas y canciones
     * no van al repertorio de cuentos.
     */
    public static boolean isStoryRequest(String input, List<ChatMessage> history) {
        String t = DocumentReading.normalize(input == null ? "" : input);
        if (NOT_A_STORY.matcher(t).find() || t.matches("(?s).*\\b(no quiero|no cuentes|no inventes|no escribas|no me cuentes|no me inventes|sin cuento|guarda|archiva|repertorio|que es|que significa|explica|analiza|resume)\\b.*")) return false;
        if (STORY_WORD.matcher(t).find() && t.matches("(?s).*(?:^|\\s)(cuent[a-z]*me|cuentalo|invent[a-z]*|escribeme|narra|narrame|leeme|crea|hazme)(?:\\s|$).*")) return true;
        if (!REGEX_2.matcher(t).matches()) return false;
        String before = previousUser(history, input);
        String b = DocumentReading.normalize(before);
        return !b.equals(t) && isStoryRequest(b,null);
    }

    /** El título que dio Bryan al pedir el cuento unos turnos antes («cuéntame el cuento de …»). */
    public static String titleFromHistory(List<ChatMessage> history) {
        if (history == null) return "";
        for (int i = history.size() - 1, n = 0; i >= 0 && n < 4; i--) {
            if (history.get(i).getRole() != ChatMessage.Role.USER) continue;
            n++;
            String t = titleFromRequest(history.get(i).getContent());
            if (!t.isEmpty()) return t;
        }
        return "";
    }

    private static String previousUser(List<ChatMessage> history, String current) {
        if (history == null) return "";
        boolean skipped = false;
        for (int i = history.size() - 1; i >= 0; i--) {
            ChatMessage m = history.get(i);
            if (m.getRole() != ChatMessage.Role.USER) continue;
            if (!skipped && m.getContent().equals(current)) { skipped = true; continue; }
            return m.getContent();
        }
        return "";
    }

    /** «Cuéntame el cuento de faro del susurro» → «Faro del susurro». */
    public static String titleFromRequest(String request) {
        if (request == null) return "";
        Matcher m = TOLD_TITLE.matcher(request.trim());
        return m.find() ? capital(FastText.collapseSpaces(m.group(1)).trim()) : "";
    }

    /** Sin las marcas de dibujo (se vuelven a dibujar al leerlo) y sin espacios de sobra. */
    public static String clean(String text) {
        if (text == null) return "";
        return REGEX_6.matcher(REGEX_5.matcher(REGEX_4.matcher(REGEX_3.matcher(text).replaceAll("")).replaceAll(" ")).replaceAll("\n")).replaceAll("\n\n").trim();
    }

    /** Título por las primeras palabras, si Bryan no le dio ninguno. */
    public static String fallbackTitle(String text) {
        String first = clean(text).split("[.!?\\n]", 2)[0].trim();
        String[] w = first.split("\\s+");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Math.min(6, w.length); i++) b.append(i == 0 ? "" : " ").append(w[i]);
        return b.length() == 0 ? "Mi cuento" : capital(REGEX_7.matcher(b.toString()).replaceAll(""));
    }

    /** Resumen corto para la estantería: las dos primeras frases. */
    public static String summary(String text) {
        Matcher m = SENTENCE_PATTERN.matcher(clean(text).replace('\n', ' '));
        StringBuilder b = new StringBuilder();
        for (int n = 0; n < 2 && m.find(); n++) b.append(n == 0 ? "" : " ").append(m.group().trim());
        String s = b.length() == 0 ? clean(text) : b.toString();
        return s.length() > 300 ? s.substring(0, 300).trim() + "…" : s;
    }

    static String capital(String s) {
        if (s == null || s.isEmpty()) return "";
        return s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }
}
