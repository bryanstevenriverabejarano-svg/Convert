package salve.core;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;

/** Deterministic wrapping with the actual renderer's width function. */
public final class PdfTextLayout {
    private PdfTextLayout() {}

    public static List<String> wrap(String text, int width, ToDoubleFunction<String> measure) {
        if (width <= 0 || measure == null) throw new IllegalArgumentException("Ancho de PDF inválido");
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        for (String paragraph : text.split("\\n", -1)) {
            String line = "";
            for (String word : paragraph.trim().split("\\s+")) {
                if (word.isEmpty()) continue;
                String candidate = line.isEmpty() ? word : line + " " + word;
                if (fits(candidate, width, measure)) { line = candidate; continue; }
                if (!line.isEmpty()) { out.add(line); line = ""; }
                // Long tokens (URLs, source identifiers, etc.) must be split, never clipped.
                for (int i = 0; i < word.length();) {
                    int end = i + Character.charCount(word.codePointAt(i));
                    String glyph = word.substring(i, end);
                    if (!fits(glyph, width, measure)) throw new IllegalArgumentException("Carácter demasiado ancho");
                    if (!fits(line + glyph, width, measure)) { out.add(line); line = ""; }
                    line += glyph;
                    i = end;
                }
            }
            if (!line.isEmpty()) out.add(line);
            else if (paragraph.trim().isEmpty()) out.add("");
        }
        return out;
    }

    private static boolean fits(String s, int width, ToDoubleFunction<String> measure) {
        double n = measure.applyAsDouble(s);
        return Double.isFinite(n) && n <= width && n >= 0;
    }
}
