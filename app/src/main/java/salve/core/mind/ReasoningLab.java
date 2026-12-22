package salve.core.mind;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import salve.core.autonomy.VerifiedStrategyPolicy;
import salve.core.autonomy.ToolProgram;
import salve.core.text.FastText;

/**
 * Un ensayo local emparejado por orden explícita. Solo recibe problemas sintéticos.
 * El verificador calcula la respuesta fuera del modelo. No se persisten textos ni rutas.
 */
public final class ReasoningLab {
    public enum Domain { LOGIC, MATH }
    enum Method {
        BASE("sin pista", ""),
        LOGIC("lógica", "Deduce la conclusión a partir de las premisas."),
        ANALOGY("analogía", "Usa un caso análogo más simple y traslada las relaciones."),
        SIMULATION("simulación", "Simula los cambios en el orden en que ocurren."),
        PARTS("descomposición", "Separa el problema en partes y combina los resultados."),
        TEST("experimentación", "Prueba candidatos y conserva el que cumple las condiciones."),
        CRITIC("revisión crítica", "Busca un contraejemplo y comprueba el resultado antes de contestar.");
        final String label, instruction;
        Method(String label, String instruction) { this.label = label; this.instruction = instruction; }
    }

    private static final Gson JSON = new Gson();
    private static final int WINDOW = 7, MAX_GROUPS = 12;
    private static final class Round {
        int number;
        boolean[] passed;
        int[] chars;
    }
    private static final class State {
        int schema = 1;
        Map<String, List<Round>> groups = new LinkedHashMap<>();
    }
    private final SelfModelJournal.Store store;
    private State state;
    private boolean running;
    public ReasoningLab(SelfModelJournal.Store store) {
        this.store = store;
        try {
            String raw = store.read();
            State saved = raw == null ? new State() : JSON.fromJson(raw, State.class);
            if (saved.schema != 1 || saved.groups.size() > MAX_GROUPS) return;
            for (List<Round> rounds : saved.groups.values()) {
                if (rounds.size() > WINDOW) return;
                int last = -1;
                for (Round r : rounds) {
                    if (r.number <= last || r.number > 10000 || r.passed.length != Method.values().length
                            || r.chars.length != r.passed.length) return;
                    for (int n : r.chars) if (n < 1 || n > 1000) return;
                    last = r.number;
                }
            }
            state = saved;
        } catch (Exception unreadable) { state = null; }
    }

    private static String fingerprint(String value) {
        JsonObject input = new JsonObject();
        input.addProperty("value", value);
        return ToolProgram.sha256(input);
    }

    private static String key(String model, Domain domain) {
        return domain.name() + ":" + fingerprint(model);
    }
    private List<Round> history(String key) {
        return state.groups.getOrDefault(key, java.util.Collections.emptyList());
    }

    // Mismo enunciado, formato y modelo en cada brazo, incluido el control sin pista.
    static final class Problem {
        final String question, expected;
        Problem(String question, int expected) {
            this.question = question + " Responde exclusivamente con un número entero.";
            this.expected = Integer.toString(expected);
        }
    }
    static Problem problem(Domain domain, int n) {
        int a = 9 + n, b = 2 + n % 6, c = 1 + n % 4;
        if (domain == Domain.MATH) {
            switch (n % 3) {
                case 0: return new Problem("Hay " + b + " cajas de " + a + " fichas. Se retiran " + c + " fichas en total. ¿Cuántas quedan?", a*b-c);
                case 1: return new Problem("De " + a*b + " euros repartidos por igual entre " + b + " personas, cada una gasta " + c + ". ¿Cuánto conserva cada una?", a-c);
                default: return new Problem("Calcula (" + a + " + " + b + ") × " + c + ".", (a+b)*c);
            }
        }
        switch (n % 3) {
            case 0: return new Problem("Lía llegó en el puesto " + a + ". Sol llegó " + b + " puestos antes y Max uno antes que Sol. ¿En qué puesto llegó Max?", a-b-1);
            case 1: return new Problem("La ficha X vale " + a + ". Y vale " + b + " más que X. Z vale uno menos que Y. ¿Cuánto vale Z?", a+b-1);
            default: return new Problem("Hay " + a + " plazas en fila numeradas desde 1. ¿Qué número tiene la plaza que ocupa el lugar " + b + " desde la derecha?", a-b+1);
        }
    }

    public String compare(Domain domain, Supplier<String> active, MindGenerator model, BooleanSupplier cancel) {
        String engine = active.get();
        if (engine == null || engine.isEmpty()) return "Activa un modelo local antes de comparar.";
        String group = key(engine, domain);
        Round round = new Round();
        synchronized (this) {
            if (state == null) return "No puedo leer los ensayos. Conservé el archivo.";
            if (running) return "Ya hay una comparación en curso.";
            List<Round> old = history(group);
            round.number = old.isEmpty() ? 0 : old.get(old.size() - 1).number + 1;
            if (round.number > 10000) return "Se agotó el catálogo de pruebas.";
            running = true;
        }
        try {
            Problem item = problem(domain, round.number);
            Method[] methods = Method.values();
            round.passed = new boolean[methods.length];
            round.chars = new int[methods.length];
            for (int i = 0; i < methods.length; i++) {
                if (cancel.getAsBoolean() || !engine.equals(active.get())) return "Ensayo interrumpido, sin guardar.";
                int index = (round.number + i) % methods.length;
                Method m = methods[index];
                String prompt = (m == Method.BASE ? "" : m.instruction + " ") + item.question;
                String answer = model.generate(prompt);
                if (answer == null || answer.trim().isEmpty()) return "Respuesta vacía. Descarté el ensayo incompleto.";
                round.passed[index] = item.expected.equals(answer.trim());
                round.chars[index] = prompt.length();
            }
            synchronized (this) {
                if (cancel.getAsBoolean() || !engine.equals(active.get())) return "Ensayo interrumpido, sin guardar.";
                State next = new State();
                next.groups.putAll(state.groups);
                List<Round> rows = new ArrayList<>(history(group));
                rows.add(round);
                if (rows.size() > WINDOW) rows.remove(0);
                next.groups.remove(group);
                next.groups.put(group, rows);
                if (next.groups.size() > MAX_GROUPS) next.groups.remove(next.groups.keySet().iterator().next());
                store.write(JSON.toJson(next));
                state = next;
                return describe(domain, rows);
            }
        } catch (Exception failure) {
            return "No pude completar y guardar la comparación local. Conservé los resultados anteriores.";
        } finally { synchronized (this) { running = false; } }
    }

    /** Una pista opcional debe acertar todos los casos y recuperar al menos dos fallos del control. */
    private static Method winner(List<Round> rows) {
        if (rows.size() < VerifiedStrategyPolicy.MIN_PAIRED_PROBLEMS) return Method.BASE;
        Method best = Method.BASE;
        for (Method m : Method.values()) {
            int recovered = 0;
            boolean clean = true;
            for (Round r : rows) {
                if (!r.passed[m.ordinal()]) clean = false;
                else if (!r.passed[0]) recovered++;
            }
            if (clean && recovered >= 2 && (best == Method.BASE || m.instruction.length() < best.instruction.length())) best = m;
        }
        return best;
    }

    /** Ablación de cada pista. Coste medido en caracteres enviados, nunca en supuestos tiempos o tokens. */
    private static String simplification(Domain domain, List<Round> rows) {
        VerifiedStrategyPolicy policy = new VerifiedStrategyPolicy();
        for (Round r : rows) {
            String id = fingerprint(problem(domain, r.number).question);
            for (Method m : Method.values())
                policy.observe(domain.name(), id, id, m.name(), r.passed[m.ordinal()], r.chars[m.ordinal()]);
        }
        for (Method m : Method.values()) {
            if (m == Method.BASE) continue;
            VerifiedStrategyPolicy.Evidence e = policy.compare(domain.name(), m.name(), Method.BASE.name());
            if (e.eligible) return "Se puede omitir la pista de " + m.label + " en estos ejemplos. "
                    + e.pairedProblems + " pares correctos, " + (e.incumbentOperations - e.candidateOperations)
                    + " caracteres menos en total.";
        }
        return "Sin propuesta de simplificación.";
    }

    private static String describe(Domain domain, List<Round> rows) {
        StringBuilder out = new StringBuilder(domain == Domain.LOGIC ? "Lógica" : "Cálculo");
        if (rows.isEmpty()) return out + " sin ensayos.";
        out.append(" · ").append(rows.size()).append(" casos emparejados.");
        for (Method m : Method.values()) {
            int correct = 0;
            for (Round r : rows) if (r.passed[m.ordinal()]) correct++;
            out.append("\n").append(m.label).append(" ").append(correct).append("/").append(rows.size());
        }
        return out + "\nSelección provisional · " + winner(rows).label + ". "
                + (rows.size() < VerifiedStrategyPolicy.MIN_PAIRED_PROBLEMS
                ? "Repite la orden hasta completar al menos tres casos distintos." : simplification(domain, rows));
    }

    public synchronized String report(String engine) {
        if (state == null) return "Ensayos no disponibles.";
        if (engine == null || engine.isEmpty()) return "No hay modelo local activo.";
        return describe(Domain.LOGIC, history(key(engine, Domain.LOGIC))) + "\n"
                + describe(Domain.MATH, history(key(engine, Domain.MATH)));
    }

    public synchronized String reset(String engine) {
        if (state == null || engine == null || engine.isEmpty() || running) return "No pude restablecer las estrategias ahora.";
        State next = new State();
        next.groups.putAll(state.groups);
        for (Domain d : Domain.values()) next.groups.remove(key(engine, d));
        try { store.write(JSON.toJson(next)); }
        catch (Exception failure) { return "No pude guardar el cambio."; }
        state = next;
        return "Restablecí las estrategias del modelo local activo. Conservé la historia personal.";
    }

    public synchronized String hint(String engine, String input) {
        if (state == null || engine == null || input == null) return "";
        String t = " " + FastText.foldWords(input) + " ";
        Domain domain;
        if (t.contains(" calcula ") || t.contains(" cuanto es ") || t.contains(" resuelve la operacion ")) domain = Domain.MATH;
        else if (t.contains(" problema de logica ") || t.contains(" acertijo ") || t.contains(" deduce ")) domain = Domain.LOGIC;
        else return "";
        Method chosen = winner(history(key(engine, domain)));
        return chosen == Method.BASE ? "" : "\nPista opcional para este problema: " + chosen.instruction + "\n";
    }
}
