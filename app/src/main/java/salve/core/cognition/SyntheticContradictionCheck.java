package salve.core.cognition;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bounded symbolic comparison for one explicit, fictional two-note exercise.
 * No memory, external sources, world facts or inference about unstated scope.
 */
public final class SyntheticContradictionCheck {
    public static final String TOOL = "logic.compare";
    public static final String DESCRIPTION =
            "{}: contrasta literalmente dos notas ficticias; devuelve las polaridades y su compatibilidad lógica, no cuál es cierta. Explica el recibo con tus palabras.";
    public enum Relation { OPPOSITE_POLARITY, SAME_POLARITY, DIFFERENT_PROPOSITIONS }

    // Only a complete, explicitly fictional question fits: unrelated requests,
    // recollections, multi-action prompts and general chat cannot open this tool.
    private static final Pattern FRAME = Pattern.compile(
            "^en un (?:ejemplo|caso) (?:ficticio|inventado|hipot[eé]tico)[,:]?\\s+"
            + "una nota (?:dice|afirma) que ([^.,;!?¿¡]{1,90}?)\\s*,?\\s+y "
            + "(?:la )?otra(?: nota)?(?: (?:dice|afirma))? que ([^.,;!?¿¡]{1,90})\\.\\s*"
            + "(?:comparten palabras\\.\\s*)?¿?(?:basta para dar ambas por ciertas"
            + "|pueden ser ambas ciertas|pueden ser ambas verdaderas|son ambas ciertas"
            + "|son ambas verdaderas|son compatibles|se contradicen)\\?\\s*"
            + "(?:explica(?:lo| la respuesta)?[.!]?)?$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern ATOM = Pattern.compile(
            "^([\\p{L}]{1,30}) (no )?(tiene|es|vive en|trabaja en|prefiere) "
            + "([\\p{L}]{1,30}(?: [\\p{L}]{1,30}){0,3})$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    // Decline rather than infer polarity/scope from temporal, quantified,
    // modal, composite or quoted language. This is not a general NLP parser.
    private static final Set<String> UNSUPPORTED = new HashSet<>(Arrays.asList(
            "no", "nunca", "jamás", "jamas", "sin", "ni", "si", "sí", "o", "y",
            "que", "cuando", "mientras", "aunque", "porque", "pero", "según", "segun",
            "de", "del", "con", "por", "para", "al", "como", "en",
            "todos", "todas", "todo", "toda", "cada", "algún", "algun", "alguna",
            "algunos", "algunas", "ningún", "ningun", "ninguna", "ninguno",
            "unos", "unas", "dos", "tres", "cuatro", "cinco", "varios", "varias",
            "más", "mas", "menos", "solo", "sólo", "sola", "únicamente", "unicamente",
            "casi", "quizá", "quizás", "quizas", "probablemente", "posiblemente",
            "supuestamente", "tal", "vez", "veces", "puede", "debe", "parece", "cree", "creía", "creia",
            "dice", "dijo", "afirma", "afirmó", "afirmo", "piensa",
            "hoy", "ayer", "mañana", "manana", "anteayer", "anoche", "ahora",
            "antes", "después", "despues", "luego", "entonces", "actualmente", "antiguamente",
            "recientemente", "todavía", "todavia", "aún", "aun", "ya", "siempre",
            "día", "dia", "días", "dias", "hora", "horas", "mes", "meses", "semana",
            "semanas", "año", "ano", "años", "anos", "pasado", "presente", "futuro",
            "lunes", "martes", "miércoles", "miercoles", "jueves", "viernes", "sábado", "sabado", "domingo",
            "enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre",
            "octubre", "noviembre", "diciembre"));

    private static final Set<String> UNSUPPORTED_SUBJECT = new HashSet<>(Arrays.asList(
            "yo", "tú", "tu", "él", "el", "ella", "ellos", "ellas", "nosotros", "nosotras",
            "usted", "ustedes", "alguien", "nadie", "un", "una", "la", "los", "las"));

    private static final class Atom {
        final String subject, predicate, object;
        final boolean negative;
        Atom(String subject, String predicate, String object, boolean negative) {
            this.subject = subject; this.predicate = predicate;
            this.object = object; this.negative = negative;
        }
        boolean sameProposition(Atom other) {
            return subject.equals(other.subject) && predicate.equals(other.predicate)
                    && object.equals(other.object);
        }
    }

    public static final class Result {
        public final Relation relation;
        public final boolean firstNegative, secondNegative;
        private Result(Relation relation, boolean firstNegative, boolean secondNegative) {
            this.relation = relation;
            this.firstNegative = firstNegative;
            this.secondNegative = secondNegative;
        }
        /** Controller-owned evidence contains symbols only, never raw notes. */
        public String receipt() {
            String first = firstNegative ? "¬P" : "P";
            String variable = relation == Relation.DIFFERENT_PROPOSITIONS ? "Q" : "P";
            String second = (secondNegative ? "¬" : "") + variable;
            String conclusion;
            switch (relation) {
                case OPPOSITE_POLARITY:
                    conclusion = "Incompatibles si describen la misma situación y momento: una afirma P y otra niega P.";
                    break;
                case SAME_POLARITY:
                    conclusion = "Coinciden en proposición y polaridad; eso no demuestra que sean ciertas.";
                    break;
                default:
                    conclusion = "Proposiciones distintas: no se demuestra una contradicción directa ni su compatibilidad real.";
            }
            return "Comprobación lógica del controlador (ejemplo ficticio): nota 1 = " + first
                    + "; nota 2 = " + second + ". " + conclusion
                    + " Compartir palabras no verifica ninguna nota; faltan pruebas para determinar la verdad.";
        }
    }

    private SyntheticContradictionCheck() { }

    private static String normalize(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFC)
                .toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }
    private static Atom atom(String text) {
        Matcher m = ATOM.matcher(text);
        if (!m.matches() || UNSUPPORTED.contains(m.group(1))
                || UNSUPPORTED_SUBJECT.contains(m.group(1))) return null;
        String subject = m.group(1), predicate = m.group(3), object = m.group(4);
        for (String token : object.split(" ")) if (UNSUPPORTED.contains(token)) return null;
        // Singular indefinite possession in Spanish: "tiene una X" and
        // "no tiene X" refer to the same existential possession proposition.
        // Do not strip articles for other predicates, or definite articles.
        if ("tiene".equals(predicate)) object = object.replaceFirst("^(?:un|una) ", "");
        if (object.isEmpty() || object.matches("(?:un|una|el|la|los|las)")) return null;
        return new Atom(subject, predicate, object, m.group(2) != null);
    }

    /** null means unsupported/ambiguous, not true or false. */
    public static Result check(String input) {
        if (input == null || input.length() > 350) return null;
        Matcher frame = FRAME.matcher(normalize(input));
        if (!frame.matches()) return null;
        Atom first = atom(frame.group(1).trim()), second = atom(frame.group(2).trim());
        if (first == null || second == null) return null;
        Relation relation = !first.sameProposition(second) ? Relation.DIFFERENT_PROPOSITIONS
                : first.negative == second.negative ? Relation.SAME_POLARITY : Relation.OPPOSITE_POLARITY;
        return new Result(relation, first.negative, second.negative);
    }

    public static boolean offered(String input) { return check(input) != null; }

    /** Re-check the actual user turn at dispatch, not model-proposed facts. */
    public static String verifiedReceipt(String input) {
        Result result = check(input);
        if (result == null) throw new IllegalArgumentException("Comparación ficticia no admitida o ambigua.");
        return result.receipt();
    }
}
