package salve.sketch;

import java.util.ArrayList;
import java.util.List;

/**
 * Su propia versión de un calco: de la imagen de referencia se queda con los contornos que definen la
 * forma, los redondea como haría una mano (Chaikin) y quita el detalle que sobra (Douglas-Peucker).
 * El resultado ya no es la referencia: es cómo lo dibuja ella. Lienzo 0..1000.
 */
public final class SketchStyle {
    private SketchStyle() { }

    public static final class Result {
        public final List<float[]> strokes;
        public final int fromStrokes, kept, fromPoints, keptPoints;
        Result(List<float[]> strokes, List<float[]> source) {
            this.strokes = strokes; this.fromStrokes = source.size(); this.kept = strokes.size();
            this.fromPoints = points(source); this.keptPoints = points(strokes);
        }
        public String describe() {
            return "de " + fromStrokes + " líneas del calco conservé " + kept
                    + "; apliqué suavizado Chaikin y simplificación Douglas-Peucker ("
                    + fromPoints + " puntos de entrada, " + keptPoints + " de salida)";
        }
    }

    /**
     * Contornos que conserva. Antes eran 32 y se perdían detalles (cara, manos, pliegues): el ángel de
     * prueba pasaba de 45 a 32 líneas. El calcador ya empalma los trozos cortados en los cruces, así que
     * este tope sólo actúa en imágenes realmente cargadas.
     */
    public static final int MAX_STROKES = 56;

    /** @param maxStrokes contornos que conserva (los más largos) */
    public static Result ownVersion(List<float[]> traced, int maxStrokes) {
        if (traced == null) traced = java.util.Collections.emptyList();
        maxStrokes = Math.max(0, Math.min(MAX_STROKES, maxStrokes));
        List<float[]> source = new ArrayList<>();
        int points = 0, considered = 0;
        for (float[] s : traced) {
            if (++considered > 400) break;
            if (source.size() >= 400 || points >= 50_000) break;
            if (s == null || s.length < 4 || s.length % 2 != 0 || s.length > 4_000) continue;
            boolean valid = true; for (float v : s) if (!Float.isFinite(v) || v < -1f || v > 1001f) { valid = false; break; }
            if (valid && length(s) >= 18 && points + s.length / 2 <= 50_000) { source.add(s); points += s.length / 2; }
        }
        if (source.size() > maxStrokes) {
            List<float[]> sorted = new ArrayList<>(source);
            sorted.sort((a, b) -> Float.compare(length(b), length(a)));
            java.util.Set<float[]> keep = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            keep.addAll(sorted.subList(0, maxStrokes));
            source.removeIf(s -> !keep.contains(s));
        }
        List<float[]> out = new ArrayList<>();
        for (float[] s : source) {
            float[] smooth = simplify(chaikin(chaikin(s)), 3.5f);
            if (smooth.length >= 4) out.add(smooth);
        }
        return new Result(out, traced);
    }

    private static int points(List<float[]> strokes) {
        int total = 0; for (float[] stroke : strokes) if (stroke != null) total += stroke.length / 2;
        return total;
    }

    static float[] chaikin(float[] s) {
        int n = s.length / 2;
        if (n < 3) return s.clone();
        boolean closed = Math.hypot(s[0] - s[2 * n - 2], s[1] - s[2 * n - 1]) < 2;
        List<Float> p = new ArrayList<>();
        if (!closed) { p.add(s[0]); p.add(s[1]); }
        for (int i = 0; i < n - 1; i++) {
            float x0 = s[2 * i], y0 = s[2 * i + 1], x1 = s[2 * i + 2], y1 = s[2 * i + 3];
            p.add(.75f * x0 + .25f * x1); p.add(.75f * y0 + .25f * y1);
            p.add(.25f * x0 + .75f * x1); p.add(.25f * y0 + .75f * y1);
        }
        if (closed) { p.add(p.get(0)); p.add(p.get(1)); }
        else { p.add(s[2 * n - 2]); p.add(s[2 * n - 1]); }
        float[] r = new float[p.size()];
        for (int i = 0; i < r.length; i++) r[i] = Math.max(0, Math.min(1000, p.get(i)));
        return r;
    }

    static float[] simplify(float[] s, float epsilon) {
        int n = s.length / 2;
        if (n < 3) return s.clone();
        boolean[] keep = new boolean[n];
        keep[0] = keep[n - 1] = true;
        java.util.ArrayDeque<int[]> stack = new java.util.ArrayDeque<>();
        stack.push(new int[]{0, n - 1});
        while (!stack.isEmpty()) {
            int[] r = stack.pop();
            float max = 0; int at = -1;
            for (int i = r[0] + 1; i < r[1]; i++) {
                float d = distance(s, i, r[0], r[1]);
                if (d > max) { max = d; at = i; }
            }
            if (at >= 0 && max > epsilon) { keep[at] = true; stack.push(new int[]{r[0], at}); stack.push(new int[]{at, r[1]}); }
        }
        int count = 0;
        for (boolean k : keep) if (k) count++;
        float[] out = new float[2 * count];
        for (int i = 0, j = 0; i < n; i++) if (keep[i]) { out[j++] = s[2 * i]; out[j++] = s[2 * i + 1]; }
        return out;
    }

    private static float distance(float[] s, int p, int a, int b) {
        float ax = s[2 * a], ay = s[2 * a + 1], bx = s[2 * b], by = s[2 * b + 1], px = s[2 * p], py = s[2 * p + 1];
        float dx = bx - ax, dy = by - ay, length2 = dx*dx + dy*dy;
        if (length2 < 1e-6f) return (float) Math.hypot(px - ax, py - ay);
        float t = Math.max(0, Math.min(1, ((px-ax)*dx + (py-ay)*dy)/length2));
        return (float) Math.hypot(px - (ax+t*dx), py - (ay+t*dy));
    }

    public static float length(float[] s) {
        float d = 0;
        for (int i = 2; i + 1 < s.length; i += 2) d += (float) Math.hypot(s[i] - s[i - 2], s[i + 1] - s[i - 1]);
        return d;
    }
}
