package salve.core.reasoning;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * Las cuentas de la conversación se hacen con {@link ExactCalculator}, no con el modelo:
 * <ol>
 *   <li>Antes de generar: si Bryan pide una cuenta, el resultado exacto entra en el contexto.</li>
 *   <li>Al revisar el borrador: si falta el resultado o una igualdad «a op b = c» es falsa, se pide
 *       reescribir (verificación con herramienta, como en T1, Kang et al. 2025).</li>
 *   <li>Último recurso: si la reescritura sigue sin el número correcto, se entrega el resultado exacto.</li>
 * </ol>
 * Los modelos pequeños calculan peor de lo que parece y, sobre todo, no detectan sus propios errores
 * aritméticos («validation gap», Bertolazzi et al. 2025): por eso la comprobación es externa y determinista.
 */
public final class MathGrounding {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("^[¿¡\\s]+");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("[?!.\\s]+$");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("^(?:el resultado de|la cuenta|el)\\s+");

    private MathGrounding() { }

    private static final String RELATIVE = "(anteayer|antes de ayer|ayer|hoy|manana|pasado manana)";
    private static final Pattern WEEK = Pattern.compile("^si " + RELATIVE
            + " (?:fue|es|sera|era) (lunes|martes|miercoles|jueves|viernes|sabado|domingo),? "
            + "¿?que dia(?: de la semana)? (?:fue|es|sera|era) " + RELATIVE + "[?.]?$");

    private static int offset(String day) {
        switch (day) {
            case "anteayer": case "antes de ayer": return -2;
            case "ayer": return -1;
            case "manana": return 1;
            case "pasado manana": return 2;
            default: return 0;
        }
    }

    /** Relative calendar puzzles use only their own premise, never the device date. */
    public static String verifiedWeekday(String input) {
        if (input == null || input.length() > 160) return null;
        Matcher m = WEEK.matcher(FastText.foldWords(input));
        if (!m.matches()) return null;
        String[] days = {"lunes","martes","miércoles","jueves","viernes","sábado","domingo"};
        int anchor = 0;
        while (anchor < days.length && !FastText.fold(days[anchor]).equals(m.group(2))) anchor++;
        if (anchor == days.length) return null;
        int today = Math.floorMod(anchor - offset(m.group(1)),7);
        int target = Math.floorMod(today + offset(m.group(3)),7);
        if (Math.floorMod(today + offset(m.group(1)),7) != anchor) return null;
        return "Según la premisa, hoy es " + days[today] + ". El día que preguntas es " + days[target] + ".";
    }

    // Narrow grammar: two named goods, a total and one explicit price difference.
    private static final String ITEM = "(?:el|la|un|una) ([\\p{L}]{2,28})";
    private static final String PRICE = "(\\d{1,8}(?:[.,]\\d{1,2})?|un|dos) *(€|euros?|centimos?)";
    private static final Pattern PAIR = Pattern.compile("^" + ITEM + " y " + ITEM
            + " cuestan (?:juntos |juntas |en total )?" + PRICE
            + "(?: en total)?[.,;] (?:si )?" + ITEM + " cuesta " + PRICE
            + " mas que " + ITEM + "[.,;]? ¿?cuanto cuesta " + ITEM + "[?.]?$");
    private static BigDecimal money(String n, String unit) {
        BigDecimal value = new BigDecimal(n.equals("un") ? "1" : n.equals("dos") ? "2" : n.replace(',', '.'));
        return unit.startsWith("centimo") ? value.movePointLeft(2) : value;
    }
    private static String euros(BigDecimal value) {
        return value.setScale(2).toPlainString().replace('.', ',') + " €";
    }

    /** Return a proof only for a complete, unambiguous parse. Otherwise let the ordinary turn run. */
    public static String verifiedPair(String input) {
        if (input == null || input.length() > 350) return null;
        Matcher m = PAIR.matcher(FastText.foldWords(input));
        if (!m.matches()) return null;
        String high = m.group(5), low = m.group(8), target = m.group(9);
        if (high.equals(low) || !(target.equals(high) || target.equals(low))
                || !(high.equals(m.group(1)) && low.equals(m.group(2))
                || high.equals(m.group(2)) && low.equals(m.group(1)))) return null;
        BigDecimal total = money(m.group(3),m.group(4)), difference = money(m.group(6),m.group(7));
        BigDecimal small = total.subtract(difference).divide(BigDecimal.valueOf(2));
        BigDecimal large = small.add(difference);
        if (difference.signum() <= 0 || small.signum() < 0 || small.stripTrailingZeros().scale() > 2
                || large.stripTrailingZeros().scale() > 2
                || large.add(small).compareTo(total) != 0 || large.subtract(small).compareTo(difference) != 0) return null;
        return "Cuesta " + euros(target.equals(low) ? small : large)
                + ". Al restar la diferencia del total quedan dos importes iguales. ("
                + euros(total) + " − " + euros(difference) + ") ÷ 2 = " + euros(small)
                + ". Comprobación: " + euros(large) + " + " + euros(small) + " = " + euros(total)
                + " y " + euros(large) + " − " + euros(small) + " = " + euros(difference) + ".";
    }

    private static final Pattern CUE = Pattern.compile(
            "^(?:salve[,:]?\\s+)?(?:y\\s+)?(?:cuanto (?:es|son|da|sale|seria|serian)|calcula(?:me)?|calcular|resuelve|"
            + "dime cuanto (?:es|son|da)|cual es el resultado de|resultado de|haz la cuenta(?: de)?|opera)\\s*:?\\s+(.+)$");
    /** Una cuenta sin pregunta: «345*12», «2^10». Solo símbolos, para no confundir frases. */
    private static final Pattern BARE = Pattern.compile("^[0-9.,()\\s+\\-*/^x×÷%·−]+$");
    private static final String ANSWER_NUMBER = "-?[0-9]+(?:[.,][0-9]+)*(?:[eE][+-]?[0-9]{1,4})?";
    private static final Pattern EQUATION = Pattern.compile(
            "(?<![0-9.,])([+−\\-]?[0-9()]+(?:[.,0-9() +\\-×x*/÷^%·−]*))\\s*=\\s*(" + ANSWER_NUMBER + ")(?!(?:[0-9]|[.,][0-9]|[eE][+-]?[0-9]))");
    // Una sola afirmación; cualquier texto adicional requiere volver a la salida determinista.
    private static final Pattern SINGLE_ANSWER = Pattern.compile(
            "^(?:(?:es|son|da|sale|(?:el )?resultado(?: exacto)?(?: es)?[:]?)[ \\t]+)?("
            + ANSWER_NUMBER + ")(?: (?:euros?|€))?[.!]?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern SINGLE_EXPRESSION = Pattern.compile(
            "^(?:resultado(?: exacto)?[:]?\\s+)?(.+?)\\s*(?:=| es | son )\\s*("
            + ANSWER_NUMBER + ")(?: (?:euros?|€))?[.!]?$", Pattern.CASE_INSENSITIVE);

    /** La cuenta que pide Bryan en este mensaje, ya calculada; null si no pide ninguna. */
    public static ExactCalculator.Result requested(String input) {
        if (input == null || input.length() > 200 || input.indexOf('\n') >= 0) return null;
        String t = REGEX_2.matcher(REGEX_1.matcher(FastText.stripMarks(Normalizer.normalize(input.toLowerCase(Locale.ROOT), Normalizer.Form.NFD))).replaceFirst("")).replaceFirst("").trim();
        Matcher cue = CUE.matcher(t);
        String expr = cue.matches() ? cue.group(1) : BARE.matcher(t).matches() ? t : null;
        if (expr == null) return null;
        expr = REGEX_3.matcher(expr).replaceFirst("").trim();
        return ExactCalculator.evaluate(expr);
    }

    /** Bloque de contexto para el modelo; vacío si no hay cuenta. */
    public static String promptBlock(String input) {
        ExactCalculator.Result r = requested(input);
        if (r == null) return "";
        return " | CALCULO_VERIFICADO (hecho con calculadora, no lo rehagas): "
                + canonical(r)
                + " Da este resultado tal cual, sin otro número como respuesta.";
    }

    /** Corrección para la reescritura. Una mención no es una afirmación del resultado. */
    public static String problem(String input, String draft) {
        ExactCalculator.Result r = requested(input);
        if (r != null && !verifiedAnswer(r, draft))
            return "la respuesta verificada es: " + canonical(r)
                    + " Dila así, sin otra afirmación del resultado";
        if (draft == null || draft.trim().isEmpty()) return null;
        if (r != null) return null;
        String wrong = falseEquation(draft);
        return wrong == null ? null : "escribiste " + wrong + ", y es falso: corrige esa cuenta";
    }

    private static String canonical(ExactCalculator.Result r) {
        return r.approximate
                ? "Resultado aproximado: " + r.expression + " ≈ " + r.spanish() + "."
                : "Resultado exacto: " + r.expression + " = " + r.spanish() + ".";
    }

    /** Preserve only an unambiguous single result (or a fully matching equation).
     *  Anything else is generated anew from the verified value, not from prose. */
    public static String ensureResult(String input, String reply) {
        ExactCalculator.Result r = requested(input);
        if (r == null) return reply;
        return verifiedAnswer(r, reply) ? reply : canonical(r);
    }

    private static boolean verifiedAnswer(ExactCalculator.Result r, String text) {
        if (text == null) return false;
        String answer = text.trim();
        if (canonical(r).equals(answer)) return true;
        // A rounded result must carry its approximation label — use the canonical form.
        if (r.approximate) return false;
        Matcher single = SINGLE_ANSWER.matcher(answer);
        if (single.matches()) return equalsResult(single.group(1), r);
        Matcher equation = SINGLE_EXPRESSION.matcher(answer);
        if (!equation.matches()) return false;
        ExactCalculator.Result left = ExactCalculator.evaluate(equation.group(1));
        return left != null && left.expression.equals(r.expression) && equalsResult(equation.group(2), r);
    }

    private static BigDecimal answerNumber(String raw) {
        boolean negative = raw.startsWith("-");
        String unsigned = negative ? raw.substring(1) : raw;
        try {
            int e = Math.max(unsigned.indexOf('E'), unsigned.indexOf('e'));
            BigDecimal n = e >= 0
                    ? ExactCalculator.parseNumber(unsigned.substring(0, e)).scaleByPowerOfTen(Integer.parseInt(unsigned.substring(e+1)))
                    : ExactCalculator.parseNumber(unsigned);
            return negative ? n.negate() : n;
        } catch (NumberFormatException | ArithmeticException invalid) { return null; }
    }

    private static boolean equalsResult(String raw, ExactCalculator.Result result) {
        BigDecimal value = answerNumber(raw);
        return value != null && value.compareTo(result.value) == 0;
    }

    /** 397,8 cuenta como 397,80 y 0,33 como 0,3333…; 400 no cuenta como 397,8. */
    static boolean sameAsWritten(BigDecimal said, BigDecimal exact) {
        if (said.signum() == 0 && exact.signum() != 0) return false;
        int decimals = decimalsOf(said);
        // Redondear está bien con 2 o más decimales (0,33 por 0,333…); con menos, cambia la respuesta (397 no es 397,8).
        if (decimals < 2 && decimalsOf(exact) > decimals) return false;
        return exact.setScale(decimals, RoundingMode.HALF_UP).compareTo(said.setScale(decimals, RoundingMode.HALF_UP)) == 0;
    }

    private static int decimalsOf(BigDecimal v) { return Math.max(0, v.stripTrailingZeros().scale()); }

    /** Primera igualdad «a op b = c» falsa del borrador, o null. */
    static String falseEquation(String draft) {
        Matcher m = EQUATION.matcher(draft);
        while (m.find()) {
            ExactCalculator.Result r = ExactCalculator.evaluate(m.group(1));
            if (r == null) continue;
            BigDecimal said = answerNumber(m.group(2));
            if (said == null) continue;
            if (!sameAsWritten(said, r.value)) return m.group().trim() + " (es " + r.spanish() + ")";
        }
        return null;
    }
}
