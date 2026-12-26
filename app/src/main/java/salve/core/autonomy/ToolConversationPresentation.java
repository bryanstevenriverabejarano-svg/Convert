package salve.core.autonomy;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;

/** Human-facing descriptions of already verified calculations. Technical reports stay separate and unchanged. */
public final class ToolConversationPresentation {
    private ToolConversationPresentation() {}

    /** Chat response: first understandable prose, then the original technical data and verification details. */
    public static String compose(JsonObject report, ParallelScheduleGrounding.Interpretation frame, String interpreted) {
        String human = explain(report, frame);
        String details = (human.isEmpty() && frame != null ? frame.note() + "\n" : "")
                + AutonomousToolReply.summarize(report)
                + "\nDatos interpretados: " + interpreted
                + "\nComprueba estos datos: el verificador comprueba el cálculo, no que el modelo haya interpretado correctamente tu petición.";
        return human.isEmpty() ? details : human + "\n\nDatos técnicos de verificación:\n" + details;
    }

    public static String explain(JsonObject report, ParallelScheduleGrounding.Interpretation frame) {
        try {
            if (report == null || !report.has("verified") || !report.get("verified").isJsonPrimitive()
                    || !report.getAsJsonPrimitive("verified").isBoolean() || !report.get("verified").getAsBoolean()) return "";
            String status = report.get("status").getAsString();
            if (!"verified".equals(status) && !"storage_error".equals(status)) return "";
            JsonObject challenge = report.getAsJsonObject("challenge");
            JsonObject input = challenge.getAsJsonObject("input"), result = report.getAsJsonObject("result");
            if (result == null || input == null) return "";
            switch (challenge.get("family").getAsString()) {
                case "parallel_schedule": return schedule(input, result, frame);
                case "route":
                    if ("unreachable".equals(result.get("status").getAsString()))
                        return "No hay una ruta posible entre el origen y el destino con las conexiones que me diste.";
                    return "El coste mínimo es " + integer(result.get("cost")) + ". La ruta que lo consigue es "
                            + indices(result.getAsJsonArray("path"), " → ") + ". He comprobado que es la ruta de menor coste.";
                case "knapsack":
                    return "La mejor combinación alcanza un valor total de " + integer(result.get("value"))
                            + " y un peso total de " + integer(result.get("weight")) + ". "
                            + "Selecciono los elementos con índices " + indices(result.getAsJsonArray("selected"), ", ")
                            + " (la numeración empieza en 0). La herramienta comprobó que la combinación respeta la capacidad.";
                case "schedule":
                    return "La selección de intervalos de mayor valor suma " + integer(result.get("value"))
                            + ". Se deben elegir los intervalos con índices " + indices(result.getAsJsonArray("selected"), ", ")
                            + " (numeración desde 0), sin que se solapen.";
                case "dependencies":
                    if ("cycle".equals(result.get("status").getAsString()))
                        return "No se puede ordenar todas las tareas: hay una dependencia circular entre "
                                + indices(result.getAsJsonArray("cycle"), " → ") + ". Hay que resolver ese ciclo primero.";
                    StringJoiner groups = new StringJoiner("; ");
                    JsonArray layers = result.getAsJsonArray("layers");
                    for (int i=0;i<layers.size();i++)
                        groups.add("grupo " + (i+1) + ": " + indices(layers.get(i).getAsJsonArray(), ", "));
                    return "Un orden válido de las tareas es " + indices(result.getAsJsonArray("order"), " → ")
                            + ". Si quieres avanzar por grupos de dependencias, puedes seguir este orden: " + groups + ".";
                default: return "";
            }
        } catch (RuntimeException invalid) {
            // A malformed report must never be turned into a confident prose answer.
            return "";
        }
    }

    private static String schedule(JsonObject input, JsonObject result, ParallelScheduleGrounding.Interpretation frame) {
        if (!"ok".equals(result.get("status").getAsString())) return "";
        if (frame != null && !ParallelScheduleGrounding.matches(frame.data(), input)) return "";
        JsonArray durations = input.getAsJsonArray("durations"), starts = result.getAsJsonArray("starts"),
                assigned = result.getAsJsonArray("assigned");
        int count = durations.size(), workers = integer(input.get("workers"));
        if (count < 1 || count > 10 || workers < 1 || workers > 8 || starts.size()!=count || assigned.size()!=count) return "";
        List<List<Integer>> groups = new ArrayList<>();
        for (int i=0;i<workers;i++) groups.add(new ArrayList<>());
        int[] begin=new int[count], end=new int[count];
        int finish=0;
        for (int i=0;i<count;i++) {
            int w=integer(assigned.get(i)), start=integer(starts.get(i)), duration=integer(durations.get(i));
            if (w<0||w>=workers||start<0||duration<=0) return "";
            begin[i]=start;end[i]=Math.addExact(start,duration);finish=Math.max(finish,end[i]);groups.get(w).add(i);
        }
        int makespan=integer(result.get("makespan")), lowerBound=integer(result.get("lowerBound"));
        if (finish!=makespan || lowerBound<0 || lowerBound>makespan) return "";
        for (JsonElement edge : input.getAsJsonArray("edges")) {
            int before=integer(edge.getAsJsonArray().get(0)),after=integer(edge.getAsJsonArray().get(1));
            if(before<0||after<0||before>=count||after>=count||end[before]>begin[after])return "";
        }
        String unit=frame==null?"":frame.units.commonUnit();
        String singular = unit.isEmpty() ? "unidad de duración" : unit;
        String plural = unit.isEmpty() ? "unidades de duración" : unit+"s";
        StringBuilder text=new StringBuilder("El tiempo mínimo es de ").append(makespan).append(' ')
                .append(makespan==1?singular:plural).append(".\n\n");
        text.append("Así se pueden repartir las tareas:\n");
        for (int w=0;w<workers;w++) {
            List<Integer> tasks=groups.get(w);tasks.sort(Comparator.comparingInt(i->begin[i]));
            int last=0;
            text.append("Trabajador ").append(w+1).append(": ");
            if(tasks.isEmpty())text.append("sin tareas asignadas.");
            else {
                StringJoiner intervals=new StringJoiner("; ");
                for(int task:tasks){
                    if(begin[task]<last)return "";
                    last=end[task];
                    String label=frame==null?"tarea "+task:frame.labels.get(task).toUpperCase(Locale.ROOT);
                    intervals.add(label+" de "+begin[task]+" a "+end[task]);
                }
                text.append(intervals).append('.');
            }
            text.append('\n');
        }
        text.append("\nHe comprobado que cada tarea empieza después de sus dependencias y que ningún trabajador hace dos tareas a la vez. ");
        text.append(lowerBound==makespan?"La cota mínima coincide con este horario, por lo que no se puede terminar antes."
                :"El verificador confirmó que no existe un horario válido más corto.");
        if(frame!=null && frame.units.status==ContextualUnitScope.Status.UNIFORM) {
            StringJoiner inherited=new StringJoiner(", ");
            for(int i=0;i<frame.units.fields.size();i++)
                if(frame.units.fields.get(i).origin==ContextualUnitScope.Origin.INFERRED)
                    inherited.add(frame.labels.get(i).toUpperCase(Locale.ROOT));
            if(inherited.length()>0) text.append("\nInterpreté las duraciones de ").append(inherited)
                    .append(" también en ").append(plural).append(", porque comparten la unidad especificada.");
        }
        if(frame==null || unit.isEmpty())text.append("\nLos datos verificados no incluyen una unidad común de tiempo; muestro unidades de duración del reto.");
        return text.toString();
    }

    private static int integer(JsonElement element) {
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber())
            throw new IllegalArgumentException("Expected integer");
        double n=element.getAsDouble();
        if (!Double.isFinite(n)||n!=Math.rint(n)||n<Integer.MIN_VALUE||n>Integer.MAX_VALUE)
            throw new IllegalArgumentException("Invalid integer");
        return (int)n;
    }
    private static String indices(JsonArray list, String delimiter) {
        StringJoiner out = new StringJoiner(delimiter);
        for (JsonElement e:list) out.add(Integer.toString(integer(e)));
        return out.length()==0?"ninguno":out.toString();
    }
}
