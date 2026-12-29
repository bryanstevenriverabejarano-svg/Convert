package salve.core.visual;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Read-only cross-modal candidate ranking. Similarity is not proof of identity or relevance. */
public final class VisualSemanticRecall {
    public static final int MAX_IMAGES = 200, MAX_QUERY_CHARS = 240, TOP = 3, DIMS = 768;
    private static final String PREFIX = "busca en mis recuerdos visuales:";
    private VisualSemanticRecall() {}

    /** Reserve even malformed explicit commands so they cannot fall through to generic recall. */
    public static boolean requested(String input) {
        return input != null && input.trim().toLowerCase(Locale.ROOT).startsWith(PREFIX);
    }

    public static String query(String input) {
        if (input == null || input.length() > PREFIX.length() + MAX_QUERY_CHARS + 4) return null;
        String s = input.trim();
        if (!s.toLowerCase(Locale.ROOT).startsWith(PREFIX)) return null;
        String q = s.substring(PREFIX.length()).trim();
        if (q.isEmpty() || q.length() > MAX_QUERY_CHARS || q.indexOf('\n') >= 0 || q.indexOf('\r') >= 0) return null;
        return q;
    }

    public static boolean validIds(String[] ids) {
        if (ids == null || ids.length == 0 || ids.length > MAX_IMAGES) return false;
        Set<String> seen = new HashSet<>();
        for (String id : ids) if (!VisualMemoryRecord.validId(id) || !seen.add(id)) return false;
        return true;
    }

    public static double similarity(float[] a, float[] b) {
        if (a == null || b == null || a.length != DIMS || b.length != DIMS) throw new IllegalArgumentException("dimensions");
        double dot=0, aa=0, bb=0;
        for(int i=0;i<DIMS;i++) {
            if(!Float.isFinite(a[i]) || !Float.isFinite(b[i])) throw new IllegalArgumentException("nonfinite");
            dot+=(double)a[i]*b[i]; aa+=(double)a[i]*a[i]; bb+=(double)b[i]*b[i];
        }
        if(!(aa>0) || !(bb>0) || !Double.isFinite(aa) || !Double.isFinite(bb)) throw new IllegalArgumentException("norm");
        return Math.max(-1,Math.min(1,dot/Math.sqrt(aa*bb)));
    }

    public static final class Hit {
        public final String id;
        public final float score;
        public Hit(String id,float score) {
            if (!VisualMemoryRecord.validId(id) || !Float.isFinite(score) || score < -1f || score > 1f)
                throw new IllegalArgumentException("invalid hit");
            this.id=id; this.score=score;
        }
    }
    public static List<Hit> top(List<Hit> hits) {
        List<Hit> copy=new ArrayList<>(hits);
        copy.sort(Comparator.comparingDouble((Hit h)->h.score).reversed().thenComparing(h->h.id));
        return new ArrayList<>(copy.subList(0,Math.min(TOP,copy.size())));
    }
    /** Validate response against the authorised request; reject missing/duplicated IDs and inconsistent counts. */
    public static List<Hit> validate(String[] requested,String[] ids,float[] scores,int scanned,int htp) {
        if(!validIds(requested)||ids==null||scores==null||ids.length!=scores.length||ids.length!=Math.min(TOP,htp)
                || scanned<0||scanned>requested.length||htp<0||htp>scanned)return null;
        Set<String> allowed=new HashSet<>();Collections.addAll(allowed,requested);
        List<Hit> hits=new ArrayList<>();float previous=Float.POSITIVE_INFINITY;
        try{for(int i=0;i<ids.length;i++){
            if(!allowed.remove(ids[i])||scores[i]>previous)return null;
            hits.add(new Hit(ids[i],scores[i]));previous=scores[i];
        }}catch(IllegalArgumentException ex){return null;}
        return hits;
    }
}
