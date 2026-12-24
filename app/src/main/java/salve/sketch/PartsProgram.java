package salve.sketch;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Dibujo por partes con sentido (formato JSON): un resumen de lo que piensa y, por cada parte, su
 * nombre, qué hace al trazarla, sus puntos normalizados (0..1), si es abierta y cuántos armónicos usar.
 *
 * <pre>{"thoughtSummary": "…", "parts": [{"name": "cabeza", "description": "…", "isOpenPath": false,
 *   "maxHarmonics": 30, "points": [{"x": .4, "y": .2}, …]}]}</pre>
 *
 * Cada parte se suaviza con un filtro de Fourier (sólo sus {@code maxHarmonics} círculos mayores): de
 * pocos puntos sale una curva fluida, no un polígono. Lo usa el modelo grande (Gemini); el texto se
 * valida, nunca se ejecuta.
 */
public final class PartsProgram {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[\\r\\n\"«»]+");

    public static final int MAX_PARTS = 24, MAX_POINTS = 200;

    private PartsProgram() { }

    public static String prompt(String subject, VisualConcept concept, String wish) {
        String what = VisualConcept.clip(subject == null ? "" : REGEX_1.matcher(subject).replaceAll(" "), 60);
        StringBuilder b = new StringBuilder("Eres Salve y dibujas con líneas de luz. Dibuja «").append(what)
                .append("» reconocible, de perfil o en su pose típica, como un dibujo de líneas limpio.\n");
        if (concept != null && concept.isUsable()) b.append(concept.forShapes());
        if (wish != null && !wish.trim().isEmpty()) b.append("Bryan quiere: ").append(VisualConcept.clip(wish, 80)).append(".\n");
        return b.append("Responde SOLO con JSON (sin texto ni ```): {\"thoughtSummary\": \"qué vas a dibujar y cómo\", ")
                .append("\"parts\": [{\"name\": \"parte\", \"description\": \"lo que trazas, en primera persona\", ")
                .append("\"isOpenPath\": false, \"maxHarmonics\": 30, \"points\": [{\"x\": 0.15, \"y\": 0.20}, …]}]}.\n")
                .append("Coordenadas de 0.0 a 1.0 (y crece hacia abajo). Entre 4 y 12 partes, en el orden en que las dibujarías; ")
                .append("cada parte con 6 a 40 puntos siguiendo su contorno real. Contornos cerrados con isOpenPath false; ")
                .append("líneas sueltas (patas, pelos, pliegues) con true. maxHarmonics 15-25 para formas simples, 30-60 para detalladas.\n")
                .toString();
    }

    /** null si el texto no trae un dibujo por partes válido. */
    public static ShapeProgram.Result parse(String text) {
        if (text == null || text.length() > 32768) return null;
        int a = text.indexOf('{'), z = text.lastIndexOf('}');
        if (a < 0 || z <= a || !boundedDepth(text, a, z)) return null;
        JsonObject root;
        try { root = JsonParser.parseString(text.substring(a, z + 1)).getAsJsonObject(); }
        catch (RuntimeException notJson) { return null; }
        JsonArray raw = root.has("parts") && root.get("parts").isJsonArray() ? root.getAsJsonArray("parts") : null;
        if (raw == null || raw.size() == 0 || raw.size() > MAX_PARTS) return null;
        List<float[]> strokes = new ArrayList<>();
        List<String[]> names = new ArrayList<>();
        int rejected = 0;
        float max = 0;
        List<float[]> rawPoints = new ArrayList<>();
        List<boolean[]> open = new ArrayList<>();
        List<Integer> harmonics = new ArrayList<>();
        for (JsonElement e : raw) {
            if (rawPoints.size() >= MAX_PARTS) break;
            try {
                JsonObject p = e.getAsJsonObject();
                float[] pts = points(p.getAsJsonArray("points"));
                if (pts == null) { rejected++; continue; }
                if (p.has("isOpenPath") && (!p.get("isOpenPath").isJsonPrimitive() || !p.get("isOpenPath").getAsJsonPrimitive().isBoolean())) { rejected++; continue; }
                boolean isOpen = p.has("isOpenPath") && p.get("isOpenPath").getAsBoolean();
                int count = p.has("maxHarmonics") ? Math.max(6, Math.min(80, p.get("maxHarmonics").getAsInt())) : 35;
                if ((!isOpen && pts.length < 6) || StrokeWeight.length(pts) <= 0.00001f) { rejected++; continue; }
                String[] label = new String[]{VisualConcept.clip(str(p, "name", "parte " + (rawPoints.size()+1)), 40), VisualConcept.clip(str(p, "description", ""), 140)};
                for (float v : pts) max = Math.max(max, Math.abs(v));
                // Commit all parallel fields only after validating the whole part.
                rawPoints.add(pts);
                open.add(new boolean[]{isOpen});
                harmonics.add(count);
                names.add(label);
            } catch (RuntimeException bad) { rejected++; }
        }
        if (rawPoints.isEmpty()) return null;
        // Acepta 0..1, 0..100 o 0..1000.
        float unit = max > 101 ? 1000 : max > 1.5f ? 100 : 1;
        for (int i = 0; i < rawPoints.size(); i++) {
            float[] p = rawPoints.get(i);
            int n = p.length / 2;
            boolean closed = !open.get(i)[0];
            float[] scaled = new float[closed ? p.length + 2 : p.length];
            for (int k = 0; k < p.length; k++) scaled[k] = p[k] / unit * 100f;
            if (closed) { scaled[2 * n] = scaled[0]; scaled[2 * n + 1] = scaled[1]; }
            // Suavizado armónico: de pocos puntos, una curva fluida.
            float[] smooth = n >= 4 ? FourierStroke.lowPass(FourierStroke.uniform(scaled, 1.2f, 260), harmonics.get(i)) : scaled;
            strokes.add(smooth);
        }
        ShapeProgram.Result normalized = ShapeProgram.normalize(strokes, rawPoints.size(), rejected);
        for (int i = 0; i < names.size(); i++)
            normalized.parts.add(new SketchLibrary.Part(names.get(i)[0].toLowerCase(Locale.ROOT), names.get(i)[1], i, i + 1));
        normalized.summary = VisualConcept.clip(str(root, "thoughtSummary", ""), 200);
        return normalized;
    }

    private static float[] points(JsonArray arr) {
        if (arr == null || arr.size() < 2 || arr.size() > MAX_POINTS) return null;
        float[] out = new float[2 * arr.size()];
        for (int i = 0; i < arr.size(); i++) {
            JsonElement e = arr.get(i);
            float x, y;
            if (e.isJsonObject()) { x = e.getAsJsonObject().get("x").getAsFloat(); y = e.getAsJsonObject().get("y").getAsFloat(); }
            else { JsonArray xy = e.getAsJsonArray(); if (xy.size() != 2) return null; x = xy.get(0).getAsFloat(); y = xy.get(1).getAsFloat(); }
            if (!Float.isFinite(x) || !Float.isFinite(y) || x < 0 || y < 0 || x > 1000 || y > 1000) return null;
            out[2 * i] = x; out[2 * i + 1] = y;
        }
        return out;
    }

    private static boolean boundedDepth(String text, int start, int end) {
        int depth = 0; boolean quoted = false, escaped = false;
        for (int i=start; i<=end; i++) {
            char c=text.charAt(i);
            if (quoted) {
                if (escaped) escaped=false;
                else if (c=='\\') escaped=true;
                else if (c=='"') quoted=false;
            } else if (c=='"') quoted=true;
            else if (c=='{' || c=='[') { if (++depth>16) return false; }
            else if (c=='}' || c==']') { if (--depth<0) return false; }
        }
        return !quoted && depth==0;
    }

    private static String str(JsonObject o, String key, String fallback) {
        try { return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : fallback; }
        catch (RuntimeException notText) { return fallback; }
    }
}
