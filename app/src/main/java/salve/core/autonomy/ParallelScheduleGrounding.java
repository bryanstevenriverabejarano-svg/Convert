package salve.core.autonomy;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import salve.core.conversation.ContextualUnitScope;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Conservative independent grounding for an explicit, labelled integer scheduling problem.
 * Unsupported wording is not guessed, and this class never solves the problem.
 */
public final class ParallelScheduleGrounding {
    private static final Pattern HEAD = Pattern.compile("^(?:(?:con|hay|tenemos|tengo)\\s+)?([1-8])\\s+(?:trabajadores|robots|procesadores|maquinas)\\s*[.:;,-]\\s*");
    private static final Pattern TASK = Pattern.compile("\\b(?:tarea\\s+)?([a-z])\\s+(?:dura|tarda)\\s+([1-9][0-9]{0,4})(?:\\s+(minutos?|horas?|segundos?))?\\b");
    private static final Pattern DEP = Pattern.compile("^(?:solo\\s+)?(?:despues de|depende de|tras)\\s+([a-z](?:(?:\\s*,\\s*|\\s+y\\s+)[a-z])*)$");
    private static final Pattern END = Pattern.compile("^(?:calcula|encuentra|determina|cual es)\\s+(?:el |la )?(?:tiempo minimo|minimo tiempo|menor tiempo|tiempo total|duracion total)"
            + "(?:\\s*(?:y|,)\\s*(?:verifica|comprueba|valida)(?:\\s+(?:el resultado|tu resultado|la solucion))?\\s+con\\s+(?:(?:una|la|tu|un)\\s+)?(?:herramienta|solver|laboratorio))?"
            + "[.!?]?(?:\\s*(?:da|muestra|indica|explica)\\s+(?:los |el |la )?(?:horarios|plan|resultado|solucion)(?:\\s+y\\s+explica)?[.!?]?)?$");
    private ParallelScheduleGrounding() {}

    public static JsonObject parse(String input) {
        Interpretation interpreted=interpret(input);
        return interpreted==null?null:interpreted.data();
    }

    public static final class Interpretation {
        private final JsonObject data;
        public final List<String> labels;
        public final ContextualUnitScope.Resolution units;
        Interpretation(JsonObject data,List<String> labels,ContextualUnitScope.Resolution units){
            this.data=data.deepCopy(); this.labels=Collections.unmodifiableList(new ArrayList<>(labels)); this.units=units;
        }
        public JsonObject data(){return data.deepCopy();}
        public String note(){
            StringBuilder b=new StringBuilder("Orden de tareas: "+String.join(", ",labels).toUpperCase(Locale.ROOT)+". ");
            if(units.status==ContextualUnitScope.Status.ABSENT)return b.append("Unidad de tiempo no explicitada; muestro unidades de duración.").toString();
            b.append("Unidad: ").append(units.commonUnit()).append(".");
            List<String> inferred=new ArrayList<>();
            for(int i=0;i<units.fields.size();i++)if(units.fields.get(i).origin==ContextualUnitScope.Origin.INFERRED)inferred.add(labels.get(i).toUpperCase(Locale.ROOT));
            if(!inferred.isEmpty())b.append(" Unidad compartida inferida en ").append(String.join(", ",inferred)).append(".");
            return b.toString();
        }
    }

    public static Interpretation interpret(String input) {
        if (input == null || input.length()>1000
                || !"parallel_schedule".equals(AutonomousToolCommand.offeredFamilyFor(input))) return null;
        String t=Normalizer.normalize(input,Normalizer.Form.NFD).replaceAll("\\p{M}+","")
                .toLowerCase(Locale.ROOT).replaceAll("\\s+"," ").trim();
        Matcher header=HEAD.matcher(t);
        if (!header.find()) return null;
        int workers=Integer.parseInt(header.group(1)), begin=header.end();
        int cutoff=t.indexOf('.',begin);
        if(cutoff<0) return null;
        String tail=t.substring(cutoff+1).trim().replaceFirst("^[¿¡]+","");
        if (!END.matcher(tail).matches()) return null;
        // The suffix can request calculation, verification and explanation, not add constraints.
        if (tail.matches(".*\\b(?:excepto|salvo|a condicion|siempre que|ademas\\s+de|no puede|debe empezar|fecha|descanso|prioridad|obligatorio)\\b.*"))
            return null;
        String tasks=t.substring(begin,cutoff).trim();
        Matcher match=TASK.matcher(tasks);
        List<String> names=new ArrayList<>(), dependencies=new ArrayList<>();
        List<Integer> starts=new ArrayList<>(), ends=new ArrayList<>(), duration=new ArrayList<>();
        List<String> suppliedUnits=new ArrayList<>();
        while(match.find()){
            if(names.size()>=PrecedenceScheduleSolver.MAX_TASKS || names.contains(match.group(1))) return null;
            int value=Integer.parseInt(match.group(2));
            if(value>10000) return null;
            suppliedUnits.add(match.group(3));
            names.add(match.group(1));duration.add(value);starts.add(match.start());ends.add(match.end());
        }
        if(names.size()<2||starts.get(0)!=0)return null;
        ContextualUnitScope.Resolution units=ContextualUnitScope.resolve(suppliedUnits);
        if(units.status==ContextualUnitScope.Status.AMBIGUOUS||units.status==ContextualUnitScope.Status.MIXED_EXPLICIT)return null;
        for(int i=0;i<names.size();i++){
            String gap=tasks.substring(ends.get(i),i+1<names.size()?starts.get(i+1):tasks.length()).trim();
            if(i+1<names.size() && !gap.endsWith(",") && !gap.endsWith(";"))return null;
            gap=gap.replaceFirst("[,;]+$","").trim();
            if(gap.isEmpty()){dependencies.add("");continue;}
            Matcher dep=DEP.matcher(gap);
            if(!dep.matches())return null;
            dependencies.add(dep.group(1));
        }
        JsonArray d=new JsonArray(),edges=new JsonArray();
        for(Integer value:duration)d.add(value);
        for(int i=0;i<names.size();i++){
            String dep=dependencies.get(i);
            if(dep.isEmpty())continue;
            Set<Integer> seen=new HashSet<>();
            for(String label:dep.split("\\s*,\\s*|\\s+y\\s+")){
                int from=names.indexOf(label);
                if(from<0||from==i||!seen.add(from))return null;
                JsonArray edge=new JsonArray();edge.add(from);edge.add(i);edges.add(edge);
            }
        }
        JsonObject data=new JsonObject();data.add("durations",d);data.add("edges",edges);data.addProperty("workers",workers);
        return new Interpretation(data,names,units);
    }

    /** Compare order-preserving task durations and exact directed dependency set. */
    public static boolean matches(JsonObject expected, JsonObject proposed) {
        if(expected==null||proposed==null||proposed.size()!=3)return false;
        try{
            if(!expected.get("durations").toString().equals(proposed.get("durations").toString())||
                    !expected.get("workers").toString().equals(proposed.get("workers").toString()))return false;
            Set<String> a=edges(expected),b=edges(proposed);
            return a!=null&&a.equals(b);
        }catch(RuntimeException invalid){return false;}
    }
    private static Set<String> edges(JsonObject object){
        JsonArray array=object.getAsJsonArray("edges");
        Set<String> set=new HashSet<>();
        for(JsonElement edge:array){
            if(!edge.isJsonArray()||edge.getAsJsonArray().size()!=2)return null;
            String key=edge.toString();
            if(!set.add(key))return null;
        }
        return set;
    }
    public static JsonObject challenge(JsonObject data){
        JsonObject challenge=new JsonObject();
        challenge.addProperty("schema",1);challenge.addProperty("id","consulta");
        challenge.addProperty("family","parallel_schedule");challenge.add("input",data.deepCopy());
        JsonObject args=new JsonObject();args.add("challenge",challenge);
        return args;
    }
    /** Native syntax only, never evidence of a correct interpretation. */
    public static String gbnf() {
        return "root ::= \"{\" ws \"\\\"durations\\\"\" ws \":\" ws \"[\" ws duration (ws \",\" ws duration){1,9} ws \"]\" ws \",\" ws \"\\\"edges\\\"\" ws \":\" ws \"[\" ws (edge (ws \",\" ws edge)*)? ws \"]\" ws \",\" ws \"\\\"workers\\\"\" ws \":\" ws [1-8] ws \"}\" ws\n"
                + "edge ::= \"[\" ws [0-9] ws \",\" ws [0-9] ws \"]\"\n"
                + "duration ::= [1-9] [0-9]{0,3} | \"10000\"\n"
                + "ws ::= [ \\t\\r\\n]*\n";
    }

    public static String extractionPrompt(String input){
        return "Extrae datos explícitos, no resuelvas. Tareas en orden de aparición, índices 0..n-1, aristas "
                + "[predecesora,sucesora]; durations en ese orden, workers cantidad exacta. Si las unidades son compartidas por una enumeración, respeta los números omitidos en unidad. No inventes ni cambies datos. "
                + "Devuelve SOLO JSON con durations (lista de enteros), edges (pares de índices), workers (entero). "
                + "Problema del usuario: "+input;
    }
}
