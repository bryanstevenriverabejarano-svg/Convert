package salve.core.autonomy;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonElement;
import java.util.Arrays;
import java.util.Random;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;

/**
 * Narrow need -> example generation -> train-only synthesis -> independent
 * benchmark pipeline. No LLM-selected permissions or model-generated labels.
 */
public final class InductiveSkillProposal {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("\\p{M}+");

    public enum Kind {
        SORT_UNIQUE_ODDS, SORT_UNIQUE_EVENS,
        SUM_ABSOLUTE_VALUES, COUNT_DISTINCT_EVENS, ROTATE_LEFT, ADJACENT_DELTA
    }
    private static final int[][] TRAIN = {
            {7,3,7,4,1,3,4}, {-1,2,-3,7,-1,7,2}, {9,8,3,9,2,-5,3,8},
            {7,7,-7,4,0,1}, {6,4,3,-9,3,0,1}, {-11,2,-11,5,5,3,3}
    };
    private static final int[][] HOLDOUT = {
            {101,-21,101,2,-5,-5,11}, {8,6,4,2,-2,0},
            {-1,7,7,5,-3,1}, {5,-5,9,1,9,4,2},
            {11,11,12,12,-4,-2,-4}, {0,2,4,7,9,9,-6,-6}
    };
    public static final int BENCHMARK_CASES = 96;
    private InductiveSkillProposal() { }

    public static Kind recognize(String need) {
        if (need == null) return null;
        String folded = REGEX_1.matcher(java.text.Normalizer.normalize(need.toLowerCase(java.util.Locale.ROOT),
                java.text.Normalizer.Form.NFD)).replaceAll("").trim();
        if (folded.equals("ordenar impares sin repetir")
                || folded.equals("ordena impares sin repetir")
                || folded.equals("ordena los numeros impares sin repetir"))
            return Kind.SORT_UNIQUE_ODDS;
        if (folded.equals("ordenar pares sin repetir")
                || folded.equals("ordena pares sin repetir")
                || folded.equals("ordena los numeros pares sin repetir"))
            return Kind.SORT_UNIQUE_EVENS;
        if (folded.equals("sumar valores absolutos")
                || folded.equals("suma los valores absolutos")
                || folded.equals("sumar los valores absolutos"))
            return Kind.SUM_ABSOLUTE_VALUES;
        if (folded.equals("contar pares distintos")
                || folded.equals("contar numeros pares sin repetir")
                || folded.equals("cuenta los pares distintos"))
            return Kind.COUNT_DISTINCT_EVENS;
        if (folded.equals("rotar lista a la izquierda")
                || folded.equals("rotar numeros a la izquierda"))
            return Kind.ROTATE_LEFT;
        if (folded.equals("diferencias consecutivas")
                || folded.equals("calcular diferencias consecutivas")
                || folded.equals("diferencias entre valores consecutivos"))
            return Kind.ADJACENT_DELTA;
        return null;
    }
    public static String skillName(Kind kind) {
        switch (kind) {
            case SORT_UNIQUE_ODDS: return "auto_odd_sorted";
            case SORT_UNIQUE_EVENS: return "auto_even_sorted";
            case SUM_ABSOLUTE_VALUES: return "auto_abs_sum";
            case COUNT_DISTINCT_EVENS: return "auto_distinct_even_count";
            case ROTATE_LEFT: return "auto_rotate_left";
            case ADJACENT_DELTA: return "auto_adjacent_delta";
            default: throw new IllegalArgumentException("Habilidad no disponible");
        }
    }
    private static JsonArray vector(int[] data) {
        JsonArray array = new JsonArray();
        for (int value : data) array.add(value);
        return array;
    }
    private static JsonArray expected(Kind kind, int[] data) {
        // Independent oracle owned by the evaluator, not the DSL under test.
        JsonArray result = new JsonArray();
        if (kind == Kind.ADJACENT_DELTA) {
            for (int i = 1; i < data.length; i++) {
                long delta = (long) data[i] - data[i - 1];
                if (Math.abs(delta) > 10000)
                    throw new IllegalArgumentException("Referencia fuera de rango");
                result.add((int) delta);
            }
            return result;
        }
        if (kind == Kind.ROTATE_LEFT) {
            for (int i = 1; i < data.length; i++) result.add(data[i]);
            if (data.length > 0) result.add(data[0]);
            return result;
        }
        if (kind == Kind.SUM_ABSOLUTE_VALUES) {
            long sum = 0;
            for (int value : data) sum += Math.abs((long) value);
            if (sum > 10000) throw new IllegalArgumentException("Suma de prueba fuera de rango");
            result.add((int) sum);
            return result;
        }
        TreeSet<Integer> sorted = new TreeSet<>();
        for (int value : data) {
            if (kind == Kind.COUNT_DISTINCT_EVENS) {
                if (value % 2 == 0) sorted.add(value);
            } else if ((value % 2 == 0) == (kind == Kind.SORT_UNIQUE_EVENS)) {
                sorted.add(value);
            }
        }
        if (kind == Kind.COUNT_DISTINCT_EVENS) {
            result.add(sorted.size());
            return result;
        }
        for (int value : sorted) result.add(value);
        return result;
    }
    private static JsonObject example(Kind kind, int[] data) {
        JsonObject obj = new JsonObject();
        obj.add("in", vector(data));
        obj.add("out", expected(kind, data));
        return obj;
    }
    public static JsonObject request(Kind kind) {
        if (kind == null) throw new IllegalArgumentException("Necesidad no admitida.");
        JsonObject request = new JsonObject();
        request.addProperty("name", skillName(kind));
        JsonArray train = new JsonArray(), holdout = new JsonArray();
        for (int[] data : TRAIN) train.add(example(kind, data));
        for (int[] data : HOLDOUT) holdout.add(example(kind, data));
        request.add("train", train);
        request.add("holdout", holdout);
        return request;
    }
    public static final class Evaluation {
        public final String skillName;
        public final JsonArray program;
        public final int candidateSuccesses, baselineSuccesses, total;
        public final int candidatesChecked;
        private Evaluation(String name, JsonArray program, int passed, int baseline, int tested) {
            this.skillName = name; this.program = program.deepCopy();
            candidateSuccesses = passed; baselineSuccesses = baseline;
            total = BENCHMARK_CASES; candidatesChecked = tested;
        }
        public boolean promotable() {
            return candidateSuccesses == total && candidateSuccesses >= baselineSuccesses + 10;
        }
    }
    public static Evaluation evaluate(InductiveSkillLab lab, Kind kind, BooleanSupplier stopped) throws Exception {
        if (lab == null || kind == null) throw new IllegalArgumentException("Laboratorio o objetivo ausente.");
        BooleanSupplier cancel = stopped == null ? () -> false : stopped;
        JsonObject result = lab.preview(request(kind), cancel);
        if (!"READY_FOR_APPROVAL".equals(result.get("status").getAsString()))
            throw new IllegalArgumentException("No pasó el examen reservado; no hay propuesta.");
        JsonArray program = result.getAsJsonArray("program");
        int correct = 0, baseline = 0;
        Random novel = new Random(0x51A1E7L + kind.ordinal());
        for (int i = 0; i < BENCHMARK_CASES; i++) {
            if (cancel.getAsBoolean()) throw new IllegalStateException("Aprendizaje cancelado");
            int[] numbers = new int[5 + novel.nextInt(14)];
            for (int j = 0; j < numbers.length; j++) numbers[j] = novel.nextInt(201) - 100;
            if (numbers.length > 7) numbers[numbers.length - 1] = numbers[0];
            JsonArray expected = expected(kind, numbers);
            if (InductiveSkillLab.simulate(program, vector(numbers)).equals(expected)) correct++;
            int[] naive = Arrays.copyOf(numbers, numbers.length);
            Arrays.sort(naive);
            if (vector(naive).equals(expected)) baseline++;
        }
        return new Evaluation(skillName(kind), program, correct, baseline,
                result.get("candidates_tested").getAsInt());
    }

    /** Execute the same frozen candidate after consent; never tune on benchmark. */
    public static JsonObject promote(InductiveSkillLab lab, Kind kind, JsonArray frozen,
                                    BooleanSupplier stopped) throws Exception {
        Evaluation check = evaluate(lab, kind, stopped);
        if (!check.promotable() || !check.program.equals(frozen))
            throw new IllegalArgumentException("La candidata cambió o no supera la línea base.");
        JsonObject persisted = lab.learn(request(kind), stopped);
        if (!persisted.get("certified").getAsBoolean()
                || !persisted.getAsJsonArray("program").equals(frozen))
            throw new IllegalStateException("La certificación guardada no coincide.");
        return persisted;
    }
}
