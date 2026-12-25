package salve.core.reasoning;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import salve.core.text.FastText;

/**
 * Cálculo exacto en lenguaje natural: «cuánto es 17% de 2.340», «(3 + 4) por 12 entre 7»,
 * «raíz cuadrada de 2», «2 elevado a 10». Es el «razonamiento con programa» (PAL / razonamiento
 * con herramientas): el modelo pequeño no hace la cuenta; la hace Java y el modelo la explica.
 *
 * <p>Seguro por diseño: si queda una sola palabra que no entiende, devuelve null en vez de adivinar.
 * Sin red, sin eval, sin reflexión: un analizador descendente recursivo con BigDecimal.</p>
 */
public final class ExactCalculator {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[1-9][0-9]{0,2}(?:\\.[0-9]{3})+(?:,[0-9]+)?");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("[1-9][0-9]{0,2}(?:,[0-9]{3})+(?:\\.[0-9]+)?");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("[0-9]+(?:\\.[0-9]+)?");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile("(?<=[0-9])\\s*x\\s*(?=[0-9(])");
    private static final java.util.regex.Pattern REGEX_5 = java.util.regex.Pattern.compile("\\bpor ciento\\b");
    private static final java.util.regex.Pattern REGEX_6 = java.util.regex.Pattern.compile("%\\s*(?:de|del)\\b");
    private static final java.util.regex.Pattern REGEX_7 = java.util.regex.Pattern.compile("\\bel\\s+(?=[0-9])");
    private static final java.util.regex.Pattern REGEX_8 = java.util.regex.Pattern.compile("\\braiz cuadrada (?:de|del)\\b");
    private static final java.util.regex.Pattern REGEX_9 = java.util.regex.Pattern.compile("\\braiz de\\b");
    private static final java.util.regex.Pattern REGEX_10 = java.util.regex.Pattern.compile("\\bal cuadrado\\b");
    private static final java.util.regex.Pattern REGEX_11 = java.util.regex.Pattern.compile("\\bal cubo\\b");
    private static final java.util.regex.Pattern REGEX_12 = java.util.regex.Pattern.compile("\\belevado (?:a|al)(?: la)?\\b");
    private static final java.util.regex.Pattern REGEX_13 = java.util.regex.Pattern.compile("\\b(?:multiplicado por|por)\\b");
    private static final java.util.regex.Pattern REGEX_14 = java.util.regex.Pattern.compile("\\b(?:dividido (?:entre|por|para)|entre)\\b");
    private static final java.util.regex.Pattern REGEX_15 = java.util.regex.Pattern.compile("\\bmas\\b");
    private static final java.util.regex.Pattern REGEX_16 = java.util.regex.Pattern.compile("\\bmenos\\b");
    private static final java.util.regex.Pattern REGEX_17 = java.util.regex.Pattern.compile("\\babre parentesis\\b");
    private static final java.util.regex.Pattern REGEX_18 = java.util.regex.Pattern.compile("\\bcierra parentesis\\b");

    private static final MathContext MC = MathContext.DECIMAL64;
    private static final int MAX_INPUT = 160, MAX_TOKENS = 64, MAX_POW = 400, MAX_SCALE = 4096;

    private ExactCalculator() { }

    /** Resultado de una expresión ya extraída; {@link #expression} es la forma canónica española («17%*2340»). */
    public static final class Result {
        public final String expression;
        public final BigDecimal value;
        public final boolean approximate;
        Result(String expression, BigDecimal value, boolean approximate) {
            this.expression = expression;
            this.value = value;
            this.approximate = approximate || displayedValue(value).compareTo(value) != 0;
        }

        /** Formato español: coma decimal, hasta 10 decimales en formato ordinario; notación científica para valores extremos. */
        public String spanish() { return format(value); }
    }

    /** Evalúa una expresión en español o con símbolos; null si no es una cuenta clara. */
    public static Result evaluate(String text) {
        if (text == null) return null;
        String t = text.trim();
        if (t.isEmpty() || t.length() > MAX_INPUT) return null;
        try {
            List<String> tokens = tokenize(words(t));
            if (tokens == null || tokens.isEmpty() || tokens.size() > MAX_TOKENS) return null;
            int numbers = 0, ops = 0;
            for (String k : tokens) {
                if (Character.isDigit(k.charAt(0))) numbers++;
                else if ("+-*/^%".contains(k) || k.equals("sqrt")) ops++;
            }
            if (numbers == 0 || ops == 0) return null; // «7» solo no es una cuenta
            Parser p = new Parser(tokens);
            BigDecimal v = checked(p.expression());
            if (p.pos != tokens.size()) return null;
            BigDecimal rounded = v.round(MC);
            return new Result(String.join("", tokens).replace('.', ','), rounded,
                    p.approximate || rounded.compareTo(v) != 0);
        } catch (ArithmeticException | IllegalStateException | NumberFormatException invalid) {
            return null;
        }
    }

    /** «2.340» (miles) → 2340; «2,5» → 2.5; «1.5» → 1.5. */
    public static BigDecimal parseNumber(String raw) {
        String s = raw.trim();
        if (REGEX_1.matcher(s).matches()) s = s.replace(".", "").replace(',', '.');
        else if (REGEX_2.matcher(s).matches() && s.indexOf('.') >= 0) s = s.replace(",", "");
        else s = s.replace(',', '.');
        if (!REGEX_3.matcher(s).matches()) throw new NumberFormatException(raw);
        return new BigDecimal(s);
    }

    /** Bound every intermediate to prevent pathological scale growth from nested powers. */
    private static BigDecimal checked(BigDecimal value) {
        if (Math.abs((long) value.scale()) > MAX_SCALE
                || Math.abs((long) value.precision() - value.scale()) > MAX_SCALE)
            throw new ArithmeticException("número fuera de rango");
        return value;
    }

    private static boolean scientific(BigDecimal value) {
        if (value.signum() == 0) return false;
        long adjustedExponent = (long) value.precision() - value.scale() - 1;
        return adjustedExponent < -10 || adjustedExponent >= 21;
    }

    private static BigDecimal displayedValue(BigDecimal value) {
        if (scientific(value)) return value.round(MC).stripTrailingZeros();
        return value.setScale(Math.min(10, Math.max(0, value.scale())), RoundingMode.HALF_EVEN).stripTrailingZeros();
    }

    public static String format(BigDecimal value) {
        if (value.signum() == 0) return "0";
        BigDecimal v = displayedValue(value);
        String rendered = scientific(value) ? v.toString() : v.toPlainString();
        return rendered.replace('.', ',');
    }

    // ── Palabras → símbolos ─────────────────────────────────────────────

    static String words(String text) {
        String t = FastText.stripMarks(Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD));
        t = t.replace('×', '*').replace('·', '*').replace('÷', '/').replace('−', '-').replace('—', '-');
        t = REGEX_4.matcher(t).replaceAll("*");
        t = REGEX_5.matcher(t).replaceAll("%");
        t = REGEX_6.matcher(t).replaceAll("%*");
        t = REGEX_7.matcher(t).replaceAll("");
        t = REGEX_8.matcher(t).replaceAll(" sqrt ");
        t = REGEX_9.matcher(t).replaceAll(" sqrt ");
        t = REGEX_11.matcher(REGEX_10.matcher(t).replaceAll("^2")).replaceAll("^3");
        t = REGEX_12.matcher(t).replaceAll("^");
        t = REGEX_13.matcher(t).replaceAll("*");
        t = REGEX_14.matcher(t).replaceAll("/");
        t = REGEX_16.matcher(REGEX_15.matcher(t).replaceAll("+")).replaceAll("-");
        t = REGEX_18.matcher(REGEX_17.matcher(t).replaceAll("(")).replaceAll(")");
        return t;
    }

    static List<String> tokenize(String t) {
        List<String> out = new ArrayList<>();
        int i = 0;
        while (i < t.length()) {
            char c = t.charAt(i);
            if (Character.isWhitespace(c)) { i++; continue; }
            if (Character.isDigit(c)) {
                int j = i;
                while (j < t.length() && (Character.isDigit(t.charAt(j))
                        || ((t.charAt(j) == '.' || t.charAt(j) == ',') && j + 1 < t.length() && Character.isDigit(t.charAt(j + 1))))) j++;
                out.add(parseNumber(t.substring(i, j)).toPlainString());
                i = j;
                continue;
            }
            if ("+-*/^()%".indexOf(c) >= 0) {
                out.add(String.valueOf(c));
                i++;
                continue;
            }
            if (t.startsWith("sqrt", i)) { out.add("sqrt"); i += 4; continue; }
            return null; // palabra desconocida: no se adivina
        }
        // El porcentaje es un operador posfijo; no se expande como una división de nivel término.
        return out;
    }

    // ── Analizador ─────────────────────────────────────────────────────

    private static final class Parser {
        final List<String> k;
        int pos;
        boolean approximate;
        // Preserve exact bounded integer/decimal intermediates, so cancellation does
        // not lose small differences to an early DECIMAL64 rounding. The final result
        // and nonterminating operations keep the existing precision and scale guards.
        BigDecimal bounded(BigDecimal exact) {
            return checked(exact);
        }
        Parser(List<String> tokens) { this.k = tokens; }

        String peek() { return pos < k.size() ? k.get(pos) : null; }
        boolean eat(String s) { if (s.equals(peek())) { pos++; return true; } return false; }

        BigDecimal expression() {
            BigDecimal v = term();
            while (true) {
                if (eat("+")) v = bounded(v.add(term()));
                else if (eat("-")) v = bounded(v.subtract(term()));
                else return v;
            }
        }

        BigDecimal term() {
            BigDecimal v = unary();
            while (true) {
                if (eat("*")) v = bounded(v.multiply(unary()));
                else if (eat("/")) {
                    BigDecimal d = unary();
                    if (d.signum() == 0) throw new ArithmeticException("división por cero");
                    BigDecimal divided = checked(v.divide(d, MC));
                    if (divided.multiply(d).compareTo(v) != 0) approximate = true;
                    v = divided;
                } else return v;
            }
        }

        BigDecimal unary() {
            if (eat("-")) return unary().negate();
            if (eat("+")) return unary();
            return power();
        }

        BigDecimal power() {
            BigDecimal base = primary();
            if (eat("%")) base = checked(base.movePointLeft(2));
            if (eat("^")) {
                BigDecimal exp = unary(); // derecha: 2^3^2 = 2^9
                if (exp.stripTrailingZeros().scale() > 0 || exp.signum() < 0
                        || exp.abs().multiply(BigDecimal.valueOf(base.precision())).compareTo(BigDecimal.valueOf(MC.getPrecision())) > 0)
                    approximate = true;
                return checked(pow(base, exp));
            }
            return base;
        }

        BigDecimal primary() {
            String t = peek();
            if (t == null) throw new IllegalStateException("falta un número");
            if (eat("(")) {
                BigDecimal v = expression();
                if (!eat(")")) throw new IllegalStateException("falta cerrar paréntesis");
                return v;
            }
            if (eat("sqrt")) {
                BigDecimal v = power();
                if (v.signum() < 0) throw new ArithmeticException("raíz de negativo");
                BigDecimal root = checked(sqrt(v));
                if (root.multiply(root).compareTo(v) != 0) approximate = true;
                return root;
            }
            if (Character.isDigit(t.charAt(0))) { pos++; return new BigDecimal(t); }
            throw new IllegalStateException("símbolo inesperado " + t);
        }
    }

    static BigDecimal pow(BigDecimal base, BigDecimal exp) {
        if (exp.abs().compareTo(BigDecimal.valueOf(MAX_POW)) > 0)
            throw new ArithmeticException("potencia fuera de rango");
        if (exp.stripTrailingZeros().scale() <= 0) {
            int n = exp.intValueExact();
            if (n >= 0) return base.pow(n, MC);
            if (base.signum() == 0) throw new ArithmeticException("cero a potencia negativa");
            return BigDecimal.ONE.divide(base.pow(-n, MC), MC);
        }
        double r = Math.pow(base.doubleValue(), exp.doubleValue());
        if (Double.isNaN(r) || Double.isInfinite(r)
                || (r == 0.0 && base.signum() != 0)) throw new ArithmeticException("potencia fuera de rango");
        return new BigDecimal(r, MC);
    }

    /** Newton con BigDecimal (BigDecimal.sqrt solo existe desde Android 13). */
    static BigDecimal sqrt(BigDecimal v) {
        if (v.signum() == 0) return BigDecimal.ZERO;
        // Scale the seed to [1,100) so a nonzero value cannot underflow in double.
        int exponent = v.precision() - v.scale() - 1;
        int evenExponent = Math.floorDiv(exponent, 2) * 2;
        BigDecimal mantissa = v.scaleByPowerOfTen(-evenExponent);
        BigDecimal x = new BigDecimal(Math.sqrt(mantissa.doubleValue()), MC).scaleByPowerOfTen(evenExponent / 2);
        BigDecimal two = BigDecimal.valueOf(2);
        for (int i = 0; i < 6; i++) x = x.add(v.divide(x, MC), MC).divide(two, MC);
        return x;
    }
}
