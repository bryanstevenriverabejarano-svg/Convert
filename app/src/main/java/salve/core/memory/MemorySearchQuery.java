package salve.core.memory;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import salve.core.text.FastText;

/** Bounded lexical expansion, not embeddings or inferred facts. Never accepts FTS syntax. */
public final class MemorySearchQuery {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[\\p{L}0-9]+");

    public static final int MAX_TERMS = 4;
    public static final int MAX_CONTEXT_TERMS = 6;
    private static final Set<String> NOISE = new LinkedHashSet<>(Arrays.asList(
            "cual", "cuales", "recuerda", "recuerdo", "recuerdos", "recuerdas", "memoria", "memorias",
            "nodos", "nodo", "grafo", "primer", "primero", "ultimo", "ultima", "guardado", "guardados",
            "hola", "buenos", "buenas", "dias", "tardes", "noches", "gracias", "adios",
            "dije", "dijiste", "hablamos", "hablado", "conmigo", "juntos", "tenemos", "tienes",
            // Palabras de la conversación sobre el recuerdo («no entiendo si me dijistes que recordabas…»):
            // ocupaban los 4 términos y el tema de verdad («navegar») ni entraba en la búsqueda.
            "dijistes", "hablaste", "hablastes", "comentaste", "comentastes", "contaste", "contastes", "explicaste",
            "recordabas", "recordar", "acuerdas", "acuerdo", "entiendo", "entendi", "concepto", "significado",
            "vez", "pues", "buscalo", "miralo", "verdad"));
    private static final List<List<String>> VOCABULARY = Arrays.asList(
            Arrays.asList("movil", "telefono", "smartphone"),
            Arrays.asList("ordenador", "computadora", "computador"),
            Arrays.asList("trabajo", "empleo"),
            Arrays.asList("coche", "auto", "automovil"),
            Arrays.asList("foto", "fotografia", "fotos", "fotografias"),
            Arrays.asList("vestuario", "vestido", "atuendo"));

    private final List<String> terms;
    private final List<List<String>> groups;
    private final List<String> anchors;
    private MemorySearchQuery(List<String> terms) { this(terms, Collections.emptyList()); }
    private MemorySearchQuery(List<String> terms,List<String> anchors) {
        this.terms = Collections.unmodifiableList(new ArrayList<>(terms));
        this.anchors = Collections.unmodifiableList(new ArrayList<>(anchors));
        this.groups = new ArrayList<>();
        for (String term : terms) {
            LinkedHashSet<String> group = new LinkedHashSet<>();
            group.add(term);
            for (List<String> family : VOCABULARY) if (family.contains(term)) group.addAll(family);
            groups.add(Collections.unmodifiableList(new ArrayList<>(group)));
        }
    }
    public static MemorySearchQuery parse(String input) {
        List<String> terms = new ArrayList<>();
        String bounded = input == null ? "" : input.substring(0, Math.min(input.length(), 4096));
        for (String term : MemoryQueryTerms.extract(bounded, 24)) {
            String folded = normalize(term);
            if (!NOISE.contains(folded) && !terms.contains(folded)) terms.add(folded);
            if (terms.size() == MAX_TERMS) break;
        }
        return new MemorySearchQuery(terms);
    }
    /** Live retrieval uses bounded explicit subject cues before frequent conversational words.
     * Capitalization is a hint, not identity or a requirement: lowercase terms remain eligible. */
    public static MemorySearchQuery contextual(String input) {
        String bounded=input==null?"":input.substring(0,Math.min(input.length(),4096));
        List<String> all=new ArrayList<>();
        for(String t:MemoryQueryTerms.extract(bounded,24)){
            String f=normalize(t);if(!NOISE.contains(f)&&!all.contains(f))all.add(f);
        }
        List<String> anchors=new ArrayList<>();
        java.util.regex.Matcher m=REGEX_1.matcher(java.text.Normalizer.normalize(bounded,java.text.Normalizer.Form.NFC));
        int word=0;
        while(m.find()&&anchors.size()<2){
            String t=m.group(),f=normalize(t);
            if(word++>0&&t.length()>=3&&Character.isUpperCase(t.codePointAt(0))&&all.contains(f)
                    &&!anchors.contains(f)&&!Arrays.asList("and","not","near","or").contains(f))anchors.add(f);
        }
        LinkedHashSet<String> selected=new LinkedHashSet<>(anchors);
        if(all.size()<=MAX_CONTEXT_TERMS)selected.addAll(all);
        else{
            // Retain early and late cues on long lowercase queries, rather than only the lead-in.
            for(String t:all){if(selected.size()>=MAX_CONTEXT_TERMS-2)break;selected.add(t);}
            for(int i=Math.max(0,all.size()-3);i<all.size()&&selected.size()<MAX_CONTEXT_TERMS;i++)selected.add(all.get(i));
            for(String t:all){if(selected.size()>=MAX_CONTEXT_TERMS)break;selected.add(t);}
        }
        return new MemorySearchQuery(new ArrayList<>(selected),anchors);
    }
    public List<String> anchors(){return anchors;}

    /**
     * Second-pass topic hint for a long conversational question when the first
     * indexed retrieval did not find any evidence. Do not re-submit raw user
     * text or untrusted FTS operators; every term still passes the normal parser.
     * Returns null if there is no later unused topic (no broader full-DB scan).
     */
    public static MemorySearchQuery tailFocus(String input, MemorySearchQuery first) {
        if (first == null || first.terms.size() < MAX_TERMS || input == null) return null;
        String bounded = input.substring(0, Math.min(input.length(), 4096));
        List<String> remaining = new ArrayList<>();
        for (String token : MemoryQueryTerms.extract(bounded, 24)) {
            String word = normalize(token);
            if (!NOISE.contains(word) && !first.terms.contains(word)
                    && !remaining.contains(word)) remaining.add(word);
        }
        if (remaining.isEmpty()) return null;
        // The end of a long question often contains the concrete subject
        // after conversational lead-in words. At most TWO independent searches.
        int from = Math.max(0, remaining.size() - 2);
        return new MemorySearchQuery(new ArrayList<>(remaining.subList(from, remaining.size())));
    }

    public List<String> terms() { return terms; }
    public List<List<String>> groups() { return Collections.unmodifiableList(groups); }
    public boolean isEmpty() { return terms.isEmpty(); }
    /** Single words are quoted; operators and punctuation from the input are never copied. */
    public String exactExpression() {
        List<String> quoted = new ArrayList<>();
        for (String term : terms) quoted.add(quote(term));
        return String.join(" ", quoted);
    }
    public String expandedExpression() {
        List<String> expressions = new ArrayList<>();
        for (List<String> group : groups) expressions.add("(" + expression(group) + ")");
        return String.join(" AND ", expressions);
    }
    public boolean hasExpansion() {
        for (List<String> group : groups) if (group.size() > 1) return true;
        return false;
    }
    public static String expression(List<String> group) {
        List<String> quoted = new ArrayList<>();
        for (String word : group) quoted.add(quote(word));
        return String.join(" OR ", quoted);
    }
    private static String quote(String word) {
        if (!REGEX_1.matcher(word).matches()) throw new IllegalArgumentException("Invalid search token");
        return "\"" + word + "\"";
    }
    static String normalize(String value) {
        return FastText.foldWords(value);
    }
}
