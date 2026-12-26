package salve.sketch;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ilustra un cuento mientras se cuenta: después de cada párrafo que nombra algo que Salve sabe trazar
 * (un castillo, la luna, un dragón…) coloca una marca de dibujo. Así el relato se reparte en partes
 * y cada dibujo se va trazando mientras ella sigue escribiendo la siguiente.
 */
public final class StoryIllustrator {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("(?s)\\s*\\n\\s*\\n.*");

    public static final int MAX_DRAWINGS = 4;
    private static final Pattern PARAGRAPH = Pattern.compile("\\n\\s*\\n");
    private static final Pattern SENTENCE_END = Pattern.compile("[.!?…](?=\\s|$)");

    private StoryIllustrator() { }

    /**
     * @param completedOnly true mientras se escribe: no ilustra la última parte, que aún puede cambiar.
     */
    public static String annotate(String text, SketchLibrary library, boolean completedOnly) {
        return annotate(text, library, completedOnly, 0);
    }

    public static String annotate(String text, SketchLibrary library, boolean completedOnly, int requested) {
        int limit = requested <= 0 ? MAX_DRAWINGS : Math.min(MAX_DRAWINGS, requested);
        if (text == null || library == null || text.trim().isEmpty() || SketchProtocol.contains(text)) return text;
        List<int[]> units = units(text);
        if (completedOnly && !units.isEmpty()) {
            int[] last = units.get(units.size() - 1);
            // La última unidad sólo cuenta si después ya empezó otra (párrafo cerrado).
            if (!REGEX_1.matcher(text.substring(last[1])).matches()) units.remove(units.size() - 1);
        }
        Set<String> used = new HashSet<>(), shownScenes = new HashSet<>();
        StringBuilder out = new StringBuilder();
        int cursor = 0, drawings = 0;
        for (int[] unit : units) {
            if (drawings == limit) break;
            String part = text.substring(unit[0], unit[1]);
            List<SketchLibrary.Mention> mentions = library.mentions(part, true);
            List<SketchLibrary.Motif> chosen = new ArrayList<>();
            boolean hasExact = false;
            for (SketchLibrary.Mention m : mentions) if (exact(m)) hasExact = true;
            // Prefer new precise subjects, then reuse a precise recurring subject rather than
            // substitute an incidental alias (e.g. a lighthouse's "tower" becoming a castle).
            for (SketchLibrary.Mention m : mentions) {
                if (used.contains(m.motif.id) || (hasExact && !exact(m))) continue;
                chosen.add(m.motif); if (chosen.size() == 2) break;
            }
            if (chosen.isEmpty() && hasExact) {
                for (SketchLibrary.Mention m : mentions) if (exact(m)) {
                    chosen.add(m.motif); if (chosen.size() == 2) break;
                }
            }
            if (chosen.isEmpty()) continue;
            SketchScene scene = SketchScene.compose(chosen);
            if (scene == null || !shownScenes.add(scene.key)) continue;
            for (SketchLibrary.Motif m : chosen) used.add(m.id);
            out.append(text, cursor, unit[1]).append("\n").append(SketchProtocol.tag(scene)).append("\n");
            cursor = unit[1];
            drawings++;
        }
        out.append(text.substring(cursor));
        return out.toString();
    }

    /**
     * The request supplies the story's protagonists/objects, not hardcoded scene names.
     * Reserve illustration slots for them before spending slots on scenery. While streaming,
     * only show already complete units with a new requested motif. The final pass can fill
     * remaining slots, spread across the narrative rather than clustering in its beginning.
     */
    public static String annotate(String text, SketchLibrary library, boolean completedOnly, int requested, String request) {
        if(request==null||request.trim().isEmpty())return annotate(text,library,completedOnly,requested);
        if(text==null||library==null||text.trim().isEmpty()||SketchProtocol.contains(text))return text;
        int limit=requested<=0?MAX_DRAWINGS:Math.min(MAX_DRAWINGS,requested);
        List<int[]> parts=units(text);
        if(completedOnly&&!parts.isEmpty()){
            int[] last=parts.get(parts.size()-1);
            if(!REGEX_1.matcher(text.substring(last[1])).matches())parts.remove(parts.size()-1);
        }
        Set<String> themes=new HashSet<>();
        for(SketchLibrary.Mention mention:library.mentions(request,true))
            if(exact(mention))themes.add(mention.motif.id);
        Set<String> covered=new HashSet<>(),sceneKeys=new HashSet<>();
        java.util.Map<Integer,SketchScene> selected=new java.util.TreeMap<>();
        List<List<SketchLibrary.Mention>> all=new ArrayList<>();
        for(int[] part:parts)all.add(library.mentions(text.substring(part[0],part[1]),true));
        // A requested subject appearing in a complete paragraph is stronger than an incidental prop.
        for(int i=0;i<all.size()&&selected.size()<limit;i++){
            List<SketchLibrary.Motif> chosen=new ArrayList<>();
            for(SketchLibrary.Mention mention:all.get(i))
                if(exact(mention)&&themes.contains(mention.motif.id)&&!covered.contains(mention.motif.id)){
                    chosen.add(mention.motif);if(chosen.size()==2)break;
                }
            if(chosen.isEmpty())continue;
            for(SketchLibrary.Mention mention:all.get(i))
                if(chosen.size()<2&&exact(mention)&&themes.contains(mention.motif.id)&&
                    chosen.stream().noneMatch(m->m.id.equals(mention.motif.id)))
                    chosen.add(mention.motif);
            SketchScene scene=SketchScene.compose(chosen);
            if(scene==null||!sceneKeys.add(scene.key))continue;
            selected.put(i,scene);
            for(SketchLibrary.Motif motif:chosen)covered.add(motif.id);
        }
        // With no recognizable requested motif, display at most the first scene during drafting.
        // On final publication choose remaining scenes far apart, preferring requested subjects.
        int max=completedOnly?(themes.isEmpty()?1:selected.size()):limit;
        while(selected.size()<max){
            int best=-1,bestScore=Integer.MIN_VALUE;SketchScene bestScene=null;
            for(int i=0;i<all.size();i++){
                if(selected.containsKey(i))continue;
                List<SketchLibrary.Motif> chosen=new ArrayList<>();
                boolean thematic=false;
                for(SketchLibrary.Mention mention:all.get(i))
                    if(exact(mention)&&themes.contains(mention.motif.id)){
                        chosen.add(mention.motif);thematic=true;if(chosen.size()==2)break;
                    }
                if(chosen.isEmpty())
                    for(SketchLibrary.Mention mention:all.get(i))if(exact(mention)){
                        chosen.add(mention.motif);if(chosen.size()==2)break;
                    }
                if(chosen.isEmpty())continue;
                SketchScene scene=SketchScene.compose(chosen);
                if(scene==null||sceneKeys.contains(scene.key))continue;
                int distance=parts.size();
                if(selected.isEmpty())distance=parts.size()-i;
                else for(Integer prior:selected.keySet())distance=Math.min(distance,Math.abs(i-prior));
                int score=(thematic?parts.size()+1:0)+distance;
                if(score>bestScore){best=i;bestScore=score;bestScene=scene;}
            }
            if(best<0)break;
            selected.put(best,bestScene);sceneKeys.add(bestScene.key);
        }
        StringBuilder out=new StringBuilder();int cursor=0;
        for(java.util.Map.Entry<Integer,SketchScene> entry:selected.entrySet()){
            int end=parts.get(entry.getKey())[1];
            out.append(text,cursor,end).append("\n").append(SketchProtocol.tag(entry.getValue())).append("\n");cursor=end;
        }
        return out.append(text.substring(cursor)).toString();
    }

    private static boolean exact(SketchLibrary.Mention m) {
        String word = SketchLibrary.normalize(m.word).replaceFirst("^(?:un|una|el|la|los|las|unos|unas) ", "");
        String name = SketchLibrary.normalize(m.motif.name).replaceFirst("^(?:un|una|el|la|los|las|unos|unas) ", "");
        for (String candidate : new String[]{m.motif.id, name}) {
            if (word.equals(candidate) || word.equals(candidate+"s") || word.equals(candidate+"es")
                    || candidate.equals(word+"s") || candidate.equals(word+"es")) return true;
        }
        return false;
    }

    /** Párrafos; si sólo hay uno largo, grupos de dos frases. Devuelve [inicio, fin) de cada parte. */
    static List<int[]> units(String text) {
        List<int[]> units = new ArrayList<>();
        Matcher m = PARAGRAPH.matcher(text);
        int cursor = 0;
        while (m.find()) {
            if (!text.substring(cursor, m.start()).trim().isEmpty()) units.add(new int[]{cursor, m.start()});
            cursor = m.end();
        }
        if (!text.substring(cursor).trim().isEmpty()) units.add(new int[]{cursor, trimEnd(text)});
        if (units.size() > 1 || text.length() < 280) return units;
        List<int[]> sentences = new ArrayList<>();
        Matcher end = SENTENCE_END.matcher(text);
        int start = 0, count = 0;
        while (end.find()) {
            if (++count % 2 == 0) { sentences.add(new int[]{start, end.end()}); start = end.end(); }
        }
        if (start < trimEnd(text)) sentences.add(new int[]{start, trimEnd(text)});
        return sentences.size() > 1 ? sentences : units;
    }

    private static int trimEnd(String text) {
        int e = text.length();
        while (e > 0 && Character.isWhitespace(text.charAt(e - 1))) e--;
        return e;
    }
}
