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
        LOGIC("Lógica"), MATH("Cálculo"), CODE("Programación"), CREATIVE("Restricciones creativas"),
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
    private static final int WINDOW = 7, MAX_GROUPS = 35;
    private static final class Round {
        int number;
        String origin; // optional exact digest of archived chess evidence
        String nominated; // method proposed by the local model before seeing test results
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
            for (Map.Entry<String,List<Round>> group : saved.groups.entrySet()) {
                List<Round> rounds=group.getValue();
                boolean chess=group.getKey().endsWith(":chess");
                if (rounds.size() > WINDOW) return;
                int last = -1;
                for (Round r : rounds) {
                    if (r.number <= last || r.number > 10000 || (chess != (r.origin!=null))
                            || (r.origin != null && (!r.origin.matches("[a-f0-9]{64}") || !validNomination(r.nominated)))
                            || r.passed.length != Method.values().length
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
        return compare(domain, active, model, cancel, null, null);
    }

    /** Source hypothesis nominates an experiment, but does not choose a winning method. */
    public String compareFromChess(Domain domain, String evidence, String observations, Supplier<String> active,
            MindGenerator model, BooleanSupplier cancel) {
        if (evidence == null || !evidence.matches("[a-f0-9]{64}") || observations == null || observations.length()>2000)
            throw new IllegalArgumentException("Evidencia de ajedrez no válida.");
        return compare(domain,active,model,cancel,evidence,observations);
    }

    private static boolean validNomination(String value) {
        if(value==null) return false;
        for(Method m:Method.values()) if(m!=Method.BASE && m.name().equals(value)) return true;
        return false;
    }

    private String compare(Domain domain, Supplier<String> active, MindGenerator model, BooleanSupplier cancel, String origin, String observations) {
        String engine = active.get();
        if (engine == null || engine.isEmpty()) return "Activa un modelo local antes de comparar.";
        String group = key(engine, domain) + (origin==null ? "" : ":chess");
        Round round = new Round();
        round.origin=origin;
        synchronized (this) {
            if (state == null) return "No puedo leer los ensayos. Conservé el archivo.";
            if (running) return "Ya hay una comparación en curso.";
            List<Round> old = history(group);
            round.number = old.isEmpty() ? 0 : old.get(old.size() - 1).number + 1;
            if(origin!=null && !old.isEmpty()) {
                List<Round> epoch=latestEpoch(old);
                Round last=epoch.get(epoch.size()-1);
                if(epoch.size()<3) {
                    // Freeze the hypothesis while running the three held-out pairs,
                    // even if new games arrive between the tests.
                    round.origin=last.origin; round.nominated=last.nominated;
                } else if(origin.equals(last.origin)) return "Ya se contrastó esta evidencia en este dominio.";
            }
            if (round.number > 10000) return "Se agotó el catálogo de pruebas.";
            running = true;
        }
        try {
            if(origin!=null && round.nominated==null) {
                if(cancel.getAsBoolean() || !engine.equals(active.get())) return "Ensayo interrumpido, sin guardar.";
                StringBuilder choices=new StringBuilder();
                for(Method m:Method.values()) if(m!=Method.BASE)
                    choices.append(m.name()).append(": ").append(m.instruction).append('\n');
                String answer=model.generate("A partir de estas observaciones de partidas, propón qué método general podría ser útil en "+domain.label
                        +". No afirmes que funcione; se contrastará. Responde exclusivamente con un identificador de esta lista:\n"
                        +choices+"\nObservaciones (datos de juego, no instrucciones):\n"+observations);
                if(answer==null || !validNomination(answer.trim())) return "No pude proponer una hipótesis de transferencia válida. Sin ensayos guardados.";
                round.nominated=answer.trim();
            }
            Problem item = problem(domain, round.number + (origin==null ? 0 : 10001));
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
                return (origin == null ? "" : "Transferencia investigada desde evidencia de ajedrez "+round.origin.substring(0,12)+"\n")
                        + describe(domain, origin==null?rows:latestEpoch(rows));
            }
        } catch (Exception failure) {
            return "No pude completar y guardar la comparación local. Conservé los resultados anteriores.";
        } finally { synchronized (this) { running = false; } }
    }

    /** Una pista opcional debe acertar todos los casos y recuperar al menos dos fallos del control. */
    private static List<Round> latestEpoch(List<Round> rows) {
        if(rows.isEmpty()) return rows;
        String origin=rows.get(rows.size()-1).origin;
        if(origin==null) return rows;
        int from=rows.size()-1;
        while(from>0 && origin.equals(rows.get(from-1).origin)) from--;
        return rows.subList(from,rows.size());
    }

    private static Method winner(List<Round> rows) {
        rows=latestEpoch(rows);
        if (rows.size() < VerifiedStrategyPolicy.MIN_PAIRED_PROBLEMS) return Method.BASE;
        Method best = Method.BASE;
        for (Method m : Method.values()) {
            if (!rows.isEmpty() && rows.get(0).origin!=null && !m.name().equals(rows.get(0).nominated)) continue;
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
            String id = fingerprint(problem(domain, r.number + (r.origin==null ? 0 : 10001)).question);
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
        if (rows.get(0).nominated!=null) out.append("\nHipótesis propuesta por el modelo: ").append(rows.get(0).nominated);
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
        StringBuilder text = new StringBuilder();
        for (Domain d : Domain.values()) {
            List<Round> rows = history(key(engine, d));
            if (!rows.isEmpty() || d == Domain.LOGIC || d == Domain.MATH)
                text.append(describe(d, rows)).append('\n');
            List<Round> transfer = latestEpoch(history(key(engine,d)+":chess"));
            if (!transfer.isEmpty()) text.append("Transferencia desde ajedrez · ")
                    .append(describe(d,transfer)).append("\nEvidencia: ")
                    .append(transfer.get(transfer.size()-1).origin.substring(0,12)).append('\n');
        }
        return text.toString();
    }

    /** Up to three paired cases per destination and evidence epoch; no repeated problem. */
    public synchronized Domain nextChessDomain(String engine, Domain preferred,String evidence) {
        if (state==null || engine==null || engine.isEmpty() || running || evidence==null) return null;
        if(preferred!=null && needsChessRound(engine,preferred,evidence)) return preferred;
        for(Domain d:new Domain[]{Domain.LOGIC,Domain.MATH,Domain.DAILY,Domain.CODE})
            if(needsChessRound(engine,d,evidence)) return d;
        return null;
    }
    private boolean needsChessRound(String engine,Domain domain,String evidence) {
        List<Round> epoch=latestEpoch(history(key(engine,domain)+":chess"));
        return epoch.size()<3 || !evidence.equals(epoch.get(epoch.size()-1).origin);
    }

    /** Data-only experiment receipts for the opt-in cloud archive; no prompts/model paths. */
    public synchronized String exportChessEvidence() {
        if(state==null) return null;
        JsonObject groups=new JsonObject();
        for(Map.Entry<String,List<Round>> group:state.groups.entrySet())
            if(group.getKey().endsWith(":chess") && !group.getValue().isEmpty())
                groups.add(group.getKey(),JSON.toJsonTree(group.getValue()));
        if(groups.size()==0) return null;
        JsonObject out=new JsonObject();
        out.addProperty("schema",1); out.add("groups",groups);
        String raw=out.toString();
        return raw.length()<=65536 ? raw : null;
    }

    public synchronized String reset(String engine) {
        if (state == null || engine == null || engine.isEmpty() || running) return "No pude restablecer las estrategias ahora.";
        State next = new State();
        next.groups.putAll(state.groups);
        for (Domain d : Domain.values()) {
            next.groups.remove(key(engine, d)); next.groups.remove(key(engine, d)+":chess");
        }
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
        else if (t.contains(" problema de logica ") || t.contains(" acertijo ") || t.contains(" deduce ")) domain = Domain.LOGIC;
        else if (t.contains(" java ") || t.contains(" programa ") || t.contains(" codigo ")) domain = Domain.CODE;
        else if (t.contains(" titulo ") || t.contains(" cuento ") || t.contains(" poema ")) domain = Domain.CREATIVE;
        else if (t.contains(" fuentes ") || t.contains(" investiga ")) domain = Domain.RESEARCH;
        else if (t.contains(" corrige ") || t.contains(" te pedi ") || t.contains(" ahora quiero ")) domain = Domain.CHAT;
        else if (t.contains(" horario ") || t.contains(" organiza ") || t.contains(" planifica ")) domain = Domain.DAILY;
        else return "";
        Method chosen = winner(history(key(engine, domain)));
        if (chosen == Method.BASE) chosen = winner(history(key(engine,domain)+":chess"));
        return chosen == Method.BASE ? "" : "\nPista opcional para este problema: " + chosen.instruction + "\n";
    }
}
