package salve.core.cognition;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Two bounded, model-authored clauses after the local verifier has run.
 * Natural free prose cannot be certified in general: fail closed on anything
 * outside this small explanation language rather than accepting keywords.
 */
public final class SyntheticLogicExplanation {
    private static final int MAX_CHARS = 225;
    private static final String NOTES = "(?:las(?: dos)? notas|ambas notas|las dos proposiciones|ambas proposiciones)";
    private static final String INCOMPATIBLE = "(?:se contradicen|son incompatibles|son contradictorias|no pueden ser ambas ciertas|no pueden ser ambas verdaderas)";
    private static final String SCOPE = "(?:describen|hablan de|se refieren a) (?:la misma situacion|el mismo contexto) y (?:el mismo |al mismo )?momento";
    private static final Pattern OPPOSITE = Pattern.compile(
            NOTES + " " + INCOMPATIBLE + " si " + SCOPE
            + "|si " + NOTES + " " + SCOPE + ", " + INCOMPATIBLE
            + "|si " + NOTES + " " + SCOPE + ", " + NOTES + " " + INCOMPATIBLE
            + "|una nota afirma (?:una proposicion|la proposicion|la misma proposicion|p) y la otra (?:la niega|niega esa proposicion|niega p)"
            + "|" + NOTES + " (?:contienen afirmaciones opuestas|afirman y niegan lo mismo)");
    private static final Pattern DIFFERENT = Pattern.compile(
            NOTES + " (?:hablan de|se refieren a|describen|contienen) proposiciones (?:distintas|diferentes)(?:, por lo que no se demuestra una contradiccion directa)?"
            + "|las proposiciones son (?:distintas|diferentes)(?:, no se demuestra una contradiccion directa)?"
            + "|no se (?:demuestra|puede demostrar) una contradiccion directa entre las notas");
    private static final Pattern SAME = Pattern.compile(
            NOTES + " coinciden en (?:proposicion y polaridad|la misma proposicion y polaridad|contenido y polaridad|el mismo enunciado)"
            + "|" + NOTES + " tienen la misma proposicion y polaridad");
    private static final Pattern BOTH_AFFIRM = Pattern.compile(NOTES + " afirman la misma proposicion");
    private static final Pattern BOTH_NEGATE = Pattern.compile(NOTES + " niegan la misma proposicion");
    private static final Pattern LIMIT = Pattern.compile(
            "(?:compartir palabras|coincidir en palabras|que compartan palabras) no (?:demuestra|prueba|verifica) "
            + "(?:que ambas sean ciertas|que ambas sean verdaderas|que las notas sean ciertas|que las dos notas sean ciertas"
            + "|la verdad|la verdad de ninguna nota|que sean ciertas)"
            + "|no basta con compartir palabras para (?:dar ambas por ciertas|dar ambas por verdaderas|considerarlas ciertas)"
            + "|sin (?:mas )?(?:pruebas|evidencia|evidencias) no (?:sabemos|podemos saber|se puede saber) "
            + "(?:cual es cierta|si alguna es cierta|cuales son ciertas|si son ciertas|cual es verdadera)"
            + "|(?:necesitamos|hacen falta|faltan) (?:mas )?(?:pruebas|evidencia|evidencias) para "
            + "(?:determinar|saber|comprobar) (?:la verdad|cual es cierta|si alguna es cierta|si son ciertas|cual es verdadera)");

    private SyntheticLogicExplanation() { }

    /** The model gets symbols and evidence, not names, memories or a tool catalog. */
    public static String prompt(SyntheticContradictionCheck.Result checked) {
        if (checked == null) throw new IllegalArgumentException("Falta comparación verificada");
        return "Explica con tus propias palabras estos datos de un ejercicio ficticio. "
                + "Escribe exactamente dos frases breves terminadas en punto: la primera, la relación lógica de las dos notas y su condición si procede; "
                + "la segunda, el límite de lo que compartir palabras o tener pruebas permite concluir. "
                + "No inventes nombres, hechos ni verdad real; sin título, lista, JSON u otras acciones.\n"
                + "RECIBO VERIFICADO (datos): " + checked.receipt();
    }

    /** Native format constraint: two finite clauses, not the answer or relation. */
    public static String gbnf() {
        return "root ::= sentence \". \" sentence \".\"\n"
                + "sentence ::= letter (letter | \" \" | \",\"){1,109}\n"
                + "letter ::= [A-Za-zÁÉÍÓÚÜÑáéíóúüñ]\n";
    }

    private static String folded(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ").trim();
    }

    /** Return the original model wording only if both entire clauses check out. */
    public static String checkedText(SyntheticContradictionCheck.Result checked, String output) {
        if (checked == null || output == null || output.length() > MAX_CHARS) return null;
        String original = output.trim();
        if (!original.matches("[\\p{L} .,\\r\\n]+")
                || Pattern.compile("(?iu)(?<!\\p{L})sí(?!\\p{L})")
                        .matcher(Normalizer.normalize(original, Normalizer.Form.NFC)).find()) return null;
        String[] parts = folded(original).split("\\.", -1);
        if (parts.length != 3 || !parts[2].isEmpty()) return null;
        String relation = parts[0].trim(), limit = parts[1].trim();
        if (relation.length() > 110 || limit.length() > 110) return null;
        boolean relationValid;
        switch (checked.relation) {
            case OPPOSITE_POLARITY: relationValid = OPPOSITE.matcher(relation).matches(); break;
            case DIFFERENT_PROPOSITIONS: relationValid = DIFFERENT.matcher(relation).matches(); break;
            case SAME_POLARITY:
                relationValid = SAME.matcher(relation).matches()
                        || (checked.firstNegative ? BOTH_NEGATE : BOTH_AFFIRM).matcher(relation).matches();
                break;
            default: return null;
        }
        if (!relationValid || !LIMIT.matcher(limit).matches()) return null;
        return original;
    }
}
