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
    private static final Pattern BARE = Pattern.compile("^[0-9.,()\\s]+[-+*/^x×÷%][0-9.,()\\s+*/^x×÷%-]+$");
    private static final Pattern EQUATION = Pattern.compile(
            "(?<![0-9.,])([0-9]+(?:[.,][0-9]+)*)\\s*([-+×x*/÷])\\s*([0-9]+(?:[.,][0-9]+)*)\\s*=\\s*(-?[0-9]+(?:[.,][0-9]+)*)(?![0-9])");
    private static final Pattern NUMBER = Pattern.compile("-?[0-9]+(?:[.,][0-9]+)*");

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
        GroupedInventoryGrounding.MissingProof missing=GroupedInventoryGrounding.missing(input);
        if(missing!=null)return " | CALCULO_INDETERMINADO: "+missing.answer();
        GroupedInventoryGrounding.ScopeAmbiguity scope=GroupedInventoryGrounding.scopeAmbiguity(input);
        if(scope!=null)return " | CALCULO_INDETERMINADO: "+scope.answer();
        GroupedInventoryGrounding.Proof inventory=GroupedInventoryGrounding.parse(input);
        if(inventory!=null)return (inventory.perGroupRemoval ? " | CALCULO_EXACTO, retirada por grupo: " : " | CALCULO_EXACTO, grupos y retirada total: ")+inventory.answer();
        WeightedUnitGrounding.Proof weighted = WeightedUnitGrounding.parse(input);
        if (weighted != null) return " | CALCULO_EXACTO, valores vinculados al enunciado: " + weighted.answer();
        ExactCalculator.Result r = requested(input);
        if (r == null) return "";
        return " | CALCULO_EXACTO (hecho con calculadora, no lo rehagas ni lo redondees): "
                + r.expression + " = " + r.spanish()
                + ". Da este resultado tal cual y, si ayuda, explica en una frase cómo se obtiene.";
    }

    /** Corrección para la reescritura, o null si las cuentas del borrador están bien. */
    public static String problem(String input, String draft) {
        if (draft == null || draft.trim().isEmpty()) return null;
        GroupedInventoryGrounding.MissingProof missing=GroupedInventoryGrounding.missing(input);
        if(missing!=null && missing.claimsExactFinal(draft))return "No hay una cantidad retirada explícita; "+missing.answer();
        GroupedInventoryGrounding.Proof inventory=GroupedInventoryGrounding.parse(input);
        if(inventory!=null && (!mentions(draft,BigDecimal.valueOf(inventory.total))||inventory.contradicts(draft)||falseEquation(draft)!=null))
            return "usa el cálculo local de grupos y retirada: "+inventory.answer();
        WeightedUnitGrounding.Proof weighted=WeightedUnitGrounding.parse(input);
        if(weighted!=null && (!mentions(draft, BigDecimal.valueOf(weighted.total))
                || (weighted.missing>0 && !mentions(draft,BigDecimal.valueOf(weighted.missing)))))
            return "usa la comprobación local de valores y cantidades: " + weighted.answer();
        ExactCalculator.Result r = requested(input);
        if (r != null && !mentions(draft, r.value))
            return "el resultado exacto de " + r.expression + " es " + r.spanish()
                    + " (calculado): dilo así, sin otro número como resultado";
        String wrong = falseEquation(draft);
        return wrong == null ? null : "escribiste " + wrong + ", y es falso: corrige esa cuenta";
    }

    /** Local laboratory receipt: anonymous numerical evidence, no user text or personal labels.
     * A match in a draft is not proof of its full semantic correctness. */
    public static String weightedReceipt(String input, String modelDraft) {
        GroupedInventoryGrounding.MissingProof missing=GroupedInventoryGrounding.missing(input);
        if(missing!=null)return "Cantidad inicial comprobada: "+missing.expression()+" = "+missing.initial
                +"\nRetirada: desconocida\nTotal final: indeterminado"
                +(missing.claimsExactFinal(modelDraft)?"\nBorrador: afirmó un total exacto no derivable.":"")
                +"\nEntrega: comprobación local con ExactCalculator; no certifica el borrador.";
        GroupedInventoryGrounding.ScopeAmbiguity scope=GroupedInventoryGrounding.scopeAmbiguity(input);
        if(scope!=null)return scope.receipt();
        GroupedInventoryGrounding.Proof inventory=GroupedInventoryGrounding.parse(input);
        if(inventory!=null)return (inventory.perGroupRemoval ? "Grupos y retirada por grupo: " : "Grupos y retirada total: ")+inventory.expression()
                +"\nTotal comprobado: "+inventory.total
                +"\nBorrador: "+(inventory.contradicts(modelDraft) ? "no coincide: contradice explícitamente el total comprobado" : modelDraft!=null&&mentions(modelDraft,BigDecimal.valueOf(inventory.total))
                ?"contiene la cifra esperada (no prueba la explicación)":"no coincide con la cifra comprobada")
                +"\nEntrega: comprobación local con ExactCalculator; sólo números del ejercicio.";
        WeightedUnitGrounding.Proof p=WeightedUnitGrounding.parse(input);
        if(p==null) return null;
        boolean matching = modelDraft != null && mentions(modelDraft,BigDecimal.valueOf(p.total))
                && (p.missing==0 || mentions(modelDraft,BigDecimal.valueOf(p.missing)));
        return "Cantidades y valores vinculados: "+p.expression
                + "\nTotal comprobado: "+p.total+" puntos"
                + "\nUmbral: "+p.minimum+" puntos"
                + "\nPuntos faltantes: "+p.missing
                + "\nBorrador: "+(matching?"contiene las cifras esperadas (no prueba toda la explicación)":"no coincide con las cifras verificadas")
                + "\nEntrega: comprobación local con ExactCalculator; este recibo contiene solo cifras del ejercicio, no etiquetas ni recuerdos.";
    }

    /** Último recurso tras la reescritura: garantiza que el número correcto llega a Bryan. */
    public static String ensureResult(String input, String reply) {
        GroupedInventoryGrounding.MissingProof missing=GroupedInventoryGrounding.missing(input);
        if(missing!=null)return missing.answer();
        GroupedInventoryGrounding.ScopeAmbiguity scope=GroupedInventoryGrounding.scopeAmbiguity(input);
        if(scope!=null)return scope.answer();
        GroupedInventoryGrounding.Proof inventory=GroupedInventoryGrounding.parse(input);
        if(inventory!=null)return inventory.answer();
        WeightedUnitGrounding.Proof weighted=WeightedUnitGrounding.parse(input);
        if (weighted!=null) return weighted.answer(); // Native proof, never a model-invented total.
        ExactCalculator.Result r = requested(input);
        if (r == null || reply == null) return reply;
        if (mentions(reply, r.value) && falseEquation(reply) == null) return reply;
        return "Resultado exacto: " + r.expression + " = " + r.spanish() + ".";
    }

    /** ¿Aparece el valor en el texto, aunque sea redondeado a los decimales que escribió? */
    static boolean mentions(String text, BigDecimal value) {
        Matcher m = NUMBER.matcher(text);
        while (m.find()) {
            String raw = m.group();
            boolean negative = raw.startsWith("-");
            BigDecimal said;
            try { said = ExactCalculator.parseNumber(negative ? raw.substring(1) : raw); }
            catch (NumberFormatException skip) { continue; }
            if (negative) said = said.negate();
            if (sameAsWritten(said, value)) return true;
        }
        return false;
    }

    /** 397,8 cuenta como 397,80 y 0,33 como 0,3333…; 400 no cuenta como 397,8. */
    static boolean sameAsWritten(BigDecimal said, BigDecimal exact) {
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
            ExactCalculator.Result r = ExactCalculator.evaluate(m.group(1) + " " + m.group(2) + " " + m.group(3));
            if (r == null) continue;
            String rhs = m.group(4);
            boolean negative = rhs.startsWith("-");
            BigDecimal said;
            try { said = ExactCalculator.parseNumber(negative ? rhs.substring(1) : rhs); }
            catch (NumberFormatException skip) { continue; }
            if (negative) said = said.negate();
            if (!sameAsWritten(said, r.value)) return m.group().trim() + " (es " + r.spanish() + ")";
        }
        return null;
    }
}
