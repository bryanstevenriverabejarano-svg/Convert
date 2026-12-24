package salve.sketch;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Mirarse el dibujo como lo haría una persona: ¿se reconoce? y si no, ¿qué parte está peor? Con eso
 * rehace sólo esa parte (o, si falla la forma entera, cambia a una referencia más limpia) y vuelve a
 * mirar. Aquí sólo están el texto que se pide a su visión y la lectura de la respuesta; puro.
 */
public final class SelfCritique {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("^(no|nada|apenas)\\b.*");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("^(todo|toda|entero|entera|la forma|el dibujo|forma general|silueta)\\b.*");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("^(nada|ninguna|ninguno)\\b.*");

    private SelfCritique() { }

    /** Hasta cuántas vueltas de «mirar y corregir» hace. */
    public static final int MAX_ROUNDS = 2;

    public static final class Verdict {
        public final boolean recognized;
        /** False when there was no unambiguous assessment; cannot support a positive receipt. */
        public final boolean assessed;
        /** La parte que peor está (una de las pedidas), «todo» si es la forma entera, o null. */
        public final String worst;
        public final String why;
        Verdict(boolean recognized, String worst, String why, boolean assessed) { this.recognized = recognized; this.worst = worst; this.why = why; this.assessed = assessed; }
    }

    /** Nombre especial: lo que falla es la forma entera, no una parte. */
    public static final String WHOLE = "todo";

    public static String prompt(String subject, List<String> parts) {
        String what = VisualConcept.clip(subject, 40);
        return "Mira este dibujo de líneas. Debería ser «" + what + "»" + (parts.isEmpty() ? "" : ", con estas partes: "
                + String.join(", ", parts)) + ".\n¿Se reconoce como «" + what + "»? Si no, ¿qué está peor?\n"
                + "Responde SOLO con tres líneas:\nSE_RECONOCE: si o no\nPEOR: una de las partes, o «todo» si falla la forma entera, o «nada»\n"
                + "POR_QUE: en pocas palabras";
    }

    public static Verdict parse(String answer, List<String> parts) {
        if (answer == null || answer.length() > 32_000) return new Verdict(true, null, "", false);
        String recognizedLine = "", worstLine = "", why = "";
        boolean hasRecognized=false, hasWorst=false, hasWhy=false;
        for (String raw : answer.split("\\r?\\n")) {
            int colon=raw.indexOf(':');
            if (colon<0) continue;
            String field=SketchLibrary.normalize(raw.substring(0,colon).trim());
            // Only literal protocol field names, never a quoted sentence or embedded instruction.
            String label=raw.substring(0,colon).trim();
            if (!label.matches("[\\p{L}_ ]{1,32}")) continue;
            String value=SketchLibrary.normalize(raw.substring(colon+1));
            if (field.equals("se reconoce")) {
                if (hasRecognized) return new Verdict(true,null,"",false);
                hasRecognized=true; recognizedLine=value;
            } else if (field.equals("peor")) {
                if (hasWorst) return new Verdict(true,null,"",false);
                hasWorst=true; worstLine=value;
            } else if (field.equals("por que")) {
                if (hasWhy) return new Verdict(true,null,"",false);
                hasWhy=true; why=VisualConcept.clip(raw.substring(colon+1),120);
            }
        }
        // Sin respuesta clara, no se toca nada (mejor no estropear un dibujo que no sabe juzgar).
        if (!hasRecognized || !(recognizedLine.equals("si") || recognizedLine.equals("no")))
            return new Verdict(true,null,"",false);
        boolean recognized = recognizedLine.equals("si");
        String worst = null;
        if (!recognized) {
            String w = worstLine.trim();
            if (w.isEmpty() || REGEX_2.matcher(w).matches()) worst = WHOLE;
            else if (!REGEX_3.matcher(w).matches())
                for (String p : parts == null ? java.util.Collections.<String>emptyList() : parts) {
                    String k = PartPlan.key(p);
                    if (!k.isEmpty() && keyOfWorst(w).equals(k)) { if(worst!=null) return new Verdict(true,null,"",false); worst = p; }
                }
        }
        return new Verdict(recognized, worst, why, true);
    }

    private static String keyOfWorst(String value) { return PartPlan.key(value); }

    /** Las partes que tiene sentido nombrar (sin repetir y sin las genéricas del calco). */
    public static List<String> nameable(List<SketchLibrary.Part> parts, String subject) {
        List<String> out = new ArrayList<>();
        String main = SketchLibrary.normalize(subject);
        for (SketchLibrary.Part p : parts == null ? java.util.Collections.<SketchLibrary.Part>emptyList() : parts) {
            if (p == null) continue;
            String n = p.name == null ? "" : p.name.toLowerCase(Locale.ROOT).trim();
            String k = SketchLibrary.normalize(n);
            if (n.isEmpty() || k.equals(main) || k.equals("silueta") || k.equals("detalles") || k.equals("base") || out.contains(n)) continue;
            out.add(n);
            if (out.size() == 6) break;
        }
        return out;
    }
}
