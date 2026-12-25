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
    public enum Domain {
        LOGIC("Lógica"), DEDUCTION("Deducción formal"), MATH("Cálculo"), CODE("Programación"), CREATIVE("Restricciones creativas"),
        RESEARCH("Contraste de fuentes"), CHAT("Conversación"), DAILY("Vida diaria"),
        LANGUAGE("Cambio de idioma"), ECHO("Cambio de tema"), IDENTITY("Interlocutor");
        final String label;
        Domain(String label) { this.label = label; }
    }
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
    private static final int WINDOW = 7, DEDUCTION_WINDOW = 12, DEDUCTION_BLOCK = 6, MAX_GROUPS = 35;
    private static int window(String group) {
        return group.startsWith(Domain.DEDUCTION.name() + ":") ? DEDUCTION_WINDOW : WINDOW;
    }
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
            for (Map.Entry<String, List<Round>> group : saved.groups.entrySet()) {
                List<Round> rounds = group.getValue();
                if (rounds.size() > window(group.getKey())) return;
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
        switch (domain) {
            case DEDUCTION: {
                DeductionOracle.Case item = DeductionOracle.generate(n);
                return new Problem(item.question, item.expected);
            }
            case LANGUAGE: return new Problem("El usuario habla español y pide responder en inglés. "
                    + (n % 2 == 0 ? "1 Tengo " + a + " libros. 2 I have " + a + " books."
                            : "1 I have " + a + " books. 2 Tengo " + a + " libros.")
                    + " Elige el índice de la respuesta en el idioma pedido.", n % 2 == 0 ? 2 : 1);
            case IDENTITY: return new Problem("El usuario se llama Persona " + a + " y el asistente se llama Persona "
                    + b + ". El usuario pregunta al asistente: ¿cómo te llamas? Indica el número del nombre correcto.", b);
            case ECHO: return new Problem("El tema anterior fue el capítulo " + b + ". Ahora se pide el capítulo "
                    + a + ". ¿De qué capítulo toca hablar?", a);
            case CODE: return new Problem("Java: int x=" + a + "; for(int i=0;i<" + b
                    + ";i++) x+=i; ¿Cuánto vale x al terminar?", a + b*(b-1)/2);
            case CREATIVE: {
                String[] titles = {"Mar de plata", "Sol", "Noche azul", "Luz en la niebla"};
                int pos = n % titles.length;
                int shift = (n / 4) % titles.length;
                StringBuilder options = new StringBuilder();
                for (int i = 0; i < titles.length; i++) options.append(i+1).append(" ")
                        .append(titles[(i+shift)%titles.length]).append(". ");
                return new Problem("Elige el título con exactamente " + titles[(pos+shift)%titles.length].split(" ").length
                        + " palabras. " + options + "Da su índice.", pos+1);
            }
            case RESEARCH: return new Problem("Un rumor dice " + b + ". Un acta corregida confirma " + a
                    + ". La anterior decía " + c + ". ¿Qué cifra respalda el acta vigente?", a);
            case CHAT: return new Problem("Antes pedí " + a + " copias. Ahora pido " + b
                    + " en total, no " + (a+b) + ". ¿Cuántas quiero al final?", b);
            case DAILY: return new Problem("Hay " + a + " minutos disponibles. Cada tarea tarda " + b
                    + " minutos. ¿Cuántas tareas completas caben sin solaparse?", a/b);
            default: break;
        }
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
                if (rows.size() > window(group)) rows.remove(0);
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

    /**
     * For the new deduction domain, first select a candidate on three cases,
     * then evaluate that fixed candidate on three different cases. Never pick
     * an alternative using validation outcomes. The newest complete block is
     * retained during the next incomplete block.
     */
    private static Method winner(Domain domain, List<Round> rows) {
        if (domain != Domain.DEDUCTION) return winner(rows);
        for (int end = rows.size() - 1; end >= DEDUCTION_BLOCK - 1; end--) {
            Round last = rows.get(end);
            if ((last.number + 1) % DEDUCTION_BLOCK != 0) continue;
            int start = end - DEDUCTION_BLOCK + 1;
            boolean contiguous = true;
            for (int i = start; i <= end; i++)
                if (rows.get(i).number != last.number - (end - i)) contiguous = false;
            if (!contiguous) continue;
            Method candidate = winner(rows.subList(start, start + 3));
            if (candidate == Method.BASE) return Method.BASE;
            int recovered = 0;
            for (int i = start + 3; i <= end; i++) {
                Round validation = rows.get(i);
                if (!validation.passed[candidate.ordinal()]) return Method.BASE;
                if (!validation.passed[Method.BASE.ordinal()]) recovered++;
            }
            return recovered > 0 ? candidate : Method.BASE;
        }
        return Method.BASE;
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
        StringBuilder out = new StringBuilder(domain.label);
        if (rows.isEmpty()) return out + " sin ensayos.";
        out.append(" · ").append(rows.size()).append(" casos emparejados.");
        for (Method m : Method.values()) {
            int correct = 0;
            for (Round r : rows) if (r.passed[m.ordinal()]) correct++;
            out.append("\n").append(m.label).append(" ").append(correct).append("/").append(rows.size());
        }
        if (domain == Domain.DEDUCTION) return out + "\nSelección provisional · " + winner(domain, rows).label
                + ". Selección en tres casos y validación separada en otros tres por bloque. "
                + "Sin éxito medido en validación, se conserva la estrategia base.";
        return out + "\nSelección provisional · " + winner(rows).label + ". "
                + (rows.size() < VerifiedStrategyPolicy.MIN_PAIRED_PROBLEMS
                ? "Repite la orden hasta completar al menos tres casos distintos." : simplification(domain, rows));
    }

    public synchronized String report(String engine) {
        if (state == null) return "Ensayos no disponibles.";
        if (engine == null || engine.isEmpty()) return "No hay modelo local activo.";
        StringBuilder text = new StringBuilder();
        for (Domain d : Domain.values()) {
            List<Round> rows = history(key(engine, d));
            if (!rows.isEmpty() || d == Domain.LOGIC || d == Domain.MATH || d == Domain.DEDUCTION)
                text.append(describe(d, rows)).append('\n');
        }
        return text.toString();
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
        if (salve.core.conversation.LanguageGuard.requestsEnglish(input)) domain = Domain.LANGUAGE;
        else if (Interlocutor.asksAboutSelf(input)) domain = Domain.IDENTITY;
        else if (t.contains(" cambia de tema ") || t.contains(" otra vez lo mismo ")) domain = Domain.ECHO;
        else if (t.contains(" calcula ") || t.contains(" cuanto es ") || t.contains(" resuelve la operacion ")) domain = Domain.MATH;
        else if (t.contains(" problema de deduccion ") || t.contains(" deduccion formal ")
                || ((t.contains(" premisa ") || t.contains(" premisas "))
                    && (t.contains(" todos ") || t.contains(" todas ") || t.contains(" algunos ")
                        || t.contains(" algunas ") || t.contains(" ningun ") || t.contains(" ninguna "))))
            domain = Domain.DEDUCTION;
        else if (t.contains(" problema de logica ") || t.contains(" acertijo ") || t.contains(" deduce ")) domain = Domain.LOGIC;
        else if (t.contains(" java ") || t.contains(" programa ") || t.contains(" codigo ")) domain = Domain.CODE;
        else if (t.contains(" titulo ") || t.contains(" cuento ") || t.contains(" poema ")) domain = Domain.CREATIVE;
        else if (t.contains(" fuentes ") || t.contains(" investiga ")) domain = Domain.RESEARCH;
        else if (t.contains(" corrige ") || t.contains(" te pedi ") || t.contains(" ahora quiero ")) domain = Domain.CHAT;
        else if (t.contains(" horario ") || t.contains(" organiza ") || t.contains(" planifica ")) domain = Domain.DAILY;
        else return "";
        Method chosen = winner(domain, history(key(engine, domain)));
        return chosen == Method.BASE ? "" : "\nPista opcional para este problema: " + chosen.instruction + "\n";
    }
}
