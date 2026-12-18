package salve.core.agent;

import java.math.BigInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Strict, bounded arithmetic task from the user's literal request.
 * A model cannot broaden the expression or choose new operands in a tool call.
 */
public final class AgentArithmeticTask {
    private static final String PREFIX = "(?iu)^\\s*¿?\\s*(?:calcula|cu[aá]nto\\s+es)\\s+";
    private static final String NUMBER = "([+-]?[0-9]{1,7})";
    private static final String OP = "\\s*([+*×-])\\s*";
    private static final String END = "\\s*\\??\\s*$";
    private static final Pattern SIMPLE = Pattern.compile(PREFIX + NUMBER + OP + NUMBER + END);
    private static final Pattern LEFT = Pattern.compile(
            PREFIX + "\\(\\s*" + NUMBER + OP + NUMBER + "\\s*\\)" + OP + NUMBER + END);
    private static final Pattern RIGHT = Pattern.compile(
            PREFIX + NUMBER + OP + "\\(\\s*" + NUMBER + OP + NUMBER + "\\s*\\)" + END);
    private static final Pattern ANSWER = Pattern.compile(
            "(?iu)^\\s*(?:(?:el\\s+resultado\\s+es|resultado:|es)\\s*)?"
                    + "([+-]?[0-9]{1,19})\\.?\\s*$");
    public final long first, second;
    public final char operator;
    private final long third;
    private final char nextOperator;
    private final boolean groupedRight;

    private AgentArithmeticTask(long first, char operator, long second,
                                char nextOperator, long third, boolean groupedRight) {
        this.first = first;
        this.operator = normalize(operator);
        this.second = second;
        this.nextOperator = normalize(nextOperator);
        this.third = third;
        this.groupedRight = groupedRight;
    }

    public static AgentArithmeticTask parse(String goal) {
        if (goal == null || goal.length() > 96) return null;
        try {
            Matcher match = SIMPLE.matcher(goal);
            if (match.matches()) return new AgentArithmeticTask(
                    operand(match, 1), match.group(2).charAt(0), operand(match, 3), '\0', 0, false);
            match = LEFT.matcher(goal);
            boolean right = !match.matches();
            if (right) {
                match = RIGHT.matcher(goal);
                if (!match.matches()) return null;
            }
            return new AgentArithmeticTask(operand(match, 1), match.group(2).charAt(0),
                    operand(match, 3), match.group(4).charAt(0), operand(match, 5), right);
        } catch (NumberFormatException invalid) { return null; }
    }

    private static long operand(Matcher match, int group) {
        long value = Long.parseLong(match.group(group));
        if (Math.abs(value) > 1_000_000L) throw new NumberFormatException("Operando fuera de rango");
        return value;
    }

    private static char normalize(char operator) { return operator == '×' ? '*' : operator; }

    /** The local executor uses Java checked arithmetic. */
    public long calculateLocally() {
        if (nextOperator == '\0') return checked(operator, first, second);
        if (groupedRight) return checked(operator, first, checked(nextOperator, second, third));
        return checked(nextOperator, checked(operator, first, second), third);
    }

    private static long checked(char op, long a, long b) {
        switch (op) {
            case '+': return Math.addExact(a, b);
            case '-': return Math.subtractExact(a, b);
            case '*': return Math.multiplyExact(a, b);
            default: throw new IllegalArgumentException("Operador no admitido");
        }
    }

    /** Independent oracle: mathematically exact BigInteger arithmetic. */
    public BigInteger referenceResult() {
        BigInteger a = BigInteger.valueOf(first), b = BigInteger.valueOf(second);
        if (nextOperator == '\0') return exact(operator, a, b);
        BigInteger c = BigInteger.valueOf(third);
        if (groupedRight) return exact(operator, a, exact(nextOperator, b, c));
        return exact(nextOperator, exact(operator, a, b), c);
    }

    private static BigInteger exact(char op, BigInteger a, BigInteger b) {
        switch (op) {
            case '+': return a.add(b);
            case '-': return a.subtract(b);
            case '*': return a.multiply(b);
            default: throw new IllegalArgumentException("Operador no admitido");
        }
    }

    /** The LLM must give a single machine-checkable value, not an explanation. */
    public boolean matchesAnswer(String text) {
        if (text == null || text.length() > 96) return false;
        Matcher match = ANSWER.matcher(text);
        if (!match.matches()) return false;
        try { return referenceResult().equals(new BigInteger(match.group(1))); }
        catch (NumberFormatException invalid) { return false; }
    }
}
