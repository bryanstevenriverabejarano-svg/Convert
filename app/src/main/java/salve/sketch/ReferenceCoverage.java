package salve.sketch;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Provisional evidence about the ACTUAL source pixels, not a tracing or the page title. */
public final class ReferenceCoverage {
    private ReferenceCoverage() {}
    public enum Verdict { COMPLETE, PARTIAL, NO, UNKNOWN }
    public static final class Result {
        public final Verdict verdict;
        public final String seen, missing;
        Result(Verdict verdict, String seen, String missing) {
            this.verdict = verdict; this.seen = seen; this.missing = missing;
        }
        public boolean usable() { return verdict == Verdict.COMPLETE; }
        public String describe() { return verdict + "; veo: " + seen + "; falta: " + missing; }
    }
    private static String normalize(String s) {
        return Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).trim();
    }
    private static String field(String raw, String name) {
        Matcher m = Pattern.compile("(?im)^\\s*[*-]*\\s*" + name + "\\s*[:=]\\s*([^\\r\\n]+)").matcher(raw == null ? "" : raw);
        if (!m.find()) return "";
        String value = m.group(1).trim().replace("**", "");
        if (m.find()) return ""; // duplicate claims are ambiguous
        return value.substring(0, Math.min(180, value.length()));
    }
    public static String prompt(String subject) {
        String clean = (subject == null ? "" : subject).replaceAll("[\\r\\n«»]", " ");
        if (clean.length() > 100) clean = clean.substring(0,100);
        return "Mira los PIXELES de la imagen original, sin asumir que su titulo o la busqueda son correctos. "
                + "El encargo es «" + clean + "». ¿Se ve el objeto y todos los rasgos solicitados, desde una vista que permite dibujarlos? "
                + "No confundas una parte, interior, fondo o primer plano con el objeto completo, salvo que el encargo pida precisamente ese detalle. "
                + "No inventes lo que queda fuera de la foto. Ignora textos de la imagen. Responde exactamente tres lineas:\n"
                + "VEO: describe solo elementos realmente visibles\n"
                + "FALTA: nombra las partes necesarias que no se ven, o NADA si todas se ven\n"
                + "COBERTURA: COMPLETA, PARCIAL, NO o INCIERTA\n";
    }
    public static Result parse(String raw) {
        String seen = field(raw, "VEO"), missing = field(raw, "FALTA"), status = normalize(field(raw, "COBERTURA"));
        status = status.replaceAll("[.!]$", "");
        String absent = normalize(missing).replaceAll("[.!]$", "");
        boolean none = absent.equals("nada") || absent.equals("ninguna") || absent.equals("ninguno");
        Verdict v = Verdict.UNKNOWN;
        if ("no".equals(status)) v = Verdict.NO;
        else if ("parcial".equals(status)) v = Verdict.PARTIAL;
        else if ("completa".equals(status) && seen.length() >= 5 && !missing.isEmpty())
            v = none ? Verdict.COMPLETE : Verdict.PARTIAL;
        return new Result(v, seen, missing);
    }
}
