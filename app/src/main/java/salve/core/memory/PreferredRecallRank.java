package salve.core.memory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A second semantic opinion can reorder candidates, never admit new records or change their source. */
public final class PreferredRecallRank {
    public static final int MAX = 12, MAX_CHARS = 600, DIMS = 768;
    private PreferredRecallRank() {}
    public static List<Integer> accept(List<Integer> original, int[] preferred) {
        if (original == null || preferred == null || original.size() != preferred.length
                || original.size() < 2 || original.size() > MAX) return original;
        Set<Integer> remaining = new HashSet<>(original);
        if (remaining.size() != original.size() || remaining.contains(null)) return original;
        List<Integer> result = new ArrayList<>();
        for (int id : preferred) {
            if (!remaining.remove(id)) return original;
            result.add(id);
        }
        return remaining.isEmpty() ? result : original;
    }

    /** Ranking only; similarity is not evidence that a source is true. Invalid vectors fail closed. */
    public static int[] rank(int[] ids, float[] query, float[][] passages) {
        if (ids == null || passages == null || ids.length != passages.length || ids.length < 2 || ids.length > MAX)
            throw new IllegalArgumentException("candidate count");
        float[] q = normalize(query);
        List<Integer> order = new ArrayList<>();
        double[] scores = new double[ids.length];
        Set<Integer> unique = new HashSet<>();
        for (int i = 0; i < ids.length; ++i) {
            if (!unique.add(ids[i])) throw new IllegalArgumentException("duplicate candidate");
            float[] p = normalize(passages[i]);
            double s = 0;
            for (int j = 0; j < DIMS; ++j) s += (double) q[j] * p[j];
            scores[i] = s;
            order.add(i);
        }
        order.sort((a,b) -> Double.compare(scores[b], scores[a]));
        int[] ordered = new int[ids.length];
        for (int i = 0; i < ordered.length; ++i) ordered[i] = ids[order.get(i)];
        return ordered;
    }
    private static float[] normalize(float[] v) {
        if (v == null || v.length != DIMS) throw new IllegalArgumentException("dimensions");
        double sum = 0;
        for (float x : v) {
            if (!Float.isFinite(x)) throw new IllegalArgumentException("nonfinite");
            sum += (double)x*x;
        }
        if (!(sum > 0) || !Double.isFinite(sum)) throw new IllegalArgumentException("norm");
        float[] result = v.clone();
        double norm = Math.sqrt(sum);
        for (int i=0;i<result.length;i++) result[i] = (float)(result[i]/norm);
        return result;
    }
}